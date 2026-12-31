# Заказ → Kafka → доставка

Одно приложение Spring Boot, два варианта публикации Outbox. Создание заказа и создание доставки разделены Kafka. Расчёт тарифа — отдельный HTTP-запрос к WireMock.

[Сравнительная таблица паттернов](docs/patterns.html) открывается как обычный HTML-файл или [на главной странице приложения](http://127.0.0.1:18080/). В ней есть поиск, фильтр «Только демо» и ссылки на [microservices.io](https://microservices.io/patterns/index.html) и документацию.

## Где смотреть код

- **Idempotency-Key и запись Outbox** — [OrderService.create](src/main/java/org/example/demopatterns/service/OrderService.java). Здесь `@Retryable` разрешает гонку двух POST с одним ключом.
- **Публикация Outbox** — [OutboxScheduler](src/main/java/org/example/demopatterns/scheduler/OutboxScheduler.java) выбирает режим, [OrderOutboxSender](src/main/java/org/example/demopatterns/service/OrderOutboxSender.java) отправляет пачку и чистит историю. Сравните `withSkipLocked` и `withShedLock`. Аннотация `@Lock` стоит в [OutboxRepository](src/main/java/org/example/demopatterns/repository/OutboxRepository.java).
- **Transactional Inbox и ручной ACK** — [DeliveryService.handle](src/main/java/org/example/demopatterns/service/DeliveryService.java). После завершения транзакции БД слушатель вызывает `ack.acknowledge()`.
- **Внешний HTTP** — [DeliveryClient.quote](src/main/java/org/example/demopatterns/client/DeliveryClient.java). Здесь стоят `@TimeLimiter`, `@Retry` и `@CircuitBreaker`. Их параметры заданы в [application.yml](src/main/resources/application.yml).

## Запуск

Нужны JDK 25 и Docker Compose. На macOS можно выбрать JDK командой `export JAVA_HOME="$(/usr/libexec/java_home -v 25)"`. В корне проекта выполните

```sh
docker compose up -d --wait
./gradlew build
java -jar build/libs/demo-patterns-0.0.1-SNAPSHOT.jar
```

Compose запускает PostgreSQL на порту 15433, Kafka на 19092, WireMock на 18089 и [мониторинг](#мониторинг-в-grafana). Приложение слушает 18080. Проверьте [health](http://127.0.0.1:18080/actuator/health). В IntelliJ IDEA вместо запуска JAR можно запустить `DemoPatternsApplication` из корня проекта.

## Мониторинг в Grafana

[Grafana](http://127.0.0.1:13000/) открывается без пароля с правами просмотра. Источники данных и три дашборда загружаются из `monitoring/grafana`. Сначала выполните запросы из [demo.http](docs/demo.http). Панели обновляются каждые 5 секунд и по умолчанию показывают последние 15 минут.

| Дашборд | Что посмотреть |
|---|---|
| [Outbox и Inbox](http://127.0.0.1:13000/d/outbox) | После POST сравните публикации, полученные сообщения и доставки. При повторной публикации растёт счётчик дублей. Количество доставок в БД остаётся прежним. |
| [HTTP и Retry](http://127.0.0.1:13000/d/resilience) | Для `flaky` один запрос даёт две попытки. В журнале видна пауза Retry. Для `slow` растёт счётчик таймаутов. |
| [Circuit Breaker](http://127.0.0.1:13000/d/circuit-breaker) | После `local → flaky → down` проверьте долю ошибок и переход в OPEN. Следующий вызов отклоняется до HTTP. Через 15 с вызовите `local` дважды с паузой 6 с, чтобы увидеть HALF_OPEN на графике. |

**Метрики.** [Prometheus](http://127.0.0.1:19090/targets) опрашивает `host.docker.internal:18080/actuator/prometheus`. Настройка рассчитана на Docker Desktop и запуск JAR на хосте. До старта JAR цель будет DOWN. На Linux с обычным Docker Engine нужен доступный из контейнера адрес хоста в [prometheus.yml](monitoring/prometheus.yml). Для второго процесса добавьте туда цель `host.docker.internal:18081` и перезапустите Prometheus. Данные об очереди и доставках общие для обоих процессов, их нельзя суммировать.

**Логи и трассы.** Alloy читает `logs/patterns-mini/application-<порт>.log` и отправляет записи в Loki. В нижней панели раскройте строку с `trace_id` и нажмите **Open trace**. В Tempo можно увидеть попытки одного GET или отправку и приём сообщения Kafka. Поиск по `eventId` связывает повторные публикации, у которых разные трассы. В локальном демо приложение отправляет все трассы по OTLP на `127.0.0.1:14318`.

После сценариев заказа, тарифа и восстановления цепи выполните `node scripts/test-monitoring.mjs`, чтобы проверить запросы панелей и переходы из Loki в Tempo через API Grafana.

## 1. Создать заказ и повторить запрос

В IntelliJ IDEA откройте [docs/demo.http](docs/demo.http) и запускайте запросы по одному. Первый сохранит `orderId` для запроса состояния. Чтобы повторить опыт с новым заказом, поменяйте `@key`.

Если предпочитаете curl, выполните во втором терминале

```sh
base=http://127.0.0.1:18080
curl -i "$base/api/orders" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-1' -d '{"sku":"BOOK","quantity":2}'
```

Повторите команду. Оба ответа содержат статус 201 и один и тот же `orderId`. Если поменять `sku` или `quantity` и сохранить ключ, вернётся 409. Без ключа вернётся 400. В демо ключ уникален для всех заказов и хранится вместе с заказом.

[OrderService](src/main/java/org/example/demopatterns/service/OrderService.java) сохраняет заказ и событие в одной транзакции. Если два запроса одновременно пытаются вставить один ключ, PostgreSQL отклоняет вторую вставку. После отката Spring один раз повторяет вызов в новой транзакции. Теперь сервис читает сохранённый заказ и сравнивает его с запросом.

Вставьте полученный UUID вместо `ORDER_ID` и посмотрите состояние

```sh
curl "$base/api/orders/ORDER_ID"
```

Поле `published` показывает, что приложение сохранило подтверждение Kafka. Поле `delivered` показывает, что создана запись доставки. Эти изменения фиксируются независимо. Для каждого нового опыта используйте **новый ключ**.

## 2. Сравнить два режима Outbox

По умолчанию выбран `skip-locked`. Запустите второй экземпляр после старта первого

```sh
java -jar build/libs/demo-patterns-0.0.1-SNAPSHOT.jar --server.port=18081
```

Оба режима выбирают до 500 событий за запуск, начиная с самых старых. Для наглядности запустите оба процесса с `--app.outbox.batch-size=2` и быстро создайте несколько заказов с разными ключами. Сравните `Kafka ACK` и `eventId` в двух журналах.

- **Блокировка строк.** В [OutboxRepository](src/main/java/org/example/demopatterns/repository/OutboxRepository.java) Spring Data строит запрос по имени метода. Сочетание `@Lock(PESSIMISTIC_WRITE)` и подсказки Hibernate `-2` даёт на PostgreSQL 17 `FOR NO KEY UPDATE … SKIP LOCKED`. Чтобы увидеть SQL, добавьте `--logging.level.org.hibernate.SQL=DEBUG`. Отправитель держит блокировки всей пачки до сохранения результатов. Второй экземпляр может взять другие строки. При откате или разрыве соединения PostgreSQL освобождает строки. Во время ожидания Kafka занято соединение с БД.
- **Блокировка задачи.** Остановите оба приложения и запустите их с `--app.outbox.strategy=shedlock`. Добавьте второму `--server.port=18081`. Метод с `@SchedulerLock` использует [JPA-провайдер](src/main/java/org/example/demopatterns/config/MessagingConfig.java) и одну строку `shedlock`. Транзакция захвата завершается до отправки. Пока задача занята, другие запуски пропускаются. Для наблюдения включите `--logging.level.net.javacrumbs.shedlock=DEBUG`. Если выполнение длится дольше 15 с, другой процесс может получить блокировку. `@Version` защитит запись от устаревшего обновления, но оба процесса могут отправить событие. Часы экземпляров должны быть синхронизированы.

Не смешивайте режимы на одной очереди. Планировщик вызывает отправитель через отдельный Spring-бин, чтобы сработали `@Transactional` или `@SchedulerLock`.

### Что происходит с пачкой

1. `sendBatch` запускает отправки через `KafkaTemplate.send`. Каждая возвращает `CompletableFuture`. В `handle` сохраняем результат каждой отправки отдельно.
2. `CompletableFuture.allOf(...).join()` ждёт окончания всех начатых отправок. Поток планировщика проставляет `publishedAt` только подтверждённым событиям и вызывает `saveAll`. Неудачные остаются в очереди. Если связь оборвалась после ACK до коммита, возможна повторная отправка с тем же `eventId`.
3. [OutboxMetrics](src/main/java/org/example/demopatterns/service/OutboxMetrics.java) обрабатывает `OutboxCompletedEvent` после сохранения пачки. На каждом экземпляре можно проверить число сохранённых подтверждений через `curl -s "$base/actuator/prometheus" | grep '^outbox_published_total'`.

Раз в минуту `cleanOrderOutbox` под отдельной блокировкой `outbox-clean` удаляет до 500 записей, подтверждённых более трёх дней назад. Срок отсчитывается от `published_at`. Неподтверждённые записи остаются в очереди. Идентификатор события хранится также в заказе, поэтому GET заказа и повтор POST работают после очистки. Размер пачки, паузы и срок хранения задаются в [app.outbox](src/main/resources/application.yml).

<details>
<summary>Опыт с истечением блокировки ShedLock</summary>

Запустите два процесса в режиме `shedlock` с отладочным журналом. Дождитесь доставки заказа с ключом `demo-1`. Только в локальной демобазе выполните команду ниже. Она задержит доступ к таблице Outbox на 19 с и вернёт одно событие в очередь.

```sh
docker compose exec -T postgres psql -U demo -d patterns -c \
  "BEGIN;
   LOCK TABLE outbox_events IN ACCESS EXCLUSIVE MODE;
   UPDATE outbox_events SET published_at = NULL, version = version + 1
   WHERE order_id = (SELECT id FROM orders WHERE idempotency_key = 'demo-1');
   SELECT pg_sleep(19);
   COMMIT;"
```

Сначала второй процесс пишет `Not executing 'outbox'. It's locked.`. Через 15 с он получает блокировку, пока первый ещё ждёт доступа к таблице. После снятия блокировки таблицы возможны два `Kafka ACK` с одним `eventId` и ошибка оптимистической блокировки при сохранении второй отметки. В таблице `deliveries` останется одна доставка.

</details>

## 3. Остановить Kafka и повторить доставку

Выполните `docker compose stop kafka`, создайте заказ с новым ключом и запросите состояние. Заказ уже сохранён, `published` и `delivered` пока ложны. Выполните `docker compose start kafka` и дождитесь повторной попытки. После восстановления брокера оба поля станут `true`.

Чтобы воспроизвести дубль, в **локальной демобазе** верните в очередь одно уже обработанное событие

```sh
docker compose exec -T postgres psql -U demo -d patterns -c \
  "UPDATE outbox_events SET published_at = NULL, version = version + 1
   WHERE published_at IS NOT NULL AND order_id =
     (SELECT id FROM orders WHERE idempotency_key = 'demo-1');"
```

В журнале появится `Inbox duplicate`. В [DeliveryService](src/main/java/org/example/demopatterns/service/DeliveryService.java) `TransactionTemplate` объединяет проверку пары `(consumer, eventId)`, запись Inbox и создание доставки в одну транзакцию. Для дубля новая доставка не создаётся.

Слушатель вызывает `ack.acknowledge()` один раз после `try/catch`. В режиме `MANUAL_IMMEDIATE` смещение фиксируется сразу в потоке слушателя. Подтверждаются и успешная обработка, и дубль, и перехваченная ошибка.

**При откате БД доставка может остаться несозданной.** Обе записи откатываются, а в журнале появляется `Skipping failed OrderCreated` с группой, `orderId` и `eventId`. После успешного ACK автоматического повтора нет. Чтобы восстановить доставку, устраните причину ошибки и повторно опубликуйте событие из Outbox командой выше, пока запись ещё хранится. Проверьте итог

```sh
docker compose exec -T postgres psql -U demo -d patterns -c \
  "SELECT o.idempotency_key, o.event_id, e.published_at, i.received_at, d.created_at
   FROM orders o LEFT JOIN outbox_events e ON e.event_id = o.event_id
   LEFT JOIN inbox_events i ON i.event_id = o.event_id
   LEFT JOIN deliveries d ON d.order_id = o.id;"
```

## 4. Вызвать внешний сервис

Запустите опыт на свежем экземпляре. Вызовы идут в порядке `@TimeLimiter → @Retry → @CircuitBreaker → GET`. Порядок задают три настройки `aspect-order` в [application.yml](src/main/resources/application.yml). Поэтому в 7 секунд входят и запросы, и паузы между ними, а Circuit Breaker учитывает каждую сетевую попытку.

```sh
curl -i "$base/api/delivery/quotes/local"
curl -i "$base/api/delivery/quotes/flaky"
curl "$base/actuator/retryevents/delivery"
curl -i "$base/api/delivery/quotes/down"
curl "$base/actuator/circuitbreakers"
curl -i "$base/api/delivery/quotes/local"
```

- `local` возвращает 250 RUB. Для `flaky` WireMock сначала отдаёт 503, затем 200 и 300 RUB. В [истории повторов](http://127.0.0.1:18080/actuator/retryevents/delivery) появятся `RETRY` и `SUCCESS`.
- `down` всегда отдаёт 503. После трёх попыток приложение вернёт 502. Паузы составляют 500 мс и 1 с с разбросом ±30%. Повторяются сетевые ошибки и ответы 502, 503, 504. Неизвестная зона даёт 404 без повторов.
- Circuit Breaker следит за последними 10 попытками и начинает оценивать долю ошибок с шестой. В этом опыте 4 из 6 попыток завершились ошибкой. Это больше порога 50%, поэтому цепь переходит в `OPEN`. Следующий `local` в течение 15 с вернёт 503 без обращения к WireMock.
- Через 15 с вызовите `local` дважды. Проверьте [историю переходов](http://127.0.0.1:18080/actuator/circuitbreakerevents/delivery/STATE_TRANSITION) через `HALF_OPEN` в `CLOSED`. Каждый экземпляр хранит своё состояние.
- В закрытом состоянии вызовите `curl -i "$base/api/delivery/quotes/slow"`. WireMock ждёт 4 с. На подключение отведено 500 мс, на ответ 2 с. Через 7 с клиент получит 504, а в [истории таймаутов](http://127.0.0.1:18080/actuator/timelimiterevents/delivery/TIMEOUT) появится `TIMEOUT`. Уже начатый HTTP-запрос может завершиться позже.

Для сверки числа реальных обращений откройте [журнал WireMock](http://127.0.0.1:18089/__admin/requests). Разность соседних `loggedDate` для `/quotes/down` показывает интервалы между попытками в миллисекундах.

## Проверка в GitHub Actions

[Verify demo](.github/workflows/verify.yml) собирает JAR один раз и по очереди запускает его с `skip-locked` и `shedlock`. Для каждого режима проверяет главную страницу, повтор заказа с одним ключом, публикацию в Kafka и создание доставки. Для внешнего GET проверяет события `RETRY` и `SUCCESS`, открытие цепи и отказ с кодом 503 в состоянии `OPEN`. Конкуренцию двух экземпляров можно воспроизвести вручную по шагам выше.

## Остановка

Завершите приложения через Ctrl+C и выполните `docker compose down`. В томах останутся PostgreSQL, Kafka и данные Prometheus за последние двое суток. История Loki и Tempo хранится в контейнерах и удаляется вместе с ними. Файлы журналов остаются в `logs/patterns-mini/`. Схема создаётся из [init.sql](src/main/resources/db/init.sql) и проверяется Hibernate. В демо один заказ создаёт одно событие. История Inbox хранится без очистки.
