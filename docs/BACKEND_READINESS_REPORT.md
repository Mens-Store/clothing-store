# Backend Readiness Report — аудит готовности backend

Дата аудита: 2026-12-17. Ветка: `feature/cart`. Аудит **read-only**: исходный код не изменялся; созданы только документы в `docs/`. В рабочем дереве остаётся незакоммиченное изменение `src/main/java/com/example/mens_clothing_store/user/service/UserService.java` (не трогалось и учтено в отчёте).

> **Актуальное примечание (2026-12-27):** отчёт ниже — исторический снимок на
> 2026-12-17; многие перечисленные дефекты и «не реализовано» уже закрыты.
> Текущее состояние: Flyway `V1`–`V8` покрывает все 26 таблиц (`ddl-auto:
> validate` во всех профилях, `FlywayMigrationIntegrationTest`), checkout /
> orders / payments / refunds реализованы, `InventoryMovementSearchDao` и
> `InventoryMapper` исправлены, `login` нормализует email, доменные конфликты
> и FK-нарушения маппятся в 409/404, `SALE` допускает `null` costPrice,
> `totalElements` для PROFIT считает только товары с известной себестоимостью,
> Redis-кэш имеет fallback при ошибках, добавлены Actuator `/actuator/health`,
> non-root Dockerfile и Testcontainers-тесты склада/checkout/refund.
> Полный прогон: **355 тестов в 50 классах, 0 failures/errors**.
> Остаются открытыми: production-платёжный провайдер/webhook (fail-closed
> placeholder), rate limiting/lockout, отзыв access-токенов/HTTPS/CORS env,
> API возвратов/профиля/адресов/`DeliveryPoint`/атрибутов, API `costPrice`,
> OpenAPI, JaCoCo. Приведённые ниже разделы 3–8 не переписаны и отражают
> состояние на дату первичного аудита.

## 1. Краткий вывод

Backend представляет собой модульный монолит на Spring Boot **4.1.2**, Java 21, Spring MVC, Spring Data JPA/Hibernate, Spring Security, PostgreSQL. Фактически реализованы:

- регистрация/логин/refresh-rotation/logout (JWT + opaque refresh token);
- публичный каталог (список с фильтрами по категории/цене, карточка товара);
- корзина с ownership-проверкой;
- админское создание/чтение/обновление/удаление товаров, создание/чтение/обновление вариантов;
- создание категорий/цветов/размеров (без списков);
- склад: остатки, приход/списание/корректировка/порог, резервации, планировщик истечения;
- аналитика по SALE-движениям (top-products, financial).

**Не реализованы на уровне API:** заказы/checkout, оплата, доставка, возвраты, адреса, профиль, управление пользователями, CRUD справочников (кроме create), управление изображениями, списки/удаление/деактивация вариантов, OpenAPI, миграции схемы.

**Итоговая готовность:** backend **не готов** к полноценному e-commerce frontend (нельзя оформить/оплатить заказ, нет профиля/адресов/истории). Для ограниченного MVP (каталог + авторизация + корзина + демо-админка каталога/склада) usable при условии исправления критических дефектов и знания ограничений.

## 2. Архитектура и модули

Пакеты `com.example.mens_clothing_store`:

| Модуль | Что есть | Состояние |
|---|---|---|
| `user` | `UserController` (`/api/auth`), `UserService`, `RefreshTokenService`, `MyUserDetailsService`, `Users`, `RefreshToken`, `Address`, `UserProfile`, `DeliveryPoint`, DTO | Auth работает; профиль/адреса/управление пользователями — только модели/DTO; `UserProfile` не создаётся |
| `cart` | `CartController`, `CartService`, `Cart`, `CartItem`, `CartRepository`, `CartMapper`, DTO | Работает, покрыт unit/MockMvc тестами; нет проверки остатка при add/update |
| `catalog` | `CatalogProductController` (публичный), `ProductController`, `ProductVariantController`, `CategoryController`, `ColorController`, `SizeController`; сервисы, мапперы, сущности, репозитории, `CatalogProductDao` (JDBC), `ImageStorageService`, `ProductImageService` | Публичное чтение и базовое админ-создание работают; есть дефекты URL/active/404-500, нет CRUD и списков справочников |
| `inventory` | `InventoryController`, `InventoryMovementController`, `InventoryReservationController`; сервисы, DAO (Criteria), mapper, сущности, enum'ы, scheduler | Остатки/операции/резервации в основном есть; движения сломаны, consume продажи требует costPrice, который не задаётся |
| `analytics` | `ProductAnalyticsController`, `ProductAnalyticsService`, `ProductAnalyticsDao` (native SQL), DTO | Работает по SALE-движениям; зависит от отсутствующих продаж/заказов |
| `order` | DTO (`CreateOrderRequest`, `OrderResponse`, `OrderItemResponse`, `UpdateOrderStatusRequest`), сущности (`Order`, `OrderItem`, `ReturnRequest`, `ReturnItem`), enum'ы | Только модели/DTO; контроллеров/сервисов/репозиториев нет |
| `payment` | `Payment`, `PaymentProvider`, `PaymentStatus` | Только модель/enum'ы |
| `delivery` | `Delivery`, `DeliveryMethod`, `DeliveryProvider`, `DeliveryStatus` | Только модель/enum'ы |
| `common` | `SecurityConfiguration`, `JwtFilter`, `JwtService`, `RefreshToken*`, error handlers, `ApiErrorResponse`, `ImageWebConfig` | Security/error-каркас работает; часть исключений не обработана |

**Контроллеры/endpoint'ы:** 12 контроллеров, **35 HTTP mappings** (не 38): auth 4, публичный каталог 2, корзина 4, админ-товары 5, админ-варианты 4, категории/цвета/размеры 3, склад-балансы 6, движения 1, резервации 4, аналитика 2.

**Транзакции/блокировки:** `@Transactional` в сервисах; `RefreshTokenRepository.findByTokenHashForUpdate` и `InventoryBalanceRepository.findByVariantIdForUpdate`/`InventoryReservationRepository.findByIdForUpdate` используют `PESSIMISTIC_WRITE`; у `Cart`, `InventoryBalance`, `Order`, `Payment`, `Delivery` есть `@Version`. `RefreshTokenService.rotate` — `noRollbackFor = InvalidRefreshTokenException` для сохранения отзыва family.

**БД/миграции:** `dev` — `ddl-auto: update`, `show-sql: true`; `prod` — `ddl-auto: validate`, `spring.flyway.enabled: true`; зависимости Flyway закомментированы в `pom.xml`. В `src/main/resources/db/migration/` только `V1__create_products_table.sql` (пустой) и `V2__create_refresh_tokens_table.sql` (создаёт только `refresh_tokens`; комментарий сам признаёт, что Flyway не включён). Остальные таблицы в prod-миграциях отсутствуют.

**Security:** stateless, CSRF off, `JwtFilter` перед `UsernamePasswordAuthenticationFilter`; access JWT без ролей, роль и `enabled` читаются из БД на каждом запросе; CORS только `localhost:5173/3000` и `192.168.0.15:5173`; `anyRequest().denyAll()`.

## 3. Матрица готовности

| Область | Статус | Комментарий |
|---|---|---|
| Регистрация | Частично | Работает, но дубликат email → 500; имя/фамилия не сохраняются |
| Логин | Частично | Работает, но в рабочем дереве нет нормализации email (дефект) |
| Refresh/logout | Работает (unit/MockMvc) | Rotation, reuse detection, grace 5s, family revocation; access не отзывается |
| Роли/authorization | Работает (тесты) | `CUSTOMER/MANAGER/ADMIN`; нет управления пользователями/ролями; нет `/me` |
| Публичный каталог | Работает с ограничениями | Нет поиска/сортировки/списка категорий; URL изображений сырой |
| Карточка товара | Работает, есть дефекты | Нет сортировки изображений/цветов; NPE при отсутствии баланса; URL сырой |
| Корзина | Работает с ограничениями | Нет проверки/резерва остатка; totals включают недоступное; ownership ок |
| Админ-каталог | Частично | Create/list/get/update/delete/products variants; `active` не обновляется; списков справочников нет; id не возвращаются |
| Изображения | Частично | Только multipart при создании товара; нет CRUD/переупорядочивания; файлы не удаляются при delete; >10 total → 500 |
| Склад: балансы/операции | Работает по коду | receipt/write-off/adjustment/threshold; unit-тестов нет |
| Склад: движения | Сломан | `variant.join("product")` → вероятный 500; `productName` = имя цвета |
| Склад: резервации | Частично | Создание/список/release/consume; consume продажи падает из-за `costPrice=null`; state errors → 500 |
| Аналитика | Частично | Эндпоинты есть; без SALE-движений пусто; imageUrl=null; count PROFIT может расходиться |
| Заказы/checkout | Не реализовано | Только DTO/модели; `Order.addItem` и `OrderItem` конструктор закомментированы |
| Оплата | Не реализовано | Только модель/enum'ы |
| Доставка | Не реализовано | Только модель/enum'ы |
| Возвраты | Не реализовано | Только модель/enum'ы |
| Профиль/адреса | Не реализовано | Только модели/DTO |
| Ошибки | Частично | Единый `ApiErrorResponse`, но много необработанных исключений → 500 |
| CORS/prod config | Не готово | Origins захардкожены под localhost; prod upload-dir/multipart не настроены |
| Миграции/схема | Не готово | Flyway отключён, миграций почти нет; prod `validate` |
| OpenAPI/документация | Отсутствует | Нет springdoc/OpenAPI, README нет; контракт собран в `docs/` |
| Тесты | Частично | 130 unit/MockMvc тестов проходят; нет интеграционных с PostgreSQL; `contextLoads` требует окружение; каталог/склад/аналитика не покрыты |

## 4. Блокеры и дефекты

Формат: **Severity**, локация, что не так, сценарий, почему важно, исправление, тест.

### B1. Нет checkout/заказов/оплаты/доставки/возвратов — Critical (функциональный блокер)
- **Локация:** модули `order`, `payment`, `delivery` (только модели/DTO/enum'ы; нет контроллеров/сервисов/репозиториев).
- **Что не так:** нельзя создать заказ, получить адрес, инициировать оплату, оформить доставку/возврат.
- **Сценарий:** пользователь наполняет корзину и нажимает «Оформить»/«Оплатить» — вызывать нечего.
- **Почему важно:** это ключевая бизнес-ценность магазина; без неё backend — каталог с корзиной.
- **Исправление:** реализовать order/checkout (снимки цен/адреса, резервирование через `InventoryReservationService`, отмена/истечение), payment adapter (TBANK/YOOMONEY, callback, идемпотентность), delivery adapter, returns.
- **Тесты:** интеграционные сценарии заказа/оплаты/отмены/резерва с PostgreSQL/Testcontainers.

### B2. `InventoryMovementSearchDao` — неверный join `variant.product` — Critical
- **Локация:** `src/main/java/.../inventory/dao/InventoryMovementSearchDao.java:45,50`.
- **Что не так:** Criteria-запрос делает `variant.join("product")` и `variantFetch.fetch("product")`, но у `ProductVariant` нет поля `product` (есть `productColor` → `product`).
- **Сценарий:** любой `GET /api/admin/inventory/movements` → исключение при построении запроса → `500 "Internal server error"`.
- **Почему важно:** история складских движений недоступна; аудит остатков невозможен.
- **Исправление:** join через `variant.join("productColor").join("product")` (или fetch chain), как в `InventoryBalanceSearchDao`; добавить интеграционный тест.
- **Дополнительно:** `InventoryMapper.toMovementResponse` (строка 45) заполняет `productName` именем цвета; заменить на `product.getName()`.

### B3. Consume резервации всегда падает без ручного costPrice — Critical
- **Локация:** `InventoryBalance.costPrice` (default `null`), `InventoryReservationService.consumeReservation` (строки ~151–160), `InventoryMovement.validatePrices` (строки ~138–153); нет endpoint/сервиса установки costPrice.
- **Что не так:** для `SALE` требуется `costPrice != null && >= 0`; через API себестоимость не задаётся.
- **Сценарий:** менеджер создаёт резервацию и вызывает `PUT .../consumed` → `400 "Cost price must be non-negative"`; продажа не фиксируется, аналитика пуста.
- **Почему важно:** блокирует продажи, списание остатка, revenue/profit-аналитику.
- **Исправление:** добавить управление costPrice (например, операция receipt с себестоимостью или отдельный endpoint), либо пересмотреть модель; покрыть тестом consume.
- **Тест:** создать вариант → receipt с costPrice → reservation → consume → 204, SALE movement, аналитика видит продажу.

### B4. Регистрация: дубликат email → 500 — High
- **Локация:** `UserService.register:44` бросает `EmailAlreadyExistsException`; `GlobalExceptionHandler` не содержит handler для него.
- **Сценарий:** повторная регистрация того же email → `500 "Internal server error"` вместо 409.
- **Почему важно:** плохой UX, раскрывает отсутствие обработки доменных ошибок; фронтенд не может показать понятное сообщение.
- **Исправление:** handler на `EmailAlreadyExistsException` → 409 с сообщением `"Email already exists"` (или 400 по принятому контракту), тест MockMvc.

### B5. Логин не нормализует email — High (текущее незакоммиченное изменение)
- **Локация:** `UserService.login:65` передаёт `request.email()`; `MyUserDetailsService` ищет точным `findByEmail`; регистрация нормализует.
- **Сценарий:** пользователь зарегистрировался как `User@Example.com` (сохранён `user@example.com`), логинится с тем же `User@Example.com` → `401 "Invalid email or password"`.
- **Почему важно:** кажется, что пароль неверный; ломает вход.
- **Исправление:** нормализовать email перед `AuthenticationManager` (и согласовать с существующими данными), тест.
- **Примечание:** это незакоммиченное изменение в рабочем дереве; не откатывать без решения владельца.

### B6. URL изображений непоследовательны — High для frontend
- **Локация:** `ProductMapper.toProductImageResponse:56` возвращает `storageKey`; `CatalogProductDao` `primaryImage` = `pi.storage_key`; `CartMapper`/`ImageStorageService.getImageUrl` возвращают `/uploads/{key}`; `ProductAnalyticsService` всегда `imageUrl=null`.
- **Сценарий:** frontend подставляет `url` из каталога в `<img src>` → `products/uuid.jpg` вместо `/uploads/products/uuid.jpg` → 404/битая картинка.
- **Почему важно:** ломает витрину и админку; разные форматы в одном API.
- **Исправление:** единый маппер URL (`/uploads/...`) для всех ответов; тест JSON-контракта. Пока frontend нормализует вручную.

### B7. `PUT /api/admin/products/{id}` игнорирует `active` — High
- **Локация:** `ProductService.updateProduct:148–160`; `ProductUpdateRequest.active` обязателен, но не применяется.
- **Сценарий:** менеджер отправляет `active=false`, получает 200, но товар остаётся активным и виден в публичном каталоге.
- **Почему важно:** нельзя скрыть товар из продажи; бизнес-инвариант нарушен.
- **Исправление:** применять `activate()/deactivate()` по `active`, тест.

### B8. Необработанные доменные исключения → 500 (404/409 ожидаются) — High
- **Локация:**
  - `ProductVariantService.createVariant:108` — `ProductColorNotFoundException` (нет handler) → 500;
  - `ProductVariantService.updateVariant:171` — `ProductVariantNotFoundException` (нет handler; handler есть только для `ProductVariantNotFound` с другим именем!) → 500;
  - `InventoryReservationService.releaseReservation/consumeReservation` — `IllegalStateException` (не активна/просрочена) → 500;
  - `Product.addImage` — `IllegalStateException` при >10 изображений на товар → 500;
  - `EmailAlreadyExistsException` → 500 (см. B4);
  - `DataIntegrityViolationException` (дубликаты категорий/цветов/размеров, FK при delete) → 500.
- **Сценарий:** ошибки пользователя/менеджера возвращают 500, frontend не различает.
- **Исправление:** добавить handlers (404 для not found, 409/400 для state/limit/conflict), аудит имён исключений (`ProductVariantNotFound` vs `ProductVariantNotFoundException`), тесты.
- **Дополнительно:** неверные query-параметры (`MethodArgumentTypeMismatchException`, `MissingServletRequestParameterException`, `HttpMediaTypeNotSupportedException`, `MaxUploadSizeExceededException`) не обработаны и, вероятно, перехватываются `@ExceptionHandler(Exception.class)` → 500. Проверить/добавить 400/413/415.

### B9. Изображения: общий лимит 10 и prod multipart — High
- **Локация:** `ProductImageService.createImages` проверяет `images.size() > 10` на группу; `Product.addImage` бросает `IllegalStateException` при общем размере ≥10 (до добавления 11-го); `application-prod.yml` не задаёт multipart limits/upload-dir.
- **Сценарий:** common 6 + color 5 → 500; в prod загрузка >1 MB (дефолт Spring Boot) может упасть с 500; без `APP_STORAGE_UPLOAD_DIR` контекст не стартует (`@Value("${app.storage.upload-dir}")`).
- **Исправление:** проверять общий лимит заранее и возвращать 400; задать prod multipart/upload-dir; handler `MaxUploadSizeExceededException`; тесты.

### B10. Нет list/CRUD справочников и id в ответах — High для админки/фильтров
- **Локация:** `CategoryController`, `ColorController`, `SizeController` (только POST); `CategoryCreateResponse`, `ColorCreateResponse`, `SizeCreateResponse` без `id`; публичный каталог требует `categoryId`, создание товара — `categoryId`, `colorId`, `sizeId`.
- **Сценарий:** после создания категории/цвета/размера frontend не может узнать id и не может построить выпадающие списки/фильтры.
- **Исправление:** вернуть id в ответах, добавить GET-списки (и при необходимости CRUD), тесты.
- **Дополнительно:** `SizeController` возвращает 200 вместо 201 — несогласованность.

### B11. Просроченный/невалидный Bearer на публичных URL → 401 — Medium
- **Локация:** `JwtFilter.doFilterInternal` — при наличии заголовка `Bearer` ошибка парсинга сразу вызывает entry point.
- **Сценарий:** frontend отправляет просроченный access на `/api/auth/refresh` или `/api/catalog/products` → 401, хотя endpoint публичный.
- **Исправление (опционально):** не отправлять токен на публичные endpoint'ы (frontend) или игнорировать невалидный токен для permitAll (backend, с осторожностью). Задокументировано в auth guide.

### B12. Корзина не проверяет/не резервирует остаток — Medium
- **Локация:** `CartService.addItem/updateItem`, `Cart.addItem`.
- **Сценарий:** добавление quantity > available проходит; `available=false` позиция остаётся в totals.
- **Почему важно:** UX/ожидания; частично компенсируется флагом `available` и будущим checkout-резервированием.
- **Исправление:** проверять доступность при add/update (или явно документировать как soft-cart), пересчитывать/исключать недоступные из totals по продуктовому решению; тесты.

### B13. Несоответствие `availableQuantity` между ответами — Medium
- **Локация:** `ProductMapper.toProductVariantResponse:84` отдаёт `stockQuantity` (без вычета reserved); `toProductSizeResponse:63-65` — `stock - reserved`; `CartMapper` — `max(0, stock - reserved)`.
- **Сценарий:** в админском списке вариантов остаток 10, а в балансе доступно 8 из-за резерва; разные числа в UI.
- **Исправление:** привести к `available = stock - reserved` (или переименовать поле), тесты.

### B14. `InventoryMapper` путает цвет и товар в движениях — High (часть B2)
- **Локация:** `InventoryMapper.toMovementResponse:45` — `variant.getProductColor().getColor().getName()` в поле `productName`.
- **Исправление:** `variant.getProductColor().getProduct().getName()`.

### B15. Product detail: неопределённый порядок и потенциальный NPE — Medium
- **Локация:** `ProductImageRepository.findAllByProductId` (без ORDER BY), `ProductColorRepository.findAllByProductIdWithColor` (без ORDER BY), `ProductMapper.toProductSizeResponse:64-65` без null-check баланса.
- **Сценарий:** изображения/цвета в произвольном порядке; при нарушении инварианта баланса — 500.
- **Исправление:** явные ORDER BY (как в publish list/cart), null-safe fallback/403?; тесты.

### B16. `ProductMapper` admin/response: порядок изображений и NPE — Medium
- аналогично: `product.getImages()` без сортировки; `getInventoryBalance()` без null-check в `toProductSizeResponse` и `toProductVariantResponse`.

### B17. Delete product: FK-конфликты и «сиротские» файлы — High/Medium
- **Локация:** `ProductService.deleteProductById`; `ProductImageService` не вызывается; JPA cascade удаляет строки, но не файлы; FK из `cart_items`, `inventory_movements`, `inventory_reservations`, `order_items` не имеют cascade.
- **Сценарий:** удаление товара, лежащего в корзине/с историей движений, → `DataIntegrityViolationException` → 500; при успешном удалении файлы остаются на диске.
- **Исправление:** продумать soft-delete/деактивацию вместо физического удаления, либо очистку зависимостей и файлов; 409 при конфликте; тест.

### B18. `totalElements`/count для PROFIT top-products — Medium
- **Локация:** `ProductAnalyticsDao.countTopProducts` не фильтрует `sale_price/cost_price`, а `findTopProductsByProfit` фильтрует.
- **Сценарий:** товары с SALE-движениями без cost_price увеличивают `totalElements`, но не попадают в `content`; неверные totalPages.
- **Исправление:** синхронизировать условия count и select; тест.

### B19. `from/to`/enum/параметры: 400 vs 500 — Medium
- **Локация:** отсутствие handlers для `MethodArgumentTypeMismatchException`, `MissingServletRequestParameterException`, `HttpMessageNotReadable` (последний есть), `BindException`, `HandlerMethodValidationException` и т.п.
- **Сценарий:** `?type=UNKNOWN`, `?from=bad`, `?page=abc` → вероятно 500.
- **Исправление:** расширить `GlobalExceptionHandler`/наследоваться от `ResponseEntityExceptionHandler`; тесты.

### B20. Конфигурация prod и миграции — High (deployment blocker)
- **Локация:** `application.yml` (default profile dev), `application-dev.yml`, `application-prod.yml`, `pom.xml` (Flyway закомментирован), `db/migration` (V1 пустой, V2 только refresh_tokens).
- **Что не так:** prod `ddl-auto: validate` + Flyway enabled, но Flyway dependency отсутствует, миграций для основной схемы нет → приложение не создаст/проверит таблицы; `app.storage.upload-dir` в prod не задан (нужен env); CORS только localhost; multipart limits не заданы.
- **Исправление:** включить Flyway (или отключить и управлять схемой иначе), написать полные миграции всех таблиц, задать prod upload dir/multipart/CORS через env, убрать дефолтный dev-профиль или явно задавать профиль в деплое.
- **Тест:** запуск prod-профиля на чистой БД (Testcontainers) + smoke.

### B21. Тестовая инфраструктура не самодостаточна — Medium
- **Локация:** `MensClothingStoreApplicationTests.contextLoads` (`@SpringBootTest`, dev profile, нужна PostgreSQL и env), CI `.github/workflows/ci.yml` запускает `./mvnw verify` без поднятия PostgreSQL/переменных (проверить секреты CI; локально без БД падает).
- **Что не так:** 130 тестов проходят только при исключении `contextLoads`; нет интеграционных тестов каталога/склада/аналитики/БД-ограничений.
- **Исправление:** Testcontainers PostgreSQL, отдельный test-профиль, профильные тесты; smoke-тесты всех контроллеров.

### B22. Прочее (Medium/Low)
- `ProductCreateRequest` не ограничивает длину `name` в DTO (ошибка из сущности → 400, но лучше `@Size(max=150)`).
- `ColorCreateRequest.hexCode` не валидирует формат `#RRGGBB` и длину; `Color` length 7, ошибка БД → 500.
- `ProductImageCreateRequest`, `MediaAssetResponse`, `ImageUrlsResponse`, `MultiplePrimaryImagesException`, `DuplicateProductImageException` не используются текущими endpoint'ами (мёртвые/задел).
- `ProductColorService.changeDefaultVariant` не доступен через API; `ProductChange.default` нельзя изменить.
- `Cart`/`Orders` image etc: нет endpoint'ов `/api/users/me`, профиля, адресов; `AddressCreateRequest` не соответствует `Address` (нет `title`, нет `region`).
- `DeliveryPoint` — сущность без полей-колонок (`@Column` не указаны, имена по умолчанию), без API.
- `Order.confirm()` ставит статус `PENDING_PAYMENT` (не меняет состояние), `Order.addItem` закомментирован, `OrderItem` конструктор закомментирован — доменная модель заказов не завершена.
- `GlobalExceptionHandler`: `AuthenticationException` и `AuthenticationServiceException` — порядок методов не проблема (Spring выбирает более специфичный handler), но стоит покрыть тестом.
- `ProductService.createProduct`: `productImageService.createImages` вызывается несколько раз; при отсутствии активной транзакции `TransactionSynchronizationManager.registerSynchronization` бросил бы IllegalStateException, но сервис `@Transactional` — ок.
- `ProductImageService.createImages` сохраняет файл до добавления в сущность; при `IllegalStateException` на 11-м изображении rollback удалит сохранённые файлы; проверка общего лимита до записи на диск была бы дешевле.
- `CatalogProductDao`: `ORDER BY created_at DESC` без tie-breaker (пагинация при равных `created_at` может быть нестабильной); `countSql` без join категории корректен, т.к. FK на категорию обязателен.
- `ProductAnalyticsService`: `int offset = page * size` — возможное переполнение int при огромных page/size (size ≤100, page не ограничен сверху); низкий риск.
- `ProductAnalyticsService.getFinancialMetric`: `switch(type)` без null-check; `type` required, Spring не пропустит null, но неверный type → 500.
- `RefreshTokenService.rotate`: при `revokedAt` null и `replacedBy` не null (не должно случаться) — не в grace → revoke family; ок.
- `JwtFilter`: `extractToken` принимает `Bearer ` с пробелами после trim; пустой токен игнорируется; токен с «Bearer» в другом регистре не принимается.
- `ProductVariantService.createVariant`: созданный вариант не проверяет наличие default у цвета? `ProductColor.addVariant` ставит default первому — ок.
- `ProductVariantController`: `productColorId` в GET/PUT — «мёртвый» path-параметр, вводит в заблуждение; нечисловой path → `MethodArgumentTypeMismatchException` → вероятно 500.

## 5. Противоречия между кодом, тестами и ожиданиями

1. **Имена исключений:** `ProductVariantNotFound` (обрабатывается → 404, используется в `CartService` и `ProductVariantService.getVariantById`) и `ProductVariantNotFoundException` (не обрабатывается → 500, используется в `updateVariant` и `ProductColorService`). Легко перепутать; нужно объединить/добавить handler.
2. **Тесты vs рабочее дерево:** `UserServiceTest` проверяет регистрацию с email в пробелах и ожидает нормализацию (это проходит); теста на логин с заглавными буквами нет, поэтому незакоммиченное изменение `login` не ловится тестами. Документация/ожидания «email нормализуется везде» не соответствуют текущему коду логина.
3. **`availableQuantity`:** в `ProductVariantResponse` (админ-варианты) = `stockQuantity`, в `ProductSizeResponse` и `InventoryBalanceResponse` = `stock - reserved`, в `CartMapper` = `max(0, stock - reserved)`. Один термин — разный смысл.
4. **`productName` в движениях:** DTO/поле называется `productName`, но `InventoryMapper` кладёт `colorName`; при этом DAO пытается join'ить несуществующее `product`.
5. **`active` в `ProductUpdateRequest`:** поле обязательное, но сервис его игнорирует; `ProductResponse` при этом возвращает `active`.
6. **`SizeController`:** создание возвращает `200`, остальные create — `201`; ответы create справочников не содержат `id`, хотя без id их нельзя использовать в `POST /api/admin/products` и фильтрах.
7. **`ProductImageCreateRequest`/`MediaAssetResponse`/`ImageUrlsResponse`** выглядят как контракт отдельного медиа-модуля, но endpoint'ов и использования нет; `ImageStorageService.getImageUrls`/`ProductImageService.getImageResponses` не вызываются контроллерами (URL изображений в ответах — сырой ключ).
8. **Flyway:** `application-prod.yml` включает Flyway, но зависимости закомментированы, а миграции неполные; комментарий в V2 говорит «Flyway is not enabled yet».
9. **README/документация:** README отсутствует (`HELP.md` игнорируется git); OpenAPI/springdoc зависимости нет — машинно-читаемого контракта нет, единственный источник — код и эти документы.

## 6. Конфигурация (без раскрытия значений секретов)

- **Профили:** `application.yml` задаёт `spring.profiles.active: dev`; для prod нужно явно переопределить `SPRING_PROFILES_ACTIVE=prod`.
- **dev:** `spring.datasource.url` из `DEV_DB_HOST`, `DEV_DB_PORT`, `DEV_DB_NAME`; `DEV_DB_USERNAME`, `DEV_DB_PASSWORD`; `ddl-auto: update`; `show-sql: true`; `app.storage.upload-dir: ./uploads`; multipart 10MB/100MB.
- **prod:** `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`; `ddl-auto: validate`; `show-sql: false`; `spring.flyway.enabled: true`, `locations: classpath:db/migration` (зависимость отсутствует); `app.storage.upload-dir` не задан (нужен внешний env `APP_STORAGE_UPLOAD_DIR` или добавление в yml); multipart limits не заданы.
- **JWT/refresh:** `JWT_SECRET` (Base64 ≥ 32 байт, без default → startup fail при пустом), `JWT_EXPIRATION` (default `PT15M`), `REFRESH_TOKEN_EXPIRATION` (default `P30D`), `REFRESH_ROTATION_GRACE` (default `PT5S`).
- **CORS:** origins `http://localhost:5173`, `http://localhost:3000`, `http://192.168.0.15:5173`; methods GET/POST/PUT/PATCH/DELETE/OPTIONS; headers `*`; credentials true.
- **Загрузки:** `/uploads/**` раздаётся из абсолютного пути `app.storage.upload-dir`; файлы товаров — в подпапке `products`.
- **Порты/хосты:** server.port не задан (8080 по умолчанию); Dockerfile открывает 8080.
- **Секреты:** `.env` существует локально и не отслеживается git (в `.gitignore`); значения не выводились и не копировались.

## 7. Рекомендации по исправлению (порядок)

1. **P0:** реализовать/довести order+payment (минимум: создание заказа, резервирование, оплата-заглушка/webhook), добавить costPrice в склад, исправить `InventoryMovementSearchDao`/`InventoryMapper`, исправить `ProductMapper` URL и `active`.
2. **P1:** обработчики ошибок (email существует, ProductColorNotFound, ProductVariantNotFound, IllegalState, DataIntegrity, type mismatch/missing param/multipart), единый формат 404/409; id в create-ответах справочников + GET-списки; `availableQuantity` единый смысл; `/api/users/me` и сохранение имени/фамилии; нормализация email в login.
3. **P2:** Flyway-миграции полной схемы, prod config (upload-dir, multipart, CORS, профиль), удаление/soft-delete товаров с файлами, тесты Testcontainers и покрытие каталога/склада/аналитики, OpenAPI (springdoc).
4. **P3:** rate limiting, аудит, refresh в HttpOnly cookie + CSRF, управление пользователями/ролями, поиск/сортировка каталога.

## 8. Проверка

- Команда: `.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"`.
- Результат: `Tests run: 130, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (13 тестовых классов: cart controller/model/service, JwtFilter, PrivilegeEscalation, SecurityAccessRules, GlobalExceptionHandler, JwtService, RefreshTokenGenerator, AuthEndpoint, UserPrincipal, RefreshTokenService, UserService).
- `MensClothingStoreApplicationTests.contextLoads` не запускался: для полного контекста нужны PostgreSQL и env (`DEV_DB_*`, `JWT_SECRET`).
- Интеграционные проверки с реальной БД, загрузка изображений на диск, работа планировщика и SQL-запросы аналитики/каталога не выполнялись — соответствующие места помечены в документах как «по коду»/UNKNOWN.
- Исходный код не изменялся; `git status` до создания docs показывал только незакоммиченный `M src/main/java/com/example/mens_clothing_store/user/service/UserService.java`.
- OpenAPI/Swagger в проекте отсутствует (нет зависимости springdoc); контракт описан в `docs/API_CONTRACT.md` и остальных документах `docs/`.
