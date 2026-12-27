# API Contract — фактический контракт backend

Документ описывает **только реально существующее поведение** кода в текущем рабочем дереве (ветка `feature/cart`, без изменения исходников). Рекомендации и плановые улучшения вынесены в `FRONTEND_INTEGRATION_GUIDE.md` и `BACKEND_READINESS_REPORT.md`.

> **Актуальное примечание (2026-12-27):** документ является историческим снимком
> до реализации checkout/payment/refund и аудиторских исправлений. Сейчас
> дополнительно работают `/api/checkout`, `/api/orders/**`,
> `/api/admin/orders/**`, `/api/admin/analytics/**`, `/api/dev/payments/**`;
> `EmailAlreadyExistsException` → 409, `ProductVariantNotFoundException` →
> 404, `InventoryConflictException`/`DataIntegrityViolationException` → 409,
> ошибки типов/дат query-параметров → 400, конфликты статусов резервов → 409,
> `InventoryMovementSearchDao`/`InventoryMapper` исправлены, `login`
> нормализует email, `PUT /api/admin/products/{id}` обновляет `active`,
> Flyway — `V1`–`V8`. Актуальные контракты см. в
> [API_DOCUMENTATION.md](API_DOCUMENTATION.md), [checkout-payment.md](checkout-payment.md)
> и [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md).

## 1. Общие соглашения

- **Base URL (локально):** `http://localhost:8080` (порт по умолчанию Spring Boot; явно в конфигурации не задан).
- **Формат данных:** JSON (`application/json; charset=UTF-8`), кроме загрузки изображений — `multipart/form-data`.
- **Аутентификация:** `Authorization: Bearer <accessToken>` для защищённых endpoint'ов. Access token — JWT; refresh token передаётся только в JSON body `/api/auth/refresh` и `/api/auth/logout`.
- **Cookie:** backend не выставляет и не читает cookie.
- **Даты/время:** `LocalDate` — `YYYY-MM-DD`; `LocalDateTime` — ISO-8601 без смещения/зоны (`YYYY-MM-DDTHH:mm:ss`), интерпретируется в локальной зоне сервера. `BigDecimal` — JSON number.
- **Идентификаторы:** `Long` (JSON number). Отрицательные/несуществующие id не валидируются отдельно: обычно 404 или пустой результат.
- **Pagination:** часть endpoint'ов использует `Pageable` (query `page`, `size`, `sort`), часть — ручные `page`/`size`.
  - `PagedModel<T>` (админские списки, резервации) сериализуется как:
    ```json
    {
      "content": [],
      "page": { "size": 20, "number": 0, "totalElements": 0, "totalPages": 0 }
    }
    ```
  - Публичный каталог возвращает сырой `Page<CatalogProductResponse>` (не `PagedModel`): содержит `content` и стандартные метаданные Spring Data (`pageable`, `totalElements`, `totalPages`, `size`, `number`, `sort`, `first`, `last`, `numberOfElements`, `empty`). Точный набор полей зависит от сериализации Spring Data/Jackson; фронтенду безопаснее опираться на `content`, `totalElements`, `totalPages`, `number`, `size`.
- **Единый формат ошибок** (`ApiErrorResponse`) для `GlobalExceptionHandler` и security-компонентов (`ApiErrorResponseWriter`):
  ```json
  {
    "timestamp": "2026-01-15T12:34:56.123",
    "status": 400,
    "error": "Bad Request",
    "message": "Validation failed",
    "path": "/api/cart/items",
    "validationErrors": { "quantity": "must be less than or equal to 20" }
  }
  ```
  `validationErrors` равно `null`, кроме ошибок bean validation (`MethodArgumentNotValidException`). Поле `error` — стандартная reason phrase HTTP.
- **Всего endpoint'ов:** 35 HTTP mappings в 12 контроллерах. Endpoint'ы заказов, оплаты, доставки, возвратов, адресов и профиля отсутствуют.

## 2. Аутентификация — `/api/auth`

Все четыре endpoint'а публичные (`permitAll` в `SecurityConfiguration`). Если в запрос к ним (как и к любому другому URL) передан невалидный/просроченный `Authorization: Bearer ...`, `JwtFilter` отклонит запрос с 401 ещё до обработки endpoint'а.

### 2.1 `POST /api/auth/register`

- **Доступ:** публичный.
- **Content-Type:** `application/json`.
- **Request body:** `UserRegistrationRequest`
  ```json
  {
    "email": "user@example.com",
    "password": "password123",
    "firstName": "John",
    "lastName": "Doe",
    "phone": "+79990000000"
  }
  ```
  Валидация: `email` `@NotBlank @Email @Size(max=254)`; `password` `@NotBlank @Size(min=8,max=72)`; `firstName` `@NotBlank @Size(max=100)`; `lastName` `@NotBlank @Size(max=100)`; `phone` `@NotBlank @Pattern(^\+?[0-9]{10,15}$)`.
- **Фактическое поведение:**
  - `email` обрезается и приводится к нижнему регистру; `phone` обрезается; `firstName` и `lastName` **проверяются, но нигде не сохраняются** (профиль не создаётся).
  - Создаётся `Users` с ролью `CUSTOMER`, `enabled=true`, паролем BCrypt(12).
  - Создаётся пустая корзина (`CartService.createForUser`).
  - Выпускаются access JWT и opaque refresh token (новая family).
  - Всё в одной `@Transactional` транзакции.
- **Response 201:** `AuthResponse`
  ```json
  {
    "user": { "id": 1, "email": "user@example.com", "role": "CUSTOMER", "phone": "+79990000000", "createdAt": "2026-01-15T12:00:00" },
    "accessToken": "<jwt>",
    "refreshToken": "<43-char base64url token>"
  }
  ```
- **Ошибки:**
  - `400` `"Validation failed"` + `validationErrors` — ошибки DTO.
  - `409` `"Email already exists"` — дубликат email (включая гонку unique-ограничения); обновлено, см. примечание выше.
  - `500` `"Could not create cart"` — ошибка создания корзины (`CartCreationException`), транзакция регистрации откатывается.

### 2.2 `POST /api/auth/login`

- **Доступ:** публичный.
- **Content-Type:** `application/json`.
- **Request body:** `UserLoginRequest`
  ```json
  { "email": "user@example.com", "password": "password123" }
  ```
  Валидация: `email` `@NotBlank @Email @Size(max=254)`; `password` `@NotBlank @Size(min=8,max=72)`.
- **Фактическое поведение (важно):**
  - В текущем рабочем дереве `UserService.login` передаёт `request.email()` **без trim/lowercase**. `MyUserDetailsService` ищет пользователя точным совпадением `findByEmail`. Зарегистрированные email хранятся в нижнем регистре, поэтому email с заглавными буквами или пробелами не найдёт пользователя (401), хотя пароль может быть верным. Это незакоммиченное изменение в `UserService.java`; его нельзя терять.
  - При успехе создаются новые access JWT и refresh token (новая family). Существующие refresh-сессии не отзываются.
  - Возвращается `UserResponse` (имя/фамилия отсутствуют).
- **Response 200:** `AuthResponse` (как в 2.1).
- **Ошибки:**
  - `400` `"Validation failed"` — ошибки DTO.
  - `401` `"Invalid email or password"` — неверный пароль, неизвестный email, disabled-пользователь (`AuthenticationException`).
  - `500` `"Internal server error"` — сбой инфраструктуры аутентификации (`AuthenticationServiceException`).

### 2.3 `POST /api/auth/refresh`

- **Доступ:** публичный.
- **Content-Type:** `application/json`.
- **Request body:** `RefreshTokenRequest`
  ```json
  { "refreshToken": "<raw refresh token>" }
  ```
  Валидация: `@NotBlank`.
- **Фактическое поведение:**
  - Формат raw token: ровно 43 символа `[A-Za-z0-9_-]`. Хранится только SHA-256 hash.
  - При валидном активном токене: старый токен отзывается, помечается `replacedBy`, создаётся новый токен в той же `familyId` (срок жизни заново `P30D`), возвращается новый access JWT (TTL заново `PT15M`) и новый refresh token.
  - Ротация выполняется под `PESSIMISTIC_WRITE` блокировкой строки токена.
  - Лукап токена и все проверки — в `RefreshTokenService.rotate` (`@Transactional(noRollbackFor = InvalidRefreshTokenException.class)`).
- **Response 200:** `TokenResponse`
  ```json
  { "accessToken": "<jwt>", "refreshToken": "<new opaque token>" }
  ```
- **Ошибки:**
  - `400` `"Validation failed"` — пустой `refreshToken`/нет поля.
  - `401` `"Refresh token is invalid or expired"` — неверный формат, неизвестный, просроченный, уже отозванный токен, disabled-пользователь, а также повторное использование ротированного токена (см. ниже).
- **Особый случай reuse:**
  - Если повторно использовать уже ротированный токен **в пределах grace-периода** (`security.refresh-token.rotation-grace-period`, по умолчанию `PT5S`): возвращается `401`, family **не** отзывается (новый токен остаётся валидным).
  - Если повторно использовать ротированный токен **вне grace-периода** (или отозванный токен без replacement): отзывается вся family, возвращается `401`.
  - Просроченный токен отклоняется без отзыва family.

### 2.4 `POST /api/auth/logout`

- **Доступ:** публичный.
- **Content-Type:** `application/json`.
- **Request body:** `RefreshTokenRequest` `{ "refreshToken": "..." }` (`@NotBlank`).
- **Фактическое поведение:**
  - Если токен имеет корректный формат и найден — отзывается вся его family (`revokedAt` у всех неотозванных токенов family).
  - Неизвестный/некорректный по формату (но непустой) refresh token игнорируется; ответ всё равно `204`.
  - Access token не отзывается и остаётся валидным до истечения `exp`.
  - Другие сессии (другие family, созданные другими login) не затрагиваются.
- **Response 204:** без тела.
- **Ошибки:** `400` `"Validation failed"` — пустой/отсутствующий `refreshToken` или некорректный JSON.

## 3. Публичный каталог — `/api/catalog/products`

### 3.1 `GET /api/catalog/products`

- **Доступ:** публичный (`GET /api/catalog/**` permitAll).
- **Query-параметры:**
  - `categoryId` (Long, optional) — точное совпадение `products.category_id`.
  - `minPrice` (BigDecimal, optional) — вариант должен иметь `price >= minPrice`.
  - `maxPrice` (BigDecimal, optional) — вариант должен иметь `price <= maxPrice`.
  - `page` (int, default `0`), `size` (int, default `20`), `sort` (Spring Data Pageable).
- **Фактическое поведение:**
  - Возвращаются только `product.is_active = true` **и** имеющие хотя бы один активный `ProductVariant`.
  - Фильтр цены — один `EXISTS`-подзапрос по одному активному варианту: при одновременных `minPrice` и `maxPrice` один и тот же вариант должен попасть в диапазон.
  - `minPrice > maxPrice` → `400` `"Minimum price cannot be greater than maximum price"`.
  - `priceFrom` = минимальная цена среди **всех** активных вариантов товара (не только попавших в фильтр).
  - `primaryImage` = `product_images.storage_key` **без префикса `/uploads/`** (например `products/uuid.jpg`), выбранный по порядку: `is_primary DESC`, общие изображения (`product_color_id IS NULL`) раньше цветных, `sort_order ASC`, `id ASC`. Может быть `null`.
  - Сортировка всегда `ORDER BY p.created_at DESC`; query-параметр `sort` **игнорируется**.
  - Поиска по названию, фильтров по цвету/размеру/наличию и отдельных эндпоинтов категорий/цветов/размеров нет.
  - `categoryId` несуществующей категории не даёт ошибку — вернётся пустая страница.
  - Нет явного ограничения максимального `size` (действует стандартный предел Spring Data, обычно 2000; в конфигурации не переопределён — UNKNOWN/не проверялось интеграционно).
- **Response 200:** сырой `Page<CatalogProductResponse>`, элементы:
  ```json
  {
    "id": 1,
    "name": "Classic Shirt",
    "categoryName": "Shirts",
    "priceFrom": 4990.00,
    "primaryImage": "products/abc.jpg"
  }
  ```
- **Ошибки:** `400` — `minPrice > maxPrice`, ошибка парсинга query-параметров (по коду необработанный `MethodArgumentTypeMismatchException` попадёт в общий обработчик → вероятно `500` `"Internal server error"`; интеграционно не проверялось).

### 3.2 `GET /api/catalog/products/{productId}`

- **Доступ:** публичный.
- **Path:** `productId` (Long).
- **Фактическое поведение:**
  - Ищет только активный товар (`findByIdAndActiveTrue`); неактивный или несуществующий → `404` `"Product not found: {productId}"`.
  - Возвращает все `ProductColor` товара (включая цвета без активных вариантов — у них `sizes: []`), только активные варианты, сгруппированные по цвету.
  - `defaultVariantId` / `defaultColorId` / `defaultSizeId`: первый активный вариант с `defaultVariant=true`; если такого нет — первый активный вариант в порядке репозитория (`pc.id`, `pv.size.sortOrder`); если активных вариантов нет — все три `null`.
  - `commonImages` — изображения с `product_color_id IS NULL`; `colors[].images` — изображения соответствующего цвета. Порядок изображений в detail не задан явным `ORDER BY` (репозиторий `findAllByProductId`), на практике зависит от БД.
  - `ProductImageResponse.url` — **сырой `storage_key`** (`products/...`), а не `/uploads/...`.
  - `availableQuantity` = `stockQuantity - reservedQuantity` (может быть отрицательным только при повреждённых данных; без `Math.max`). Если `inventoryBalance == null` — `NullPointerException` → `500` (по схеме баланс создаётся всегда вместе с вариантом).
  - `available` = `variant.isActive() && availableQuantity > 0` (активность уже отфильтрована запросом).
  - Порядок цветов и размеров явно не задан (цвета — как вернула БД; размеры — `pc.id`, `pv.size.sortOrder`).
- **Response 200:** `ProductDetailsResponse`
  ```json
  {
    "id": 1,
    "name": "Classic Shirt",
    "description": "Cotton shirt",
    "categoryName": "Shirts",
    "defaultVariantId": 10,
    "defaultColorId": 2,
    "defaultSizeId": 3,
    "commonImages": [
      { "id": 1, "url": "products/common.jpg", "sortOrder": 0, "primary": true }
    ],
    "colors": [
      {
        "id": 2,
        "name": "Black",
        "hexCode": "#000000",
        "images": [
          { "id": 2, "url": "products/black.jpg", "sortOrder": 0, "primary": true }
        ],
        "sizes": [
          { "variantId": 10, "sizeId": 3, "name": "M", "sortOrder": 2, "price": 4990.00, "availableQuantity": 5, "available": true }
        ]
      }
    ]
  }
  ```
- **Ошибки:** `404` `"Product not found: {id}"`; `500` при NPE/непредвиденной ошибке.

## 4. Корзина — `/api/cart` (только аутентифицированные)

Доступно любой аутентифицированной роли (`CUSTOMER`, `MANAGER`, `ADMIN`). Корзина всегда определяется по `userId` из текущего principal; чужой `itemId` неотличим от несуществующего → `404` `"Cart item not found"`.

### 4.1 `GET /api/cart`

- **Response 200:** `CartResponse`
  ```json
  {
    "id": 10,
    "items": [
      {
        "id": 7,
        "variantId": 100,
        "productName": "Classic Shirt",
        "colorName": "Black",
        "sizeName": "M",
        "imageUrl": "/uploads/products/shirt.jpg",
        "price": 4990.00,
        "quantity": 2,
        "totalPrice": 9980.00,
        "availableQuantity": 10,
        "available": true
      }
    ],
    "totalQuantity": 2,
    "totalPrice": 9980.00
  }
  ```
- **Фактическое поведение:**
  - `totalQuantity` и `totalPrice` считаются по всем позициям, включая недоступные (`available=false`).
  - `price` и `totalPrice` берутся из текущей цены варианта (`variant.price`), а не из снимка на момент добавления.
  - `availableQuantity` = `max(0, stockQuantity - reservedQuantity)`; `available` = `variant.active && product.active && availableQuantity >= item.quantity`.
  - `imageUrl`: сначала лучшее изображение цвета (primary, затем sortOrder, id), иначе лучшее общее изображение, иначе `null`; URL формируется как `/uploads/{storageKey}` (в отличие от каталога).
  - Порядок `items` явно не задан (как вернула БД).
- **Ошибки:** `401` `"Authentication required"` без/с невалидным токеном; `404` `"Cart not found"` если корзины нет.

### 4.2 `POST /api/cart/items`

- **Request body:** `AddCartItemRequest`
  ```json
  { "variantId": 100, "quantity": 2 }
  ```
  Валидация: `variantId @NotNull @Positive`; `quantity @NotNull @Min(1) @Max(20)`.
- **Response 201:** `CartItemResponse` (как элемент `CartResponse.items`).
- **Фактическое поведение:**
  - Ищет корзину пользователя, затем вариант с деталями.
  - `404` `"Variant not found"` — вариант не найден.
  - `400` `"Product is inactive"` — товар неактивен.
  - `400` `"Variant is inactive"` — вариант неактивен.
  - Если такой вариант уже есть в корзине — количество суммируется; итог > 20 → `400` `"Quantity must not exceed 20"`, позиция не меняется.
  - **Проверка наличия на складе отсутствует**: можно добавить позицию при `availableQuantity=0` или количестве больше остатка; в ответе будет `available: false`.
  - Сохраняет корзину (`saveAndFlush`).
- **Ошибки:** `400` (валидация DTO, неактивный товар/вариант, превышение 20); `401`; `404` (Cart not found / Variant not found); `500` при непредвиденных ошибках.

### 4.3 `PATCH /api/cart/items/{itemId}`

- **Path:** `itemId` (Long) — id записи `CartItem` (не `variantId`).
- **Request body:** `UpdateCartItemRequest` `{ "quantity": 3 }`; `@NotNull @Min(1) @Max(20)`.
- **Response 200:** `CartItemResponse`.
- **Фактическое поведение:** меняет количество позиции в корзине текущего пользователя; не проверяет активность товара/варианта и наличие на складе. Чужая/отсутствующая позиция → `404` `"Cart item not found"`.
- **Ошибки:** `400` (валидация/IllegalArgumentException), `401`, `404`.

### 4.4 `DELETE /api/cart/items/{itemId}`

- **Path:** `itemId` (Long).
- **Response 204:** без тела.
- **Фактическое поведение:** удаляет позицию из корзины текущего пользователя; чужая/отсутствующая → `404` `"Cart item not found"`. Удаление последней позиции оставляет пустую корзину (сама корзина не удаляется).
- **Ошибки:** `401`, `404`, `500` при непредвиденных ошибках.

## 5. Администрирование товаров — `/api/admin/products` (MANAGER, ADMIN)

### 5.1 `POST /api/admin/products`

- **Content-Type:** `multipart/form-data`.
- **Parts:**
  - `product` — JSON-часть типа `ProductCreateRequest`:
    ```json
    {
      "name": "Classic Shirt",
      "description": "Cotton shirt",
      "categoryId": 1,
      "basePrice": 4990.00,
      "colors": [
        {
          "colorId": 1,
          "variants": [
            { "sku": "SHIRT-BLK-M", "sizeId": 2, "price": 4990.00 }
          ],
          "imageIndexes": [1]
        }
      ],
      "commonImageIndexes": [0]
    }
    ```
  - `images` — необязательные файлы (несколько частей с именем `images`, `List<MultipartFile>`).
- **Валидация DTO:**
  - `name @NotBlank` (ограничение длины 150 проверяет уже сущность `Product.changeName` → `400` `"Product name is too long"`).
  - `description` без ограничений в DTO (в сущности `TEXT`, trim).
  - `categoryId @NotNull`; `basePrice @NotNull @Positive`; `colors @NotEmpty`; каждый элемент `@Valid`.
  - `ProductColorCreateRequest`: `colorId @NotNull`; `variants @NotEmpty` (элементы `@Valid`); `imageIndexes` optional.
  - `ProductVariantCreateRequest`: `sku @NotBlank @Size(max=50)`; `sizeId @NotNull @Positive`; `price` optional, `@DecimalMin("0.01") @Digits(integer=10, fraction=2)`; если `price == null`, берётся `basePrice` товара.
- **Индексы изображений:** `commonImageIndexes` и `colors[].imageIndexes` — zero-based индексы в общем массиве загруженных файлов `images`. Можно не передавать (тогда без изображений) или передать пустой список. Если индексы есть, а файлов нет → `400` `"Image indexes provided, but no images were uploaded"`. Индекс вне диапазона/`null` → `400` `"Invalid image index: {index}"`.
- **Обработка изображений:**
  - Формат определяется по содержимому через `ImageIO`: только JPEG/JPG и PNG; иначе `400` (`"Only JPEG and PNG images are supported"`, `"Unsupported image format"`, `"Invalid image"`).
  - Пустой файл → `400` `"Image is empty"`; размер > 10 MB → `400` `"Image size must not exceed 10 MB"`; размеры ≤0 или площадь > 40 000 000 пикселей → `400` `"Invalid image dimensions"`.
  - В `dev` servlet multipart limits: 10 MB/файл, 100 MB/запрос. В `prod` они не заданы в `application-prod.yml` (действуют дефолты Spring Boot, обычно 1 MB/файл и 10 MB/запрос; превышение не обработано отдельно → вероятно `500`).
  - Файлы сохраняются в `{app.storage.upload-dir}/products/{uuid}.{jpg|png}`; ключ `products/{uuid}.jpg`.
  - В каждой группе (common или конкретный цвет) первый файл из списка индексов получает `primary=true`, `sortOrder` начинается с 0. Если одна и та же группа содержит более 10 выбранных файлов → `400` `"A product can have at most 10 images"`.
  - Общий лимит сущности `Product` — 10 изображений на товар (common + все цвета). Превышение через несколько групп/цветов выбрасывает `IllegalStateException` → **`500` `"Internal server error"`** (не 400).
  - При откате транзакции сохранённые в этой транзакции файлы удаляются через `TransactionSynchronization.afterCompletion` (best effort).
  - Повторное использование одного индекса в разных группах не запрещено: файл будет сохранён заново под новым ключом.
- **Создание сущностей:**
  - Проверка категории (`404` `"Category not found"`), дубликатов `colorId` в запросе (`400` `"Duplicate color: X"`), цвета (`404` `"Color not found"`), размера (`404` `"Size not found"`), SKU (`409` `"SKU already exists: X"` / `"Duplicate SKU in request: X"`), дубликата размера в одном цвете (`409` `"Duplicate size in product color"`).
  - Товар создаётся активным (`active=true`). Цвета, варианты, изображения и `InventoryBalance` (stock=0, reserved=0, lowStockThreshold=3, costPrice=null) создаются каскадно; ответ после `saveAndFlush`.
- **Response 201:** `ProductResponse`. Особенности: `colors[].sizes` — `ProductSizeResponse` (не `ProductVariantResponse`), `availableQuantity = stock - reserved`, `available = active && availableQuantity > 0`; URL изображений — сырой `storage_key`; порядок изображений/цветов явно не задан.
- **Ошибки:** `400` (валидация, IllegalArgumentException, InvalidImage, MultiplePrimaryImages, ProductImageLimitExceeded), `401`, `403`, `404`, `409`, `500` (в т.ч. превышение общего лимита 10 изображений, ошибки хранилища `"An error occurred while processing the image"`, ошибки multipart).

### 5.2 `GET /api/admin/products`

- **Query:** `page` (default 0), `size` (default 20), `sort` (`Pageable`).
- **Response 200:** `PagedModel<ProductResponse>`; возвращаются все товары, включая неактивные. Фильтров нет. `sort` применяется к `productRepository.findAll(pageable)` (свойства `Product`: `id`, `name`, `basePrice`, `active`, `createdAt`, `updatedAt` и т.п.).
- **Ошибки:** `401`, `403`, `500` при ошибках сортировки/сериализации.

### 5.3 `GET /api/admin/products/{productId}`

- **Response 200:** `ProductResponse` (включая неактивные).
- **Ошибки:** `401`, `403`, `404` `"Product not found"`.

### 5.4 `PUT /api/admin/products/{productId}`

- **Request body:** `ProductUpdateRequest`
  ```json
  {
    "name": "Classic Shirt",
    "description": "Updated",
    "categoryId": 1,
    "basePrice": 5290.00,
    "active": false
  }
  ```
  Валидация: `name @NotBlank @Size(max=150)`; `description @Size(max=5000)`; `categoryId @NotNull @Positive`; `basePrice @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2)`; `active @NotNull`.
- **Фактическое поведение:** меняет только `name`, `description`, `categoryId`, `basePrice`. **Поле `active` обязательно, но полностью игнорируется** — активировать/деактивировать товар через API нельзя. Цвета, варианты и изображения не меняются.
- **Response 200:** `ProductResponse`.
- **Ошибки:** `400` валидация/IllegalArgumentException, `401`, `403`, `404` `"Product not found"` / `"Category not found"`.

### 5.5 `DELETE /api/admin/products/{productId}`

- **Response 204:** без тела.
- **Фактическое поведение:** `productRepository.delete(product)`; каскадно удаляются цвета, варианты, изображения, остатки (JPA cascade), **но физические файлы изображений не удаляются**. Если на вариант ссылаются `cart_items`, `inventory_movements`, `inventory_reservations`, `order_items` (FK без cascade), удаление, вероятно, упадёт с `DataIntegrityViolationException` → `500`.
- **Ошибки:** `401`, `403`, `404` `"Product not found"`, `500` при FK/других ошибках.

## 6. Варианты товара — `/api/admin/product-colors/{productColorId}/variants` (MANAGER, ADMIN)

Во всех методах путь требует синтаксически `Long productColorId`. **Фактически `productColorId` используется только в `POST`;** `GET` списка, `GET /{variantId}` и `PUT /{variantId}` игнорируют его. Поэтому `GET` списка возвращает варианты **всех** товаров/цветов, а `GET/PUT` работают с любым `variantId` независимо от указанного цвета.

### 6.1 `POST /api/admin/product-colors/{productColorId}/variants`

- **Path:** `productColorId` — id `ProductColor`.
- **Request body:** `ProductVariantCreateRequest`
  ```json
  { "sku": "SHIRT-BLK-L", "sizeId": 3, "price": 4990.00 }
  ```
  Валидация: `sku @NotBlank @Size(max=50)`; `sizeId @NotNull @Positive`; `price` optional `@DecimalMin("0.01") @Digits(integer=10, fraction=2)`.
- **Фактическое поведение:**
  - Если `productColorId` не найден — `ProductColorNotFoundException` **не обработан** → `500` `"Internal server error"` (не 404).
  - `404` `"Size not found"` — размер не найден.
  - `409` `"SKU already exists: X"` — SKU уже занят.
  - `409` `"This size already exists for this color"` — размер уже есть у этого цвета.
  - `price == null` → берётся `basePrice` товара.
  - Создаётся активный вариант, `InventoryBalance` с нулевыми остатками; если у цвета ещё не было default-варианта, новый становится default.
- **Response 201:** `ProductVariantResponse` `{id, sku, sizeName, price, availableQuantity, active}`. Здесь `availableQuantity = stockQuantity` (не stock-reserved!).
- **Ошибки:** `400`, `401`, `403`, `404` (Size), `409`, `500` (неизвестный цвет, прочие).

### 6.2 `GET /api/admin/product-colors/{productColorId}/variants`

- **Query:** `page` (default 0), `size` (default 20), `sort` (`Pageable`).
- **Response 200:** `PagedModel<ProductVariantResponse>` — все варианты в БД (без фильтра по `productColorId`/товару). `availableQuantity = stockQuantity`; `sizeName` — имя размера.
- **Ошибки:** `401`, `403`; несуществующий `productColorId` не проверяется.

### 6.3 `GET /api/admin/product-colors/{productColorId}/variants/{variantId}`

- **Response 200:** `ProductVariantResponse`; `productColorId` игнорируется.
- **Ошибки:** `401`, `403`, `404` `"Variant not found"` (используется обработанный `ProductVariantNotFound`).

### 6.4 `PUT /api/admin/product-colors/{productColorId}/variants/{variantId}`

- **Request body:** `ProductVariantUpdateRequest`
  ```json
  { "sku": "SHIRT-BLK-L", "price": 5190.00 }
  ```
  Валидация: `sku @NotBlank` (без `@Size` в DTO; сущность ограничивает 50 → `400` `"SKU cannot exceed 50 characters"`), `price @NotNull @Positive`.
- **Фактическое поведение:** меняет только `sku` (trim) и `price`. `productColorId` игнорируется; размер/активность/default не меняются. Если `variantId` не найден — `ProductVariantNotFoundException` **не обработан** → `500` `"Internal server error"` (не 404). Дубликат SKU → `409` `"SKU already exists: X"`.
- **Response 200:** `ProductVariantResponse`.
- **Ошибки:** `400`, `401`, `403`, `409`, `500` при отсутствии варианта.

## 7. Справочники — `/api/admin/categories`, `/api/admin/colors`, `/api/admin/sizes` (MANAGER, ADMIN)

В API есть **только создание**; списков, обновления, удаления и получения по id нет. Ответы не содержат `id`, поэтому после создания id можно узнать только из БД (или из ответов других endpoint'ов, где сущность появилась).

### 7.1 `POST /api/admin/categories`

- **Request body:** `CategoryCreateRequest` `{ "name": "Shirts", "slug": "shirts", "parentId": null }`.
  Валидация: `name @NotEmpty`, `slug @NotEmpty`, `parentId` optional.
- **Фактическое поведение:** создаёт активную категорию; если `parentId` указан и не найден → `404` `"Category not found"`. Дубликат `name`/`slug` не проверяется приложением → ошибка БД → `500`.
- **Response 201:** `CategoryCreateResponse` `{ "name": "Shirts", "slug": "shirts", "parentId": null }` (без `id`).
- **Ошибки:** `400` валидация, `401`, `403`, `404` родитель, `500` дубликаты/БД.

### 7.2 `POST /api/admin/colors`

- **Request body:** `ColorCreateRequest` `{ "name": "Black", "code": "BLACK", "hexCode": "#000000" }`.
  Валидация: все три поля `@NotEmpty`. `hexCode` не проверяется на формат; в БД длина 7.
- **Response 201:** `ColorCreateResponse` `{ "name": "Black", "code": "BLACK", "hexCode": "#000000" }` (без `id`).
- **Ошибки:** `400`, `401`, `403`, `500` (дубликаты/БД).

### 7.3 `POST /api/admin/sizes`

- **Request body:** `SizeCreateRequest` `{ "name": "M", "sortOrder": 2 }`.
  Валидация: `name @NotEmpty`; `sortOrder` optional `@Positive`.
- **Response 200** (не 201): `SizeCreateResponse` `{ "name": "M", "sortOrder": 2 }` (без `id`).
- **Ошибки:** `400`, `401`, `403`, `500` (дубликат имени/БД).

## 8. Склад — `/api/admin/inventory` (MANAGER, ADMIN)

### 8.1 `GET /api/admin/inventory/balances`

- **Query:** `categoryId` (optional), `sizeId` (optional), `sku` (optional, substring без учёта регистра), `page` (default 0), `size` (default 20), `sort` (Pageable).
- **Фактическое поведение:** фильтры по категории/размеру точные, по SKU — `LIKE %sku%` lower-case. Сортировка жёстко `product.name ASC, variant.sku ASC`; `sort` игнорируется.
- **Response 200:** `PagedModel<InventoryBalanceResponse>`:
  ```json
  {
    "id": 1, "variantId": 10, "productName": "Classic Shirt", "categoryName": "Shirts",
    "sku": "SHIRT-BLK-M", "colorName": "Black", "sizeName": "M",
    "stockQuantity": 10, "reservedQuantity": 2, "availableQuantity": 8,
    "lowStockThreshold": 3, "costPrice": null, "lowStock": false
  }
  ```
  `availableQuantity = stock - reserved`; `lowStock = availableQuantity <= lowStockThreshold` (порог по умолчанию 3).
- **Ошибки:** `401`, `403`, `500`.

### 8.2 `GET /api/admin/inventory/balances/{variantId}`

- **Response 200:** `InventoryBalanceResponse`.
- **Ошибки:** `401`, `403`, `404` `"Inventory balance not found"`.

### 8.3 `POST /api/admin/inventory/balances/{variantId}/receipt`

- **Request body:** `InventoryOperationRequest` `{ "quantity": 5, "reason": "Delivery" }`.
  Валидация: `quantity @NotNull @Positive`; `reason @NotBlank @Size(max=255)`.
- **Фактическое поведение:** блокирует баланс (`PESSIMISTIC_WRITE`), увеличивает `stockQuantity`, создаёт `InventoryMovement` типа `RECEIPT` (`salePrice` = текущая цена варианта, `costPrice` = `balance.costPrice`, `orderId=null`, `reason` trim). `@Version` на балансе.
- **Response 200:** `InventoryBalanceResponse`.
- **Ошибки:** `400` валидация, `401`, `403`, `404` `"Inventory balance not found"`, `500`.

### 8.4 `POST /api/admin/inventory/balances/{variantId}/write-off`

- **Request body:** `InventoryOperationRequest` (как выше).
- **Фактическое поведение:** списывает `quantity` из доступного остатка (`available = stock - reserved`); если недостаточно → `409` `"Not enough available stock"`. Создаёт движение `WRITE_OFF` (`orderId=null`).
- **Response 200:** `InventoryBalanceResponse`.
- **Ошибки:** `400`, `401`, `403`, `404`, `409`, `500`.

### 8.5 `POST /api/admin/inventory/balances/{variantId}/adjustment`

- **Request body:** `InventoryAdjustmentRequest`
  ```json
  { "quantity": 1, "direction": "INCREASE", "reason": "Inventory count" }
  ```
  Валидация: `quantity @NotNull @Positive`; `direction @NotNull` (`INCREASE`/`DECREASE`); `reason @NotBlank @Size(max=255)`.
- **Фактическое поведение:** `INCREASE` → `stock += quantity`, движение `ADJUSTMENT_IN`; `DECREASE` → проверка доступного остатка (иначе `409` `"Not enough available stock"`), `stock -= quantity`, движение `ADJUSTMENT_OUT`. `orderId=null`.
- **Response 200:** `InventoryBalanceResponse`.
- **Ошибки:** `400`, `401`, `403`, `404`, `409`, `500`.

### 8.6 `PATCH /api/admin/inventory/balances/{variantId}/threshold`

- **Request body:** `UpdateLowStockThresholdRequest` `{ "threshold": 5 }`; `@NotNull @PositiveOrZero`.
- **Фактическое поведение:** меняет только `lowStockThreshold`; движение не создаётся.
- **Response 200:** `InventoryBalanceResponse`.
- **Ошибки:** `400`, `401`, `403`, `404`, `500`.

### 8.7 `GET /api/admin/inventory/movements`

- **Query:** `variantId` (Long, optional), `type` (`InventoryMovementType`: `RECEIPT|SALE|RETURN|WRITE_OFF|ADJUSTMENT_IN|ADJUSTMENT_OUT`, optional), `from` (LocalDateTime ISO, optional), `to` (LocalDateTime ISO, optional), `sku` (optional, substring без регистра).
- **Заявленное поведение:** `from > to` → `400` `"Start date must be before end date"`; возвращает **все** подходящие движения без пагинации, `ORDER BY createdAt DESC`.
- **КРИТИЧЕСКИЙ ДЕФЕКТ (по коду):** `InventoryMovementSearchDao` строит Criteria-запрос с `variant.join("product")` и `variantFetch.fetch("product")` (строки 45, 50), но у сущности `ProductVariant` **нет поля `product`** (есть только `productColor`). Построение запроса выбросит исключение → с большой вероятностью endpoint **всегда возвращает `500` `"Internal server error"`**. Интеграционно не проверялось (нет теста/БД), но это следует из маппинга сущности. Дополнительно `InventoryMapper.toMovementResponse` кладёт в `productName` **название цвета** (`variant.getProductColor().getColor().getName()`), а не название товара.
- **Response 200 (если дефект будет исправлен):** массив `InventoryMovementResponse`:
  `{ id, variantId, productName, sku, movementType, quantity, reason, orderId, createdAt }`.
- **Ошибки:** `400` (from > to, неверный enum/дата), `401`, `403`, `500` (основной ожидаемый исход сейчас).

### 8.8 `POST /api/admin/inventory/reservations`

- **Request body:** `CreateReservationRequest`
  ```json
  { "variantId": 10, "orderId": 123, "quantity": 2, "expiresAt": "2026-01-16T12:00:00" }
  ```
  Валидация: `variantId @NotNull`; `orderId @NotNull`; `quantity @NotNull @Positive`; `expiresAt @NotNull @Future`.
- **Фактическое поведение:**
  - Проверяет только наличие `InventoryBalance` по `variantId` (`404` `"Inventory balance not found"`), наличие `orderId` в таблице заказов **не проверяется** (связи FK нет).
  - Резервирует `quantity` из доступного остатка (`stock - reserved`); иначе `409` `"Not enough available stock"`.
  - Создаёт `InventoryReservation` со статусом `ACTIVE`. Движение склада не создаётся.
- **Response 201:** `InventoryReservationResponse`
  `{ id, variantId, productName, sku, orderId, quantity, status: "ACTIVE", expiresAt, createdAt }`.
- **Ошибки:** `400` (валидация, expiresAt не в будущем, нет balance? нет — balance 404), `401`, `403`, `404`, `409`, `500`.

### 8.9 `GET /api/admin/inventory/reservations`

- **Query:** `status` (`ACTIVE|CONSUMED|RELEASED|EXPIRED`, default `ACTIVE`), `page` (default 0), `size` (default 20), `sort` (Pageable).
- **Фактическое поведение:** фильтр по одному статусу; «все статусы» одним запросом получить нельзя (нужно 4 запроса). Базовый порядок — `createdAt DESC` (метод репозитория `findAllByStatusOrderByCreatedAtDesc`); влияние `sort` не проверено/не документировано.
- **Response 200:** `PagedModel<InventoryReservationResponse>`.
- **Ошибки:** `400` неверный статус (вероятно 500 из-за общего обработчика), `401`, `403`.

### 8.10 `PATCH /api/admin/inventory/reservations/{reservationId}/release`

- **Response 204:** без тела.
- **Фактическое поведение:** под блокировками резервации и баланса переводит `ACTIVE → RELEASED` и возвращает `quantity` в доступный остаток (`reservedQuantity -= quantity`).
- **Ошибки:** `401`, `403`, `404` `"Reservation not found"`, `500` при статусе не `ACTIVE` (`IllegalStateException("Reservation is not active")` не обработан).

### 8.11 `PUT /api/admin/inventory/reservations/{reservationId}/consumed`

- **Request body:** `ConsumeReservationRequest` `{ "salePrice": 4990.00 }` (поле optional; `@Valid` не стоит; можно `{}` или `{"salePrice": null}`).
- **Фактическое поведение:**
  - Под блокировками: проверяет, что резервация `ACTIVE` и `expiresAt > now`, иначе `IllegalStateException` → `500` (`"Reservation is not active"` / `"Reservation has expired"`).
  - Уменьшает `reservedQuantity` и `stockQuantity` на `quantity` (проверяет `stock >= quantity` и `reserved >= quantity`, иначе `409`).
  - Создаёт `InventoryMovement` типа `SALE` с `orderId = reservation.orderId`, `reason = "Sale from reservation"`, `salePrice = request.salePrice != null ? request.salePrice : variant.price`, `costPrice = balance.costPrice`.
  - **КРИТИЧЕСКОЕ ОГРАНИЧЕНИЕ:** `InventoryMovement` для `SALE` требует `salePrice > 0` и `costPrice != null && costPrice >= 0`. `InventoryBalance.costPrice` по умолчанию `null`, и **ни один endpoint не позволяет задать costPrice**. Следовательно, на свежем балансе consume упадёт с `IllegalArgumentException` → `400` `"Cost price must be non-negative"` (либо `"Sale price must be positive"` при `salePrice <= 0`). Успешный consume возможен только если `cost_price` был заполнен напрямую в БД.
- **Response 204:** без тела.
- **Ошибки:** `400` (salePrice ≤ 0, costPrice null/отрицательный), `401`, `403`, `404` `"Reservation not found"`, `409` (`"Not enough physical stock"` / `"Not enough reserved stock"`), `500` (не активна/истекла).

## 9. Аналитика — `/api/admin/analytics`

### 9.1 `GET /api/admin/analytics/top-products`

- **Доступ:** URL-правило `MANAGER` или `ADMIN`; дополнительно `@PreAuthorize("hasRole('ADMIN') or #type.name() == 'SALES'")`.
  - `ADMIN`: `type=SALES` и `type=PROFIT`.
  - `MANAGER`: только `type=SALES`; `PROFIT` → `403` `"Access denied"`.
- **Query:**
  - `type` (required): `SALES` или `PROFIT`.
  - `page` (int, default 0; `page < 0` → `400` `"Page must be greater than or equal to 0"`).
  - `size` (int, default 3; вне 1..100 → `400` `"Size must be between 1 and 100"`).
  - `from`, `to` (LocalDate, optional, `YYYY-MM-DD`; включительно: `from` с 00:00, `to` — `to.plusDays(1)` exclusive).
  - `from > to` → `400` `"Start date must not be after end date"`.
- **Фактическое поведение:**
  - Учитываются только движения `inventory_movements` с `movement_type='SALE'` и `order_id IS NOT NULL`.
  - Для `PROFIT` дополнительно `sale_price IS NOT NULL AND cost_price IS NOT NULL`; для `SALES` — без этого условия.
  - Группировка по товару (`product_id`, `name`) через `variant → product_color → product`.
  - Сортировка: `SALES` — `SUM(quantity) DESC, p.id`; `PROFIT` — `SUM(quantity * (sale_price - cost_price)) DESC, p.id`.
  - `top-products` для `SALES`: в элементах `revenue` и `profit` = `null`; `soldQuantity` заполнен; `percentage` = `soldQuantity / totalSoldQuantity * 100` (2 знака, `HALF_UP`; `0` если `totalValue <= 0`); `totalValue` = общее проданное количество.
  - `PROFIT`: `soldQuantity`, `revenue`, `profit` заполнены; `percentage` = `profit / totalGrossProfit * 100`; `totalValue` = общий gross profit.
  - `imageUrl` **всегда `null`**.
  - `totalElements` — количество товаров с SALE-движениями с `order_id` в диапазоне (для `PROFIT` count не проверяет `sale_price/cost_price`, возможное расхождение с выборкой); `totalPages = 0` при `totalElements=0`, иначе `ceil(total/size)`.
  - `unit`/валюта/формат округления денег не заданы; значения `BigDecimal` приходят числами.
- **Response 200:** `TopProductsPageResponse`
  ```json
  {
    "content": [
      { "productId": 1, "productName": "Classic Shirt", "imageUrl": null, "soldQuantity": 5, "revenue": null, "profit": null, "percentage": 100.00 }
    ],
    "page": 0, "size": 3, "totalElements": 1, "totalPages": 1, "totalValue": 5
  }
  ```
- **Ошибки:** `400` (валидация page/size/from/to), `401`, `403` (роль/тип), `500` при неверных query-параметрах (Missing/TypeMismatch не обработаны отдельно) или БД-ошибках.

### 9.2 `GET /api/admin/analytics/financial`

- **Доступ:** только `ADMIN` (URL-правило `/api/admin/analytics/financial` → `hasRole('ADMIN')`).
- **Query:** `type` (required: `REVENUE` или `GROSS_PROFIT`), `from`, `to` (LocalDate, optional, включительно; `from > to` → `400` `"Start date must not be after end date"`).
- **Фактическое поведение:**
  - `REVENUE` = `COALESCE(SUM(quantity * sale_price), 0)` по `SALE`-движениям с `order_id IS NOT NULL` и `sale_price IS NOT NULL`.
  - `GROSS_PROFIT` = `COALESCE(SUM(quantity * (sale_price - cost_price)), 0)` по `SALE`-движениям с `order_id IS NOT NULL`, `sale_price IS NOT NULL`, `cost_price IS NOT NULL`.
  - Возвращается **голое JSON-число** (`BigDecimal`), без обёртки.
- **Response 200:** например `0` или `125000.50` (`application/json`).
- **Ошибки:** `400` (from > to), `401`, `403`, `500` (неверный `type`/даты, БД).

## 10. DTO каталог (включая DTO без endpoint'ов)

### 10.1 Auth / User
- **`UserRegistrationRequest`**: `email` (String, @NotBlank @Email @Size≤254), `password` (String, @NotBlank @Size 8..72), `firstName` (String, @NotBlank @Size≤100, не сохраняется), `lastName` (String, @NotBlank @Size≤100, не сохраняется), `phone` (String, @NotBlank @Pattern `^\+?[0-9]{10,15}$`, trim).
- **`UserLoginRequest`**: `email` (String, @NotBlank @Email @Size≤254), `password` (String, @NotBlank @Size 8..72).
- **`RefreshTokenRequest`**: `refreshToken` (String, @NotBlank).
- **`AuthResponse`**: `user` (`UserResponse`), `accessToken` (String), `refreshToken` (String).
- **`TokenResponse`**: `accessToken` (String), `refreshToken` (String).
- **`UserResponse`**: `id` (Long), `email` (String), `role` (`CUSTOMER|MANAGER|ADMIN`), `phone` (String), `createdAt` (LocalDateTime).
- **`AddressCreateRequest`** (не подключён ни к одному endpoint): `country` @NotBlank @Size≤100, `city` @NotBlank @Size≤100, `street` @NotBlank @Size≤150, `houseNumber` @NotBlank @Size≤30, `apartment` @Size≤30, `postalCode` @Size≤20, `defaultAddress` boolean. В модели `Address` поле `title` обязательное, а `AddressCreateRequest.title` отсутствует.

### 10.2 Публичный каталог
- **`CatalogProductFilter`** (внутренний объект сервиса, не JSON): `categoryId` (Long), `minPrice`, `maxPrice` (BigDecimal).
- **`CatalogProductResponse`**: `id`, `name`, `categoryName`, `priceFrom` (BigDecimal), `primaryImage` (String, сырой storage key).
- **`ProductDetailsResponse`**: `id`, `name`, `description`, `categoryName`, `defaultVariantId`, `defaultColorId`, `defaultSizeId`, `commonImages` (`List<ProductImageResponse>`), `colors` (`List<ProductColorResponse>`).
- **`ProductColorResponse`**: `id`, `name` (название цвета), `hexCode` (String, nullable), `images` (`List<ProductImageResponse>`), `sizes` (`List<ProductSizeResponse>`).
- **`ProductSizeResponse`**: `variantId`, `sizeId`, `name` (название размера), `sortOrder` (Integer, nullable), `price` (BigDecimal), `availableQuantity` (Integer), `available` (boolean).
- **`ProductImageResponse`**: `id` (Long), `url` (String, сырой storage key), `sortOrder` (Integer), `primary` (boolean).

### 10.3 Админский каталог
- **`ProductCreateRequest`**: `name` @NotBlank (≤150 в сущности), `description` (String), `categoryId` @NotNull, `basePrice` @NotNull @Positive, `colors` @NotEmpty `List<@Valid ProductColorCreateRequest>`, `commonImageIndexes` `List<Integer>`.
- **`ProductColorCreateRequest`**: `colorId` @NotNull, `variants` @NotEmpty `List<@Valid ProductVariantCreateRequest>`, `imageIndexes` `List<Integer>`.
- **`ProductVariantCreateRequest`**: `sku` @NotBlank @Size≤50, `sizeId` @NotNull @Positive, `price` (BigDecimal, optional, @DecimalMin 0.01, @Digits 10,2).
- **`ProductUpdateRequest`**: `name` @NotBlank @Size≤150, `description` @Size≤5000, `categoryId` @NotNull @Positive, `basePrice` @NotNull @DecimalMin 0.01 @Digits 10,2, `active` @NotNull (игнорируется сервисом).
- **`ProductVariantUpdateRequest`**: `sku` @NotBlank, `price` @NotNull @Positive.
- **`ProductResponse`**: `id`, `name`, `description`, `categoryName`, `basePrice`, `active` (boolean), `colors` (`List<ProductColorResponse>`), `commonImages` (`List<ProductImageResponse>`).
- **`ProductVariantResponse`**: `id`, `sku`, `sizeName`, `price`, `availableQuantity` (Integer; равен `stockQuantity`, не `available`), `active` (boolean).
- **`CategoryCreateRequest`**: `name` @NotEmpty, `slug` @NotEmpty, `parentId` (Long). **`CategoryCreateResponse`**: `name`, `slug`, `parentId`.
- **`ColorCreateRequest`**: `name` @NotEmpty, `code` @NotEmpty, `hexCode` @NotEmpty. **`ColorCreateResponse`**: `name`, `code`, `hexCode`.
- **`SizeCreateRequest`**: `name` @NotEmpty, `sortOrder` (Integer, @Positive). **`SizeCreateResponse`**: `name`, `sortOrder`.
- **`ProductImageCreateRequest`** (не используется): `mediaAssetId` @NotNull, `sortOrder` @NotNull @PositiveOrZero, `primary` boolean.
- **`MediaAssetResponse`** (не используется): `id` (Long), `status` (String), `images` (`ImageUrlsResponse`).
- **`ImageUrlsResponse`** (не используется): `thumbnail`, `card`, `detail` (String).

### 10.4 Склад
- **`InventoryOperationRequest`**: `quantity` @NotNull @Positive, `reason` @NotBlank @Size≤255.
- **`InventoryAdjustmentRequest`**: `quantity` @NotNull @Positive, `direction` @NotNull `INCREASE|DECREASE`, `reason` @NotBlank @Size≤255.
- **`UpdateLowStockThresholdRequest`**: `threshold` @NotNull @PositiveOrZero.
- **`CreateReservationRequest`**: `variantId` @NotNull, `orderId` @NotNull, `quantity` @NotNull @Positive, `expiresAt` @NotNull @Future (LocalDateTime).
- **`ConsumeReservationRequest`**: `salePrice` (BigDecimal, optional, без валидации).
- **`InventoryBalanceResponse`**: `id`, `variantId`, `productName`, `categoryName`, `sku`, `colorName`, `sizeName`, `stockQuantity`, `reservedQuantity`, `availableQuantity`, `lowStockThreshold`, `costPrice` (BigDecimal, nullable), `lowStock` (boolean: `availableQuantity <= lowStockThreshold`).
- **`InventoryMovementResponse`**: `id`, `variantId`, `productName` (дефект: сейчас подставляется имя цвета), `sku`, `movementType` (`RECEIPT|SALE|RETURN|WRITE_OFF|ADJUSTMENT_IN|ADJUSTMENT_OUT`), `quantity`, `reason`, `orderId` (Long, nullable), `createdAt`.
- **`InventoryReservationResponse`**: `id`, `variantId`, `productName`, `sku`, `orderId`, `quantity`, `status` (`ACTIVE|CONSUMED|RELEASED|EXPIRED`), `expiresAt`, `createdAt`.

### 10.5 Аналитика
- **`TopProductsPageResponse`**: `content` (`List<TopProductResponse>`), `page` (int), `size` (int), `totalElements` (long), `totalPages` (int), `totalValue` (BigDecimal).
- **`TopProductResponse`**: `productId`, `productName`, `imageUrl` (всегда null), `soldQuantity`, `revenue` (nullable), `profit` (nullable), `percentage` (BigDecimal, 2 знака).

### 10.6 DTO заказов (НЕ подключены к контроллерам/сервисам)
- **`CreateOrderRequest`**: `addressId` @NotNull @Positive, `phone` @NotBlank @Pattern `^\+?[0-9]{10,15}$`.
- **`UpdateOrderStatusRequest`**: `status` @NotNull `OrderStatus`.
- **`OrderResponse`**: `id`, `status` (`OrderStatus`), `items` (`List<OrderItemResponse>`), `totalAmount`, `deliveryCost`, `customerName`, `customerPhone`, `deliveryAddress`, `createdAt`.
- **`OrderItemResponse`**: `id`, `productName`, `sku`, `unitPrice`, `quantity`, `subtotal`.

### 10.7 Enum'ы (фактические значения в коде)
- `UserRole`: `CUSTOMER`, `MANAGER`, `ADMIN`.
- `InventoryMovementType`: `RECEIPT`, `SALE`, `RETURN`, `WRITE_OFF`, `ADJUSTMENT_IN`, `ADJUSTMENT_OUT`.
- `InventoryAdjustmentDirection`: `INCREASE`, `DECREASE`.
- `ReservationStatus`: `ACTIVE`, `CONSUMED`, `RELEASED`, `EXPIRED`.
- `ProductAnalyticsType`: `SALES`, `PROFIT`.
- `FinancialAnalyticsType`: `REVENUE`, `GROSS_PROFIT`.
- `OrderStatus`: `PENDING_PAYMENT`, `PAID`, `PROCESSING`, `SHIPPED`, `DELIVERED`, `CANCELLED`, `REFUNDED`.
- `PaymentProvider`: `TBANK`, `YOOMONEY`; `PaymentStatus`: `PENDING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `REFUNDED`.
- `DeliveryProvider`: `CDEK`, `RUSSIAN_POST`; `DeliveryMethod`: `PICKUP_POINT`, `COURIER`; `DeliveryStatus`: `CREATED`, `WAITING_FOR_HANDOVER`, `IN_TRANSIT`, `READY_FOR_PICKUP`, `DELIVERED`, `RETURNED`, `CANCELLED`.
- `ReturnStatus`: `REQUESTED`, `UNDER_REVIEW`, `REJECTED`, `APPROVED`, `RECEIVED`, `REFUNDED`.

## 11. Что отсутствует в API (не вызывать)

- Нет `/api/users/me`, профиля, адресов, смены пароля, удаления аккаунта, управления пользователями.
- Нет списков/обновления/удаления категорий, цветов, размеров, цветов товара, изображений, вариантов (удаления/деактивации/default).
- Нет поиска по каталогу, фильтров по цвету/размеру, получения дерева категорий.
- Нет checkout/создания заказа, истории заказов, отмены, оплаты, вебхуков оплаты, доставки, трекинга, возвратов.
- Нет отдельной загрузки изображений/медиа, переупорядочивания/удаления/смены главного изображения.
- Нет OpenAPI/Swagger и health endpoint.
