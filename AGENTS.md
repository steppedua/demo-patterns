# Контекст для LLM: demo-patterns

## Цель и границы
- Учебный доклад на русском о практическом выборе микросервисных паттернов.
- `docs/index.html` — автономный рассказ с моделью распределённого сбоя и расширенным справочником условий выбора, выгоды и цены паттернов; за 35 минут используется опорный маршрут, остальные карточки — для подготовки и вопросов. Inline CSS, без кликабельных ссылок и контролов, CDN, браузерных симуляций и сборки npm.
- Основной показ идёт на живом Java-стенде: ручные запросы в `docs/live-demo.http`, пояснения и маршрут на 35 минут в `docs/LIVE_DEMO.md`.
- Стенд: Java 25, Spring Boot 4.1.2, Spring Data JPA, PostgreSQL, Kafka, Resilience4j.
- Это один процесс, две схемы БД и отдельный брокер. Не называйте его независимо развёрнутыми микросервисами.
- Реализованы два кейса: transactional outbox/inbox и HTTP timeout/retry/circuit breaker.
- Saga, gateway, BFF и прочие паттерны объясняются в HTML и конспекте, но не реализованы в backend.

## Навигация
- `ordering/OrderService`: Order и OutboxMessage с готовым JSON payload в одной `@Transactional` операции. Сериализуется отдельный OrderCreatedEvent, не JPA entity.
- `outbox/OutboxRelay`: @SchedulerLock прямо на методе отправителя; bounded read → send → ACK → markPublished. `OutboxWorker` включает polling через OUTBOX_POLLING_ENABLED=true; по умолчанию ручной показ.
- `outbox/OutboxLockConfiguration`: ShedLock JDBC provider с ordering.shedlock и usingDbTime. `OutboxRepository` читает pending/историю/метрики и транзакционно отмечает каждую подтверждённую публикацию; entity не создаёт DTO.
- `demo/DemoController`: общие HTTP-маршруты заказов, состояния, relay и stock. Чтение делегируется `DemoSnapshotService`; транзакция REPEATABLE_READ находится в сервисе, DTO — `DemoSnapshot`. Только этот учебный read use case читает обе схемы. Счётчик дублей хранится в памяти и не входит в DB-снимок.
- `shipping/ShipmentService`: inbox claim и Shipment в одной DB-транзакции.
- `inventory/StockService`: HTTP GET с `@Retry` и `@CircuitBreaker`; настройки и явный порядок `Retry(CircuitBreaker(HTTP))` — в application.yml. `StockConfiguration` создаёт RestClient с таймаутами и метрики/listeners. `demo/StockDemoService` оформляет диагностику и reset; StockResult — demo DTO. Число физических попыток — метрика, не разность глобальных счётчиков внутри HTTP-ответа. Аннотации работают только через Spring proxy; тестировать реальный proxy и HTTP.
- `messaging/`: отдельный versioned event record; не сериализуйте JPA entities в Kafka.
- `src/main/resources/schema.sql`: начальная схема; Hibernate validate, не auto-update. Старой базе нужны миграции `docker/postgres/upgrade-outbox-payload.sql` и `upgrade-outbox-lock.sql`, без очистки данных. При смене стратегии блокировок остановить все старые relay.
- `docs/LIVE_DEMO.md` и `docs/live-demo.http`: ручной живой показ; `README.md`: запуск и фактический статус проверок.

## Инварианты, которые нужно сохранять
- Kafka send не входит в локальную JPA-транзакцию; не держите DB transaction вокруг сети. Sender вызывается через Spring/ShedLock proxy только из scheduler или HTTP вне бизнес-транзакций. Не добавляйте propagation-обходы. @SchedulerLock защищает весь запуск; короткий markPublished выполняется после ACK.
- Crash после ACK до mark может дать повтор. Не обещайте exactly-once.
- Inbox: уникальный eventId + атомарный `ON CONFLICT DO NOTHING` + effect в одной транзакции.
- Не заменяйте claim на `exists + save` или try/catch unique violation внутри повреждённой транзакции.
- Ошибка effect откатывает receipt, чтобы следующий повтор мог выполнить бизнес-операцию.
- Shipment с назначенным UUID использует `Persistable`, чтобы create делал INSERT, а не merge/update.
- Не retry ошибки валидации и OPEN breaker; изменение порядка декораторов меняет статистику и поведение.
- Timeout не означает, что удалённый side effect не произошёл. Платежи требуют стабильного ключа и проверки исхода.
- Не обходите @SchedulerLock прямым вызовом new/self-invocation. примитивный return type не поддерживается ShedLock, занятый запуск возвращает null. HTTP переводит его в published=0. lockAtMostFor должен превышать всю пачку с запасом; истечение срока допускает перекрытие отправок. Inbox обязателен. Не удаляйте строки shedlock вручную: provider кеширует их существование.
- Учебный listener явно делает все обрабатываемые исключения retryable через setClassifications, чтобы default logging recoverer не пропускал записи. Infinite retry блокирует partition; это демонстрационная политика, не production-рекомендация и не обработка JVM Error.

## Стиль и проверки
- Код должен быть понятен во время доклада: constructor injection, небольшие методы, явные транзакционные границы.
- Держите JPA entity, integration event и HTTP DTO отдельными. Не добавляйте слои без причины.
- Формат: Google Java Format 1.28.0 AOSP, `./gradlew spotlessApply` / `spotlessCheck`.
- Unit/HTTP: `./gradlew test`; настоящие PostgreSQL/Kafka: `docker compose --profile test run --build --rm tests`.
- Integration profile использует только `TEST_DB_URL`/`patterns_test`; `IntegrationDatabaseGuard` проверяет URL до `schema.sql`, а тесты проверяют фактическое имя БД перед TRUNCATE. Не указывайте рабочую БД.
- Структура HTML: `node --test scripts/test-talk.mjs`; дополнительно нужна ручная браузерная проверка.
- `processResources` копирует `docs/index.html` в static resources. Не создавайте вторую расходящуюся копию страницы.
- При изменении Java-кейсов обновляйте обзор HTML, живой сценарий и README; различайте реализованный код и рекомендации.
- Не публикуйте выдуманную частотность использования паттернов; связывайте рекомендации с условиями и компромиссами.
- Запускайте подходящие проверки и честно отмечайте невыполненные. Компиляция javac не заменяет Gradle/Boot startup.
