# Паттерны микросервисов на практике

[HTML](docs/index.html) — автономный рассказ и справочник 36 решений и практик: когда применять, какую пользу получить и какой ценой; кликабельных элементов в нём нет. За 35 минут рассказываются шесть опорных решений, остальные карточки служат для подготовки и вопросов. Практическая часть идёт на **работающем Java-стенде**: откройте [пошаговый сценарий](docs/LIVE_DEMO.md) и запускайте пять типов запросов из [live-demo.http](docs/live-demo.http) кнопками в IntelliJ IDEA. GET состояния можно повторить, пока Kafka consumer не завершит работу. [Конспект с источниками](docs/PATTERNS_EXPLAINED.md) дополняет HTML.

Стенд: Java 25, Spring Boot 4.1.2, PostgreSQL, Kafka, Resilience4j. Это **один процесс с двумя схемами БД и отдельным брокером**, а не независимо развёрнутые микросервисы. В Java реализованы outbox/inbox и HTTP timeout/retry/circuit breaker. Saga, gateway и BFF объясняются как варианты выбора, но не реализованы в backend.

## Быстрый старт

Нужен запущенный Docker Desktop с Compose. Первая сборка требует доступ к Docker Registry и Maven Central; локальная Java для Compose не нужна.

Если база создана прежней версией стенда, сначала выполните одноразовое обновление outbox из раздела ниже. Новый volume получает колонку `payload` из `schema.sql` автоматически.

```sh
docker compose up --build -d
docker compose ps
curl http://localhost:8080/actuator/health
```

Дождитесь `UP`, затем откройте `docs/live-demo.http` в IntelliJ IDEA и идите по номерам запросов. База сохраняется между запусками: сравнивайте **изменение** счётчиков, а не ожидайте нули. Перед живым показом `pending` в [`/api/demo/outbox`](http://localhost:8080/api/demo/outbox) должен быть равен нулю; прежние события нужно разобрать отдельно. Сценарий не очищает БД.

Дополнительные экраны: [HTML-обзор](http://localhost:8080/), [Kafka UI](http://localhost:8081/), [Grafana](http://localhost:3008/), [Prometheus](http://localhost:9098/). Снаружи опубликованы только адреса на `127.0.0.1`.

## Обновление существующей базы

Outbox теперь хранит готовый JSON события. Для прежних volumes примените [миграцию](docker/postgres/upgrade-outbox-payload.sql) при остановленном приложении и отсутствии запущенных интеграционных тестов:

```sh
docker compose stop app
docker compose up -d postgres
docker compose exec -T postgres psql -U demo -d patterns -v ON_ERROR_STOP=1 < docker/postgres/upgrade-outbox-payload.sql
docker compose exec -T postgres psql -U demo -d patterns_test -v ON_ERROR_STOP=1 < docker/postgres/upgrade-outbox-payload.sql
docker compose exec -T postgres psql -U demo -d patterns -v ON_ERROR_STOP=1 < docker/postgres/upgrade-outbox-lock.sql
docker compose exec -T postgres psql -U demo -d patterns_test -v ON_ERROR_STOP=1 < docker/postgres/upgrade-outbox-lock.sql
docker compose up --build -d
```

Скрипт выполняется транзакционно, допускает повторный запуск, не удаляет строки и не меняет уже сохранённый payload. Для старых записей восстанавливает прежний контракт v1 по `eventId` и `orderId`. Для пустой БД без outbox ничего не делает. Hibernate остаётся в `validate`: старую схему без миграции приложение не принимает. Это явный upgrade учебного стенда; в production его следует включить в версионированные миграции Flyway/Liquibase.

`upgrade-outbox-lock.sql` добавляет таблицу `ordering.shedlock`. Перед сменой стратегии остановите **все старые relay**: прежний построчный claim и новый job lock не координируются друг с другом. Неиспользуемые колонки прежнего claim в существующем volume оставлены для безопасного перехода; новый код их не читает и не меняет. Начальная схема новых БД их не создаёт.

## Координация relay

Блокировка видна на `OutboxRelay.publish`: `@SchedulerLock(name = "outboxRelay", lockAtMostFor = "${demo.messaging.lock-at-most-for:3m}")`. `OutboxLockConfiguration` использует JDBC provider с таблицей `ordering.shedlock` и временем БД (`usingDbTime`). Один sender читает до 10 pending-записей, последовательно отправляет сохранённый payload, ждёт ACK и отмечает каждое подтверждённое сообщение. Другой sender пропускает занятый запуск; HTTP возвращает `published=0`. На relay нет DB-транзакции, чтение и отметка находятся в коротких транзакциях репозитория.

Для автоматического polling: `OUTBOX_POLLING_ENABLED=true docker compose up -d app`; интервал — 5 секунд после завершения запуска. Для ручного показа и smoke оставьте `false`. При обычном выходе или исключении ShedLock освобождается сразу. После падения JVM другой процесс ждёт истечения `lockAtMostFor` (3 минуты). Этот срок должен превышать длительность **всей пачки** с запасом: при batch-size=10 учтены send max.block=3s, ACK wait=7s и DB timeout=5s. При изменении batch/timeouts пересчитайте срок. Превышение срока из-за долгой паузы процесса допускает перекрытие отправителей; inbox остаётся обязательным. Ограничения описаны в [ShedLock](https://github.com/lukas-krecan/ShedLock).

Структура соответствует sender из `mm-oms`: scheduler/HTTP → sender с `@SchedulerLock` → репозиторий и Kafka publisher. Бизнес-сервис только записывает outbox; публикацию запускает отдельный вход вне бизнес-транзакции. Обоснование и источники — в [конспекте](docs/PATTERNS_EXPLAINED.md#почему-транзакции-устроены-так).

## Что реализовано в стенде

- **Outbox/inbox:** заказ и готовый JSON события сохраняются одним commit. Relay отправляет сохранённый payload с ключом `orderId`; повтор не пересобирает событие текущим Java-кодом. До commit ошибка откатывает обе записи. Сбой после ACK оставляет outbox pending; повтор того же `eventId` не создаёт вторую доставку.
- **HTTP:** два ответа 503 дают успех с третьей попытки; 400 не повторяется; открытый breaker отклоняет вызов без HTTP. Кейс разбирается по коду и проверяется тестами, но не добавляет кнопок в сценический `.http` файл.

Полный порядок ручных запросов и ожидаемые значения записаны в [LIVE_DEMO.md](docs/LIVE_DEMO.md). `DemoController` только принимает HTTP-запрос. `DemoSnapshotService` собирает учебный снимок в read-only транзакции с `REPEATABLE_READ`, чтобы SELECT не смешивали данные до и после commit consumer. Диагностика вынесена в пакет `demo`; бизнес-сервисы чужие таблицы не читают. `duplicateAttempts` — отдельная метрика JVM, она не входит в DB-снимок.

## Структура кода

| Пакет | Ответственность |
| --- | --- |
| `ordering` | Создание заказа и неизменяемого payload в одной транзакции |
| `outbox` | Хранение, проекции чтения, relay и `KafkaOutboxPublisher` |
| `shipping` | Inbox claim и создание Shipment в одной транзакции |
| `inventory` | HTTP-клиент, timeout, retry и breaker |
| `messaging` | Контракт события и конфигурация Kafka |
| `demo` | Один `DemoController` для заказов, состояния, relay и HTTP-сценария |
| `observability` | Метрики outbox и record со счётчиками `StockMetrics` |
| `shared` | Инъекция учебного отказа и HTTP-обработка ожидаемых ошибок |

`OutboxRepository` возвращает `OutboxPublication` с payload для отправки и `OutboxEntry` для истории без payload. JPA entity не занимается преобразованием в DTO. `StockService.fetch()` выполняет GET под `@Retry(name = "stock")` и `@CircuitBreaker(name = "stock")`, как аннотационный клиент в `mm-core-bff`. Resilience4j Spring Boot 4 starter создаёт registry и аспекты; настройки находятся в `application.yml`. Явный порядок аспектов сохраняет `Retry(CircuitBreaker(HTTP))`: breaker учитывает физические попытки. `StockConfiguration` задаёт таймауты транспорта и метрики; `demo/StockDemoService` оформляет учебный ответ и reset. Ошибка зависимости не превращается в успешное наличие товара. HTTP-ответ содержит `success`, `result`, `state`, `elapsedMs`; попытки и повторы видны в Prometheus/Grafana, без передачи диагностического счётчика в метод клиента.

## Проверка проекта

```sh
# Локальная Java 25: форматирование, unit/HTTP, сборка и упаковка HTML
./gradlew spotlessCheck test bootJar verifyTalkPackaging

# Настоящие PostgreSQL и Kafka; тесты очищают только patterns_test
docker compose --profile test run --build --rm tests

# Статический HTML без кликабельных элементов; Node.js 20+, npm install не нужен
node --test scripts/test-talk.mjs

# Сценарии через curl (нужны curl и Python 3); Compose запущен, pending outbox пуст
python3 scripts/smoke-api.py
```

Интеграционные тесты отклоняют URL чужой БД до инициализации схемы, а перед `TRUNCATE` проверяют фактическое имя `patterns_test`. Не направляйте `TEST_DB_URL` на рабочую базу. `smoke-api.py` выполняет каждый HTTP-запрос процессом `curl`, печатает статус и JSON и проверяет ожидаемый результат. HTTP-попытки сверяются по изменению `demo_stock_attempts_total`: запускайте smoke без параллельных вызовов stock. Он создаёт один учебный заказ и возвращает stock-заглушку в исправное состояние; старые pending-события не публикует. При недоступном API проверка останавливается на первом GET и не считает последующие сценарии пройденными.

**Фактический статус 17 ноября 2026 после перехода stock на аннотации:** `spotlessCheck test bootJar verifyTalkPackaging` прошли локально на Java 25 и в Docker. Все 30 unit/HTTP-тестов и 11 интеграционных тестов прошли. Девять stock-тестов используют реальные Spring proxy, YAML-настройки и HTTP-сервер: проверены порядок аспектов, retry 503/ошибок соединения, read timeout, отсутствие retry для 400 и OPEN, успешные/неуспешные HALF_OPEN-пробы и проброс программных ошибок. Тесты ShedLock подтверждают конкуренцию, истечение lock, освобождение при исключении и отсутствие DB-транзакции вокруг Kafka send. `LockAssert` удалён по запросу; вызовы sender по-прежнему должны проходить через Spring proxy. Интеграционные тесты очищают только `patterns_test`.

Приложение перезапущено в Compose, health — `UP`. Все curl-сценарии прошли, включая метрики физических попыток, rollback заказа, ACK/crash/redelivery и дедупликацию inbox. Smoke добавил один учебный заказ; pending остался нулевым, stock восстановлен. Три структурных HTML-теста прошли; страница из работающего приложения побайтово совпала с `docs/index.html`. Логи, XML и ответы curl: `build/verification/circuitbreaker-review/`. Визуальная проверка HTML не подтверждена: встроенный браузер недоступен, а локальный headless Chrome вернул пустой кадр с ошибками GPU.

Ранее отдельно проверены два JVM-процесса, `SIGKILL` владельца ShedLock и автоматический polling: результаты в `build/verification/shedlock-review/`. После текущего изменения повторно выполнены интеграционные проверки блокировки и curl, отдельный двухпроцессный прогон не повторялся.

## Границы реализации

Интеграционный тест подтвердил переход из pending в опубликованную историю и совместимость обеих проекций с PostgreSQL.

- Создание Order и Outbox использует явный `EntityManager.persist` в одном `@Transactional`: назначенный UUID не приводит к неявному `merge`. Payload фиксируется в этой же транзакции. Sender под ShedLock отправляет Kafka вне DB-транзакции; подтверждённая публикация отмечается отдельным методом репозитория. Сбой между ACK и отметкой публикации допускает повтор; сквозного exactly-once между Kafka и PostgreSQL нет.
- Inbox фиксирует уникальный `eventId` и Shipment в одной транзакции. Если эффект падает, receipt тоже откатывается.
- ShedLock координирует один активный sender через PostgreSQL. Общей гарантии порядка после сбоев нет; при истечении lockAtMostFor допустима повторная отправка.
- Listener бесконечно повторяет исключения обработки для учебного показа, включая стандартные fatal exceptions Spring Kafka. Эта настройка предотвращает их пропуск стандартным logging recoverer, но блокирует partition; JVM `Error` и остановку процесса она не обрабатывает. В production нужны ограниченная политика, DLT и процедура восстановления.
- Timeout не доказывает, что удалённый side effect не произошёл. Платежу нужны стабильный ключ и проверка исхода. Demo endpoints с инъекцией отказов предназначены только для локального стенда.

Код: `src/main/java/org/example/demopatterns/ordering/`, `outbox/`, `shipping/`, `messaging/`, `inventory/`. `docs/index.html` — единственная HTML-страница; Gradle копирует её в static resources приложения.
