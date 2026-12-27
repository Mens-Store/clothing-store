# Testing — Mens Clothing Store backend

> Фактическое состояние тестов: что покрыто, как запускается, что не проверено.
> Цифры подтверждены полным прогоном `./mvnw --batch-mode --no-transfer-progress
> verify`.

## 1. Резюме

| Параметр | Значение |
|---|---|
| Тестовый фреймворк | JUnit 5 (Jupiter) |
| Mocking | Mockito (`@ExtendWith(MockitoExtension.class)`, `@MockitoBean`) |
| Assertions | AssertJ |
| Веб-слой | Spring `@WebMvcTest` + `MockMvc` |
| Полный контекст | `@SpringBootTest` — `MensClothingStoreApplicationTests`, `FlywayMigrationIntegrationTest`, `CatalogRedisCacheIntegrationTest`, `CatalogCacheFailureIntegrationTest`, `InventoryReservationIntegrationTest`, `CheckoutPaymentIntegrationTest` |
| Интеграционные тесты с БД/Redis | Testcontainers PostgreSQL + Redis через `TestContainersConfiguration` |
| Тестовый профиль | `src/test/resources/application-test.yml`, `@ActiveProfiles("test")` |
| Тестовых классов | 50 |
| Выполнено тестов | **355** |
| Результат полного прогона | 355 passed, 0 failures, 0 errors, 0 skipped |
| Команда полного прогона | `.\mvnw.cmd verify` (нужен Docker для Testcontainers) |

## 2. Состав тестов

### 2.1 Unit- и web-slice тесты

| Группа | Классы | Что проверяют |
|---|---|---|
| Аутентификация и безопасность | `AuthEndpointTest`, `JwtFilterTest`, `JwtServiceTest`, `PrivilegeEscalationTest`, `SecurityAccessRulesTest`, `RefreshTokenGeneratorTest`, `RefreshTokenServiceTest`, `UserPrincipalTest`, `UserServiceTest` | JWT, refresh-ротация, reuse detection, grace-окно, права доступа, 401/403, защита от privilege escalation, откат регистрации |
| Корзина | `CartControllerTest`, `CartServiceTest`, `CartTest` | Инварианты корзины, лимит 20, доступность варианта, ownership, JSON-ошибки |
| Каталог и словари | `CatalogReferenceControllerTest`, `CatalogReferenceServiceTest`, `CatalogProductServiceTest`, `ProductServiceTest`, `ProductVariantControllerTest`, `ProductMapperTest` | Маппинг DTO, валидация, создание/обновление товара, публикация событий кэша, ключ каталога и восстановление `Page` |
| Redis-кэш (unit) | `CatalogCacheKeyTest`, `CatalogCacheReaderTest`, `CatalogCacheInvalidatorTest`, `CatalogCacheEventListenerTest`, `LoggingCacheErrorHandlerTest` | Формат и нормализация ключей, маппинг строк DAO, очистка кэшей, маршрутизация событий, безопасная обработка ошибок Redis |
| Заказы и checkout | `OrderTest`, `CheckoutServiceTest`, `CheckoutControllerTest`, `OrderControllerTest`, `AdminOrderControllerTest`, `OrderServiceTest`, `OrderExpirationServiceTest`, `OrderExpirationSchedulerTest` | Расчёт заказа, идемпотентность checkout, статусы, отмена/истечение, доступ ролей |
| Платежи и возвраты | `PaymentServiceTest`, `PaymentFlowServiceTest`, `RefundServiceTest`, `RefundReconciliationSchedulerTest`, `FakePaymentGatewayTest`, `UnconfiguredPaymentGatewayTest`, `DevPaymentControllerTest` | Платёжный поток, идемпотентность, возвраты, reconciliation PENDING-возвратов, fake gateway и fail-closed prod placeholder |
| Склад и аналитика | `InventoryMovementSearchDaoTest`, `InventoryMapperTest`, `InventoryMovementTest`, `InventoryReservationServiceTest`, `ProductAnalyticsServiceTest` | Маппинг движений/остатков, инварианты движения, release/consume/expire-конфликты, выборки аналитики |
| Общее | `GlobalExceptionHandlerTest` | Контракт ошибок 400/404/409/502/500 и обработка исключений |

### 2.2 Интеграционные тесты (Testcontainers)

| Класс | Тестов | Что проверяет |
|---|---|---|
| `FlywayMigrationIntegrationTest` | 3 | Применение `V1`–`V8` Flyway на чистой PostgreSQL 17, статус `SUCCESS`, Hibernate `validate`, точный набор 26 таблиц и их колонок, наличие CHECK/FK-ограничений и индексов V8; повторный `migrate()` на уже созданной схеме — no-op (0 новых миграций) |
| `CatalogRedisCacheIntegrationTest` | 9 | Cache miss → БД, затем hit из Redis без запроса в БД; разные ключи для фильтров/пагинации/сортировки и нормализация цен; разные TTL для `categories` и `catalogProducts`; инвалидация после создания категории, create/update/delete товара, изменения варианта и смены default-варианта; JSON-сериализация без `@class`; поддержка Java Time |
| `CatalogCacheFailureIntegrationTest` | 2 | При исключениях Redis чтение каталога падает обратно в БД, а write-операции и инвалидация кэша не ломают бизнес-операцию |
| `InventoryReservationIntegrationTest` | 6 | Резервирование → consume со списанием остатка и `SALE`-движением; идемпотентный release; expire и конфликт consume/повторного release; истечение заказа после уже истёкшего резерва; конкурентное резервирование без oversell (pessimistic lock); отказ БД на отрицательный остаток и висячую ссылку `order_id` |
| `CheckoutPaymentIntegrationTest` | 4 | Полный checkout → payment SUCCEEDED → reservation CONSUMED + SALE → PROFIT-аналитика → полный refund (включая повтор с тем же ключом и 409 при удалении товара с зависимостями); идемпотентный checkout; возврат заказа в статусе `SHIPPED`; истечение заказа и late-capture с автоматическим возвратом |
| `MensClothingStoreApplicationTests` | 1 | `contextLoads`: загрузка полного контекста с PostgreSQL и Redis в Testcontainers |

Тестовый профиль `test` автоматически поднимает контейнеры PostgreSQL 17 и
Redis 7 через `TestContainersConfiguration` (`@ServiceConnection`). Production
Redis/PostgreSQL не используются. Тесты кэша изолированы: перед каждым тестом
кэши очищаются, тестовые данные создаются с уникальными именами/slug/SKU.

## 3. Что реально проверено

### 3.1 Аутентификация и безопасность

- Генерация/парсинг JWT, HMAC-подпись, TTL, обязательность и длина секрета.
- `JwtFilter`: загрузка пользователя из БД, проверка `enabled` и ролей.
- Refresh: формат токена, хеширование, ротация, reuse detection, grace-окно,
  logout, конкурентный refresh, pessimistic lock (на уровне аннотации).
- URL-правила Spring Security и `@PreAuthorize` для аналитики.
- Отсутствие privilege escalation через DTO регистрации и User API.
- Структурированные 401/403/404/500 в проверенных сценариях.

### 3.2 Корзина

- Доменные инварианты `Cart`: лимит 20, неактивный вариант, операции над
  позициями.
- Сервисные сценарии с моками репозиториев: изоляция корзины пользователя,
  обработка ошибок, расчёт `available`, выбор изображения.
- Контроллер + security: коды ответов, JSON-ошибки, доступ только владельцу.

### 3.3 Каталог и Redis-кэш

- Публичный каталог: маппинг `CatalogProductResponse`, восстановление `Page`
  с исходным `Pageable`, ключ с `categoryId`, ценами, пагинацией и сортировкой.
- Redis cache-aside: реальные hit/miss, TTL, JSON-сериализация DTO и Java Time,
  отсутствие полиморфного `@class`.
- Инвалидация после commit: категории, товары, варианты, цвета (default
  variant) и изображения; ошибки Redis не ломают бизнес-операцию.
- Категории: маппинг `parentId`/`active`, сортировка по имени, создание и
  публикация `CategoryChangedEvent`.

### 3.4 Заказы, checkout, платежи, возвраты

- Unit- и web-slice-тесты потоков checkout, оплаты, возвратов и истечения
  заказов.
- Интеграционные тесты на реальных PostgreSQL/Redis (Testcontainers):
  checkout → payment → reservation/consume → PROFIT-аналитика → полный refund;
  идемпотентность checkout и refund; возврат заказа в `SHIPPED`; истечение
  заказа и late-capture; reserve/consume/release/expire и конкурентное
  резервирование без oversell; отказы БД-ограничений.

### 3.5 Flyway и схема БД

- На чистой PostgreSQL 17 (Testcontainers) применяются все 8 миграций `V1`–`V8`.
- Hibernate с `ddl-auto: validate` подтверждает соответствие маппинга сущностей
  созданной схеме при старте контекста.
- Проверяется точный список таблиц (26 таблиц приложения + `flyway_schema_history`)
  и колонок каждой таблицы.
- Повторный запуск `flyway.migrate()` на уже мигрированной БД не выполняет
  миграций и не меняет статусы истории.

## 4. Что не покрыто тестами

| Область | Статус покрытия | Комментарий |
|---|---|---|
| `inventory` | Покрыто | Unit-тесты + интеграционные reserve/consume/release/expire, гонка резервирования и DB constraints |
| `analytics` | Частично | Unit-тест сервиса + интеграционная проверка PROFIT/SALES на реальных данных checkout; отдельные SQL-тесты всех фильтров не выделены |
| JPA-маппинг и схема БД | Покрыто | Flyway V1–V8, точный набор таблиц/колонок, Hibernate `validate`, наличие V8 constraints/indexes, отказ FK/CHECK на реальной PostgreSQL |
| Транзакции и блокировки | Частично | Конкурентное резервирование и pessimistic lock проверены; конкурентные refresh/checkout-гонки отдельными тестами не выделены |
| Недоступность Redis | Покрыто | Unit-тесты error handler + интеграционный fallback при исключениях Redis (`CatalogCacheFailureIntegrationTest`) |
| Валидация DTO | Частично | Валидация cart quantity и части каталога проверяется; остальные DTO — нет |
| Покрытие кода (JaCoCo) | Не настроено | В `pom.xml` нет плагина покрытия; процент неизвестен |

## 5. Запуск и окружение

### 5.1 Полный прогон (unit + integration)

```powershell
.\mvnw.cmd verify
```

- Нужен запущенный Docker: Testcontainers сам поднимает PostgreSQL 17 и Redis 7.
- Не требует внешней БД, production Redis или production-секретов.
- Результат последнего прогона: **355 tests, 0 failures, 0 errors, 0 skipped**.
- Отчёты: `target/surefire-reports/*.txt`.

### 5.2 Только Flyway-интеграция

```powershell
.\mvnw.cmd test "-Dtest=FlywayMigrationIntegrationTest"
```

### 5.3 Только Redis-интеграция

```powershell
.\mvnw.cmd test "-Dtest=CatalogRedisCacheIntegrationTest"
```

### 5.4 Только unit-тесты Redis-компонентов

```powershell
.\mvnw.cmd test "-Dtest=CatalogCacheKeyTest,CatalogCacheReaderTest,CatalogCacheInvalidatorTest,CatalogCacheEventListenerTest,LoggingCacheErrorHandlerTest"
```

### 5.5 CI

`.github/workflows/ci.yml` выполняет `docker info` и
`./mvnw --batch-mode --no-transfer-progress verify` на `ubuntu-latest`.
Docker доступен на runner по умолчанию, поэтому все тесты, включая
Testcontainers-интеграцию, запускаются без отключений.

## 6. Сильные и слабые стороны

### Сильные стороны

- Покрыты security-инварианты: 401/403, роли, privilege escalation, disabled
  user, reuse detection refresh-токенов.
- Проверяются реальные Spring Security-правила через `MockMvc`.
- Есть реальная интеграция с PostgreSQL и Redis через Testcontainers:
  cache hit/miss, TTL, сериализация, инвалидация после commit.
- Тесты кэша изолированы и не зависят от порядка выполнения.

### Слабые стороны и риски

1. **Конкурентные сценарии покрыты частично** — гонка резервирования
   проверена; конкурентные refresh rotation и checkout отдельными
   интеграционными тестами не выделены.
2. **Нет полного набора JPA/repository-тестов** — Flyway/`validate`, V8
   constraints и ключевые FK/CHECK проверяются на PostgreSQL; остальные
   каскады и pessimistic lock покрыты точечно.
3. **Недоступность Redis проверяется через подменённый CacheManager** —
   сценарий с реально остановленным контейнером Redis не добавлен.
4. **Нет проверки контракта всех endpoints** — frontend-контракт (`Page` vs
   `PagedModel`, URL изображений) зафиксирован не полностью.
5. **Нет JaCoCo/coverage gate** — измеримость покрытия отсутствует.

## 7. Рекомендации по развитию тестов

| Приоритет | Что добавить | Зачем |
|---|---|---|
| P1 | `@DataJpaTest` + repository-тесты остальных ограничений/каскадов | Проверка FK, unique и pessimistic lock на реальной БД |
| P1 | Контрактные `@WebMvcTest` для оставшихся catalog/admin/inventory/analytics endpoints | Полное покрытие API |
| P1 | Интеграционный тест с реально остановленным Redis | Проверка fallback на реальном соединении |
| P2 | JaCoCo + минимальный порог по критичным пакетам | Измеримость покрытия |
| P2 | Конкурентные тесты refresh rotation и checkout | Надёжность критичных сценариев |

## 8. Матрица статусов

| Возможность | Статус |
|---|---|
| Unit-тесты domain/service (auth, refresh, cart, catalog, orders, payment) | Implemented |
| Web-slice тесты security, auth, cart, checkout, orders, payment | Implemented |
| Redis unit-тесты (ключи, инвалидация, error handler) | Implemented |
| Flyway-миграции + Hibernate `validate` на PostgreSQL | Implemented |
| Интеграционные тесты с Testcontainers PostgreSQL + Redis | Implemented |
| Тестовый профиль и изоляция от dev/prod | Implemented |
| CI с Docker и полным `verify` | Implemented |
| Интеграционные тесты склада/конкурентности/checkout/refund | Implemented |
| JaCoCo / coverage gate | Not Implemented |

## 9. Связанные документы

- [redis-caching.md](redis-caching.md) — Redis-кэш, ключи, TTL, инвалидация.
- [ROADMAP.md](ROADMAP.md) — этапы развития и улучшения тестирования.
- [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) — CI и окружение.
- [SECURITY.md](SECURITY.md) — проверяемые правила безопасности.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — контракт для будущих тестов.
