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
| Полный контекст | `@SpringBootTest` — `MensClothingStoreApplicationTests`, `FlywayMigrationIntegrationTest`, `CatalogRedisCacheIntegrationTest` |
| Интеграционные тесты с БД/Redis | Testcontainers PostgreSQL + Redis через `TestContainersConfiguration` |
| Тестовый профиль | `src/test/resources/application-test.yml`, `@ActiveProfiles("test")` |
| Тестовых классов | 43 |
| Выполнено тестов | **321** |
| Результат полного прогона | 321 passed, 0 failures, 0 errors, 0 skipped |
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
| Платежи и возвраты | `PaymentServiceTest`, `PaymentFlowServiceTest`, `RefundServiceTest`, `FakePaymentGatewayTest`, `DevPaymentControllerTest` | Платёжный поток, идемпотентность, возвраты, fake gateway |
| Склад и аналитика | `InventoryMovementSearchDaoTest`, `InventoryMapperTest`, `ProductAnalyticsServiceTest` | Маппинг движений/остатков, выборки аналитики |
| Общее | `GlobalExceptionHandlerTest` | Контракт ошибок 404/500 и обработка исключений |

### 2.2 Интеграционные тесты (Testcontainers)

| Класс | Тестов | Что проверяет |
|---|---|---|
| `FlywayMigrationIntegrationTest` | 2 | Применение `V1`–`V7` Flyway на чистой PostgreSQL 17, статус `SUCCESS`, Hibernate `validate`, точный набор 26 таблиц и их колонок; повторный `migrate()` на уже созданной схеме — no-op (0 новых миграций) |
| `CatalogRedisCacheIntegrationTest` | 9 | Cache miss → БД, затем hit из Redis без запроса в БД; разные ключи для фильтров/пагинации/сортировки и нормализация цен; разные TTL для `categories` и `catalogProducts`; инвалидация после создания категории, create/update/delete товара, изменения варианта и смены default-варианта; JSON-сериализация без `@class`; поддержка Java Time |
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
  заказов; реальные транзакции БД в этих тестах не участвуют (моки/срезы).

### 3.5 Flyway и схема БД

- На чистой PostgreSQL 17 (Testcontainers) применяются все 7 миграций `V1`–`V7`.
- Hibernate с `ddl-auto: validate` подтверждает соответствие маппинга сущностей
  созданной схеме при старте контекста.
- Проверяется точный список таблиц (26 таблиц приложения + `flyway_schema_history`)
  и колонок каждой таблицы.
- Повторный запуск `flyway.migrate()` на уже мигрированной БД не выполняет
  миграций и не меняет статусы истории.

## 4. Что не покрыто тестами

| Область | Статус покрытия | Комментарий |
|---|---|---|
| `inventory` | Частично | Есть unit-тесты DAO/маппера; нет интеграционных тестов reserve/consume/release/expire и конкурентности |
| `analytics` | Частично | Есть unit-тест сервиса; native SQL на реальной БД не проверяется |
| JPA-маппинг и схема БД | Частично | Flyway-миграции, точный набор таблиц/колонок и Hibernate `validate` проверяются на PostgreSQL; нет `@DataJpaTest`/repository-тестов ограничений, каскадов и блокировок |
| Транзакции и блокировки | Частично | `RefreshTokenServiceTest` проверяет только аннотацию `@Lock`; реальная конкурентность в PostgreSQL не проверялась |
| Недоступность Redis | Unit-уровень | `LoggingCacheErrorHandlerTest` и `CatalogCacheInvalidatorTest` проверяют проглатывание ошибок; отдельный интеграционный сценарий с остановленным Redis не добавлен |
| Валидация DTO | Частично | Валидация cart quantity и части каталога проверяется; остальные DTO — нет |
| Покрытие кода (JaCoCo) | Не настроено | В `pom.xml` нет плагина покрытия; процент неизвестен |

## 5. Запуск и окружение

### 5.1 Полный прогон (unit + integration)

```powershell
.\mvnw.cmd verify
```

- Нужен запущенный Docker: Testcontainers сам поднимает PostgreSQL 17 и Redis 7.
- Не требует внешней БД, production Redis или production-секретов.
- Результат последнего прогона: **321 tests, 0 failures, 0 errors, 0 skipped**.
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

1. **Нет интеграционных тестов склада** — reserve/consume/release/expire и
   конкурентные сценарии не защищены.
2. **Нет полноценных JPA/repository-тестов** — Flyway/`validate` покрывают
   структуру схемы, но unique/FK/каскады и pessimistic lock на реальной БД
   проверяются ограниченно.
3. **Недоступность Redis проверяется на unit-уровне** — отдельный интеграционный
   тест с остановленным Redis можно добавить при развитии кэша.
4. **Нет проверки контракта всех endpoints** — frontend-контракт (`Page` vs
   `PagedModel`, URL изображений) зафиксирован не полностью.
5. **Нет JaCoCo/coverage gate** — измеримость покрытия отсутствует.

## 7. Рекомендации по развитию тестов

| Приоритет | Что добавить | Зачем |
|---|---|---|
| P0 | Интеграционные тесты reserve/consume/release/expire и конкурентности | Инварианты остатков |
| P0 | Тесты на `EmailAlreadyExistsException` → 409 и `ProductVariantNotFoundException` → 404 | Контракт ошибок |
| P1 | `@DataJpaTest` + repository-тесты ограничений/каскадов и блокировок | Проверка FK, unique и pessimistic lock на реальной БД |
| P1 | Контрактные `@WebMvcTest` для оставшихся catalog/admin/inventory/analytics endpoints | Полное покрытие API |
| P1 | Интеграционный тест поведения при недоступном Redis | Проверка fallback на реальном соединении |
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
| Интеграционные тесты склада/конкурентности | Not Implemented |
| JaCoCo / coverage gate | Not Implemented |

## 9. Связанные документы

- [redis-caching.md](redis-caching.md) — Redis-кэш, ключи, TTL, инвалидация.
- [ROADMAP.md](ROADMAP.md) — этапы развития и улучшения тестирования.
- [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) — CI и окружение.
- [SECURITY.md](SECURITY.md) — проверяемые правила безопасности.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — контракт для будущих тестов.
