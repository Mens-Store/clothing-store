# Testing — L'ESSENCE backend

> Фактическое состояние тестов: что покрыто, как запускается, что не проверено.
> Все цифры подтверждены прогоном и отчётами Maven Surefire в репозитории.

## 1. Резюме

| Параметр | Значение |
|---|---|
| Тестовый фреймворк | JUnit 5 (Jupiter) |
| Mocking | Mockito (`@ExtendWith(MockitoExtension.class)`, `@MockitoBean`) |
| Assertions | AssertJ |
| Веб-слой | Spring `@WebMvcTest` + `MockMvc` |
| Полный контекст | `@SpringBootTest` — только `MensClothingStoreApplicationTests.contextLoads` |
| Интеграционные тесты с БД | **Отсутствуют** (нет `@DataJpaTest`, нет Testcontainers) |
| Тестовые профили / `src/test/resources` | **Отсутствуют** |
| Файлов в `src/test/java` | 16 (14 тестовых классов + 2 helper-класса) |
| Тестовых классов без БД | 13 |
| Выполнено тестов (без `contextLoads`) | **130** |
| Результат прогона | 130 passed, 0 failures, 0 errors, 0 skipped |
| Команда прогона | `.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"` |

> `contextLoads` не входит в эти 130 тестов. Для его запуска нужны PostgreSQL
> и переменные окружения (`JWT_SECRET`, `DEV_DB_*`). В рамках документирования
> он не запускался; см. §5.

## 2. Состав тестов

| Класс | Тестов | Тип | Что проверяет |
|---|---|---|---|
| `AuthEndpointTest` | 10 | `@WebMvcTest` (`UserController` + security) | Логин/неверный пароль/disabled/сбой auth-инфраструктуры; регистрация при сбое создания корзины; refresh/rotate; невалидный refresh; logout; refresh-токен не принимается как access-токен |
| `CartControllerTest` | 13 | `@WebMvcTest` (`CartController` + security) | Анонимный доступ → 401; `GET/POST/PATCH/DELETE` корзины; валидация quantity; неактивный вариант; неизвестный вариант; чужие/несуществующие позиции |
| `CartServiceTest` | 19 | Mockito unit | `getCart` (пустая/отсутствующая/чужая корзина); `addItem` (новая позиция, увеличение, неактивные товар/вариант, лимит 20, неизвестный вариант); `updateItem`/`removeItem` и защита чужих позиций; `available=false` при нехватке остатка; выбор изображения цвета; `createForUser` и оборачивание ошибки репозитория |
| `CartTest` | 10 | Domain unit | Инварианты `Cart`/`CartItem`: добавление, совокупный лимит 20, неактивный вариант, изменение количества, удаление, неизвестная позиция |
| `JwtFilterTest` | 9 | `@WebMvcTest` + `JwtService` | Валидный токен admin; отсутствие/битый/истёкший/чужой-ключ токен; удалённый и disabled пользователь; невалидный токен на public endpoint; non-Bearer заголовок игнорируется |
| `JwtServiceTest` | 9 | Unit | Токен переживает перезапуск с тем же секретом; чужой секрет отклоняется; истёкший токен; настроенный TTL; токен другого пользователя; пустой/не-Base64/короткий секрет; отсутствующий/неположительный TTL |
| `PrivilegeEscalationTest` | 4 | `@WebMvcTest` | Регистрация игнорирует переданную клиентом роль ADMIN; customer не может изменить роль через User API; аноним не достигает role-management маршрутов; валидный логин работает |
| `SecurityAccessRulesTest` | 19 | `@WebMvcTest` | 401 для анонима, 403 для customer; структурированный JSON для URL- и method-level 403; права MANAGER/ADMIN на admin, inventory, financial, top-products; `PROFIT` только ADMIN; публичность каталога, `/uploads`, register/refresh/logout; неизвестный маршрут для customer |
| `GlobalExceptionHandlerTest` | 3 | `@WebMvcTest` (фильтры отключены) | Отсутствующий upload → 404; несопоставленный public route → 404; неожиданное исключение → 500 |
| `RefreshTokenGeneratorTest` | 5 | Unit | 256 бит энтропии, формат base64url 43 символа, уникальность, стабильный SHA-256 hex (64 символа), хеш не содержит сырой токен |
| `RefreshTokenServiceTest` | 16 | Mockito unit | Хранение только хеша; ротация в той же семье; неизвестный/битый/истёкший токен; reuse detection вне grace-окна отзывает семью; повтор внутри grace не отзывает; отозванный токен без замены; disabled user; logout идемпотентен; конкурентный refresh; наличие `@Lock(PESSIMISTIC_WRITE)` (через reflection); валидация expiration/grace |
| `UserPrincipalTest` | 10 | Unit / parameterized | Маппинг ролей в `ROLE_*` (включая parameterized по `UserRole`), отсутствие role → пустые authorities, нет неявных прав, `enabled` true/false |
| `UserServiceTest` | 3 | Mockito unit + proxy | Регистрация создаёт пользователя → корзину → токены; откат при сбое создания корзины; существующий email не создаёт корзину |
| `MensClothingStoreApplicationTests` | 1 | `@SpringBootTest` | `contextLoads` — **не входит** в прогон 130 тестов |

Вспомогательные файлы без тестов: `CartTestData`, `JwtTestSecrets`.

> Сумма по 13 классам: 10+13+19+10+9+9+4+19+3+5+16+10+3 = **130**.
> Для `UserPrincipalTest` Surefire считает 10 выполнений: 3 parameterized
> значения `UserRole` + 7 обычных методов.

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

### 3.3 Регистрация и вход (веб-слой)

- Успешный логин/refresh/logout, ошибки 401, disabled-пользователь, сбой
  auth-инфраструктуры, откат регистрации при сбое создания корзины.
- При этом реальные транзакции БД и реальные репозитории не участвуют:
  `@WebMvcTest` использует моки.

## 4. Что не покрыто тестами

| Область | Статус покрытия | Комментарий |
|---|---|---|
| `catalog` (публичный и админский) | Нет тестов | `ProductController`, `ProductService`, `ProductVariantService`, `ImageStorageService`, `ProductImageService`, мапперы, загрузка файлов |
| `categories` / `colors` / `sizes` | Нет тестов | Контроллеры и сервисы словарей |
| `inventory` | Нет тестов | `InventoryBalanceService`, `InventoryReservationService`, `InventoryExpirationScheduler`, DAO поиска, маппер |
| `analytics` | Нет тестов | `ProductAnalyticsService`, native SQL в `ProductAnalyticsDao` |
| `order` / `payment` / `delivery` / returns | Нет тестов | Реализации нет; тестировать нечего |
| JPA-маппинг и схема БД | Нет интеграционных тестов | Нет `@DataJpaTest`, Testcontainers, проверки миграций и FK/unique |
| Транзакции и блокировки | Частично / косвенно | `UserServiceTest` проверяет откат через proxy; `RefreshTokenServiceTest` — только аннотацию `@Lock`; реальная конкурентность в PostgreSQL не проверялась |
| `GlobalExceptionHandler` | 3 теста | Не проверены `EmailAlreadyExistsException`, `ProductVariantNotFoundException`, `IllegalStateException` при неактивной резервации, ошибки привязки enum/даты |
| Валидация DTO | Частично | Валидация cart quantity проверяется; остальные DTO — нет |
| `contextLoads` | Не подтверждён | Требует PostgreSQL/env; CI без БД, скорее всего, упадёт |
| Покрытие кода (JaCoCo) | Не настроено | В `pom.xml` нет плагина покрытия; процент неизвестен |

## 5. Запуск и окружение

### 5.1 Быстрый офлайн-прогон (без БД)

```powershell
.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"
```

- Не требует PostgreSQL и `JWT_SECRET`.
- Результат последнего прогона: **130 tests, 0 failures, 0 errors, 0 skipped**.
- Отчёты: `target/surefire-reports/*.txt`.

### 5.2 Полный прогон

```powershell
.\mvnw.cmd test
```

Запускает и `MensClothingStoreApplicationTests.contextLoads`. Это
`@SpringBootTest`, который поднимает контекст с активным профилем `dev`
(из `application.yml`) и требует:

- PostgreSQL (`DEV_DB_HOST`, `DEV_DB_PORT`, `DEV_DB_NAME`, `DEV_DB_USERNAME`,
  `DEV_DB_PASSWORD`) или локальный `application-dev.yml`;
- `JWT_SECRET` (Base64, ≥ 256 бит);
- `spring.jpa.hibernate.ddl-auto=update` создаст схему в dev-БД.

Без этого `contextLoads` не пройдёт. В репозитории нет `src/test/resources`
и тестового профиля, изолирующего тесты от dev-БД.

### 5.3 CI

`.github/workflows/ci.yml` выполняет:

```bash
./mvnw --batch-mode --no-transfer-progress verify
```

`verify` включает `contextLoads`, но CI не предоставляет PostgreSQL и
переменные окружения. Итог: без добавления сервиса БД/env или исключения
`contextLoads` CI-сборка нестабильна/падает именно на этом тесте. Подробнее —
в [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md).

## 6. Оценка качества тестов

### Сильные стороны

- Хорошее покрытие security-инвариантов: 401/403, роли, privilege escalation,
  disabled user, reuse detection refresh-токенов.
- Проверка реальных Spring Security-правил через `MockMvc`, а не только
  unit-моки.
- Тесты корзины проверяют как доменные инварианты, так и веб-слой с
  JSON-контрактом ошибок.
- `UserServiceTest` проверяет транзакционный откат через AOP-прокси, а
  `RefreshTokenServiceTest` — наличие pessimistic lock.

### Слабые стороны и риски

1. **Нет ни одного теста на каталог, склад и аналитику** — самые сложные
   запросы и инварианты остатков не защищены. Дефекты `variant.product` в
   `InventoryMovementSearchDao` и `costPrice` в `consumeReservation` тестами не
   ловятся.
2. **Нет интеграционных тестов с PostgreSQL** — маппинг сущностей, unique/FK,
   `ddl-auto`, реальные pessimistic lock и конкурентные сценарии не проверены.
3. **Нет тестов на транзакции заказа/оплаты** — их пока нет в коде; при
   реализации понадобятся интеграционные сценарии.
4. **`contextLoads` конфликтует с CI** — тест требует внешнюю БД, но CI её не
   поднимает.
5. **Нет тестов на обработку ошибок домена** — подтверждённые 500 вместо
   409/404 не покрыты.
6. **Нет проверки контракта всех 35 endpoints** — frontend-контракт
   (`Page` vs `PagedModel`, URL изображений) не зафиксирован тестами.

## 7. Рекомендации по развитию тестов

| Приоритет | Что добавить | Зачем |
|---|---|---|
| P0 | Исправить/изолировать `contextLoads`, чтобы CI был зелёным | Стабильная сборка |
| P0 | Тесты на `InventoryMovementSearchDao`/inventory API и `consume` с `costPrice` | Ловят подтверждённые критические дефекты |
| P0 | Тесты на `EmailAlreadyExistsException` → 409 и `ProductVariantNotFoundException` → 404 | Контракт ошибок |
| P1 | Testcontainers PostgreSQL: `@DataJpaTest` + repository-тесты, проверка Flyway-миграций | Реальные маппинг, FK, блокировки |
| P1 | Контрактные `@WebMvcTest` для catalog/admin/inventory/analytics | Покрытие 35 endpoints |
| P1 | Конкурентные интеграционные тесты: reserve/consume/release/expire, refresh rotation | Инварианты остатков и токенов |
| P2 | JaCoCo + минимальный порог по критичным пакетам | Измеримость покрытия |
| P2 | Тесты будущих order/payment/return сценариев (идемпотентность, webhook, откат) | Надёжность денежного контура |
| P2 | Тестовый профиль/`src/test/resources` и отдельная БД для тестов | Изоляция от dev-данных |

> Порядок и этапы внедрения — в [ROADMAP.md](ROADMAP.md), этап «Качество».

## 8. Матрица статусов

| Возможность | Статус |
|---|---|
| Unit-тесты domain/service (auth, refresh, cart) | Implemented |
| Web-slice тесты security и auth/cart | Implemented |
| Тесты inventory/catalog/analytics | Not Implemented |
| Интеграционные тесты с PostgreSQL | Not Implemented |
| Testcontainers | Not Implemented |
| Контрактные тесты всех endpoints | Not Implemented |
| CI с БД и зелёным `contextLoads` | Not Implemented |
| JaCoCo / coverage gate | Not Implemented |

## 9. Связанные документы

- [ROADMAP.md](ROADMAP.md) — этапы развития и улучшения тестирования.
- [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) — CI и окружение.
- [SECURITY.md](SECURITY.md) — проверяемые правила безопасности.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — контракт для будущих тестов.
