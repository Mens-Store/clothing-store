# User Flows — 15 пользовательских сценариев

Каждый сценарий описан по фактическому коду. Пометки: **[РАБОТАЕТ]** — подтверждено реализацией и/или тестами; **[ЧАСТИЧНО]** — часть шагов отсутствует/ограничена; **[НЕ РЕАЛИЗОВАНО]** — endpoint'ов/сервисов нет; **[ДЕФЕКТ]** — задокументированный баг/риск.

## Flow 1. Первый заход в каталог (список товаров) — [РАБОТАЕТ]

1. Frontend открывает страницу каталога.
2. `GET /api/catalog/products?page=0&size=20` (без авторизации).
3. Backend возвращает сырой `Page<CatalogProductResponse>`: только активные товары с ≥1 активным вариантом, `priceFrom`, `primaryImage` (сырой `storage_key`), `categoryName`. Сортировка всегда по `created_at DESC`.
4. Frontend нормализует `primaryImage` → `/uploads/{storageKey}` (или placeholder), отображает карточки и пагинацию по `totalElements/totalPages`.
5. Ограничения: поиска нет; сортировку через `sort` менять нельзя; если `primaryImage=null` — placeholder.

## Flow 2. Фильтрация каталога и открытие карточки товара — [ЧАСТИЧНО]

1. Пользователь выбирает категорию/диапазон цен:
   `GET /api/catalog/products?categoryId=1&minPrice=1000&maxPrice=10000&page=0&size=20`.
2. Backend проверяет `minPrice <= maxPrice` (иначе `400 "Minimum price cannot be greater than maximum price"`), ищет активный вариант в диапазоне; `priceFrom` — минимум по всем активным вариантам.
3. Пользователь открывает товар: `GET /api/catalog/products/{productId}`.
   - активный товар → `200 ProductDetailsResponse` (цвета, изображения, размеры, `variantId`, цены, `availableQuantity`, `available`, `defaultVariantId/ColorId/SizeId`);
   - неактивный/несуществующий → `404 "Product not found: {id}"`.
4. Frontend выбирает цвет и размер; запоминает `variantId` для корзины. Нормализует `url` изображений.
5. Чего нет: списка категорий/цветов/размеров, фильтра по цвету/размеру/наличию, поиска, сортировки. Цвета без активных вариантов приходят с `sizes: []`; `default*Id` могут быть `null`. Изображения в detail идут без гарантированного порядка.

## Flow 3. Регистрация — [РАБОТАЕТ, есть дефекты]

1. Форма: email, password (8..72), firstName (≤100), lastName (≤100), phone (`^\+?[0-9]{10,15}$`).
2. `POST /api/auth/register` с JSON.
3. Backend: валидирует DTO → email trim+lowercase, phone trim → проверяет дубликат → создаёт `CUSTOMER` с BCrypt(12) → создаёт пустую корзину → выпускает JWT + refresh → `201 AuthResponse`.
4. Frontend сохраняет `user`, `accessToken`, `refreshToken`.
5. Важно: `firstName`/`lastName` не сохраняются; профиль не создаётся. Дубликат email сейчас даёт `500 "Internal server error"` (дефект: нет обработчика `EmailAlreadyExistsException`). При ошибке корзины — `500 "Could not create cart"` с откатом регистрации. После регистрации роль всегда `CUSTOMER`.

## Flow 4. Вход — [РАБОТАЕТ, дефект нормализации email]

1. Форма email/password.
2. `POST /api/auth/login` `{ email, password }`.
3. Backend аутентифицирует через `AuthenticationManager`/`DaoAuthenticationProvider` (BCrypt), затем загружает пользователя и выпускает новую пару access+refresh (новая refresh-family).
4. `200 AuthResponse`; frontend сохраняет `user` (включая `role`), токены.
5. Ошибки: неверный пароль/неизвестный email/disabled → `401 "Invalid email or password"`; инфраструктурный сбой → `500 "Internal server error"`.
6. **[ДЕФЕКТ]** логин не нормализует email (в отличие от регистрации). Пока backend не исправлен, frontend обязан отправлять `email.trim().toLowerCase()`; иначе `User@Example.com` не войдёт. После каждого логина создаётся новая сессия; старые не отзываются.

## Flow 5. Восстановление сессии и авто-refresh — [РАБОТАЕТ, без /me]

1. При загрузке приложения frontend проверяет наличие refresh token (и, желательно, сохранённого `user`).
2. Если access истёк/отсутствует: `POST /api/auth/refresh` `{ refreshToken }` **без** `Authorization`.
3. Успех `200 TokenResponse`: сохранить новый access и **новый refresh** (старый отозван), повторить исходный запрос.
4. Ошибка `401 "Refresh token is invalid or expired"`: очистить сессию, показать login. При повторном использовании старого refresh вне 5-секундного grace backend отзывает всю family — все последующие refresh из неё тоже вернут 401.
5. Ограничение: endpoint'а `GET /api/users/me` нет. Роль/email после перезагрузки можно взять только из сохранённого объекта `user` (или декодировать email из JWT, но роли в JWT нет). Если `user` не сохранён, роль неизвестна до нового login.

## Flow 6. Выход — [РАБОТАЕТ с оговоркой]

1. `POST /api/auth/logout` `{ refreshToken }` (без `Authorization` желательно).
2. Backend отзывает всю family этого refresh token; ответ `204` (даже если токен неизвестен/неверного формата, но непустой).
3. Frontend удаляет access/refresh/user из хранилища.
4. Оговорка: access token **не отзывается** и остаётся валидным до `exp` (до 15 мин). Другие сессии (другие family) продолжают работать. Для полного выхода на всех устройствах API нет.

## Flow 7. Добавление товара в корзину — [РАБОТАЕТ, без проверки остатка]

1. Пользователь на карточке выбирает размер/цвет → получает `variantId` (например `10`).
2. `POST /api/cart/items` с `Authorization: Bearer <access>` и `{ "variantId": 10, "quantity": 2 }` (quantity 1..20).
3. Backend находит корзину пользователя, вариант; проверяет активность товара и варианта; если позиция уже есть — увеличивает количество (итог ≤20); сохраняет.
4. `201 CartItemResponse`: `id` (itemId), `variantId`, название/цвет/размер, `price`, `quantity`, `totalPrice`, `availableQuantity`, `available`, `imageUrl` (`/uploads/...`).
5. Ошибки: `400` валидация/`"Product is inactive"`/`"Variant is inactive"`/`"Quantity must not exceed 20"`; `401`; `404 "Cart not found"`/`"Variant not found"`; `500` при прочих.
6. **[ДЕФЕКТ/ограничение]** остаток не проверяется: можно добавить при `availableQuantity=0` или quantity > available. `available=false` показывается в ответе; frontend должен реагировать.

## Flow 8. Просмотр, изменение количества и удаление из корзины — [РАБОТАЕТ]

1. `GET /api/cart` → `200 CartResponse` (`id`, `items`, `totalQuantity`, `totalPrice`). `totalPrice` включает и недоступные позиции; цены — текущие цены вариантов.
2. Изменить количество: `PATCH /api/cart/items/{itemId}` `{ "quantity": 1..20 }` → `200 CartItemResponse`. `itemId` — `items[].id`, не `variantId`. Нет проверки остатка/активности.
3. Удалить: `DELETE /api/cart/items/{itemId}` → `204`.
4. Ошибки: `401`; `404 "Cart item not found"` для отсутствующей/чужой позиции (ownership через корзину текущего пользователя); `400` при quantity вне 1..20.
5. Пустая корзина после удаления последней позиции возвращается как `items: []`, `totalQuantity: 0`, `totalPrice: 0`; сама корзина остаётся.

## Flow 9. Проверка доступности перед оформлением — [ЧАСТИЧНО]

1. При открытии корзины/обновлении использовать `items[].available` и `items[].availableQuantity`.
2. `available = variant.active && product.active && availableQuantity >= item.quantity`; `availableQuantity = max(0, stock - reserved)`.
3. Позиции с `available=false` остаются в корзине и в `totalQuantity/totalPrice`; backend не удаляет их автоматически.
4. Рекомендация frontend: блокировать кнопку оформления при любой недоступной позиции, подсвечивать причину, предлагать изменить количество/удалить. Специального endpoint'а пересчёта/резервирования корзины нет; повторный `GET /api/cart` даёт свежие остатки.
5. Дальше оформление невозможно — см. Flow 10.

## Flow 10. Оформление заказа (checkout) — [НЕ РЕАЛИЗОВАНО]

1. В коде есть только DTO `CreateOrderRequest` (`addressId @NotNull @Positive`, `phone` по regex), `Order`, `OrderItem`, `OrderStatus`, `OrderResponse`, `OrderItemResponse`, `UpdateOrderStatusRequest`.
2. **Нет** контроллеров, сервисов и репозиториев заказов; нет endpoint'ов создания/просмотра/отмены заказа.
3. **Нет** управления адресами: `AddressCreateRequest` и `Address` не подключены к API; `CreateOrderRequest.addressId` невозможно получить легально.
4. Следовательно, кнопка «Оформить заказ» не может вызвать backend. Frontend должен показывать заглушку/сообщение о недоступности либо скрывать checkout до реализации backend. Резервирование товара при checkout не происходит.

## Flow 11. Оплата заказа — [НЕ РЕАЛИЗОВАНО]

1. Есть только модели/enum'ы: `Payment` (`order`, `provider`, `externalPaymentId`, `amount`, `status`, `paidAt`, `version`), `PaymentProvider` (`TBANK`, `YOOMONEY`), `PaymentStatus` (`PENDING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `REFUNDED`).
2. Нет endpoint'ов создания платежа, получения статуса, редиректа, callback/webhook, возврата.
3. Заказов тоже нет, поэтому привязать платёж не к чему. Кнопка «Оплатить» на frontend должна быть отключена/заглушена; интеграция платёжного провайдера — отдельная backend-задача.

## Flow 12. История заказов, доставка, трекинг, возвраты — [НЕ РЕАЛИЗОВАНО]

- Заказы: моделей/DTO достаточно для будущего контракта, но нет API и репозиториев; `Order.addItem` и `OrderItem` конструктор закомментированы, полноценное создание заказа в домене не завершено.
- Доставка: только модели/enum'ы `Delivery`, `DeliveryProvider` (`CDEK`, `RUSSIAN_POST`), `DeliveryMethod` (`PICKUP_POINT`, `COURIER`), `DeliveryStatus` (`CREATED`, `WAITING_FOR_HANDOVER`, `IN_TRANSIT`, `READY_FOR_PICKUP`, `DELIVERED`, `RETURNED`, `CANCELLED`), `DeliveryPoint`; нет контроллеров/сервисов/интеграций.
- Возвраты: только `ReturnRequest`, `ReturnItem`, `ReturnStatus` (`REQUESTED`, `UNDER_REVIEW`, `REJECTED`, `APPROVED`, `RECEIVED`, `REFUNDED`); нет API.
- Frontend: разделы «Мои заказы», «Доставка», «Возврат» должны быть заглушками/скрыты.

## Flow 13. Админ: создание каталога и загрузка изображений — [ЧАСТИЧНО]

1. Подготовить справочники: `POST /api/admin/categories` (`name`, `slug`, `parentId?` → `201`, без `id`), `POST /api/admin/colors` (`name`, `code`, `hexCode` → `201`, без `id`), `POST /api/admin/sizes` (`name`, `sortOrder?` → `200`, без `id`). Списков/получения id нет — id придётся брать из БД или из других ответов; это блокер удобной админки.
2. Создать товар: `POST /api/admin/products` (`multipart/form-data`):
   - part `product` — JSON `ProductCreateRequest` с `colors[].variants[]`;
   - parts `images` — файлы JPEG/PNG (≤10 MB каждый, ≤40 МП, в dev request ≤100 MB);
   - `commonImageIndexes` / `colors[].imageIndexes` — zero-based индексы в массиве `images`.
3. Проверки: категория/цвет/размер существуют (404), дубликаты SKU/размера (409), дубликат colorId (400), изображения (400), общий лимит >10 изображений на товар → `500` (дефект). При ошибке транзакции сохранённые файлы удаляются; при успехе файлы остаются в `uploads/products`, URL в ответе — сырой `storage_key`.
4. Ответ `201 ProductResponse`: товар активен, варианты с нулевым остатком и `InventoryBalance` (threshold=3, costPrice=null).
5. Обновление товара: `PUT /api/admin/products/{id}` меняет name/description/category/basePrice, **не меняет active** (поле обязательно, но игнорируется). Управления изображениями (добавить/удалить/сделать главным/переупорядочить) и цветами товара нет.
6. Варианты: `POST /api/admin/product-colors/{productColorId}/variants` (создать); `GET` списка возвращает все варианты (игнорирует цвет); `PUT /{variantId}` меняет sku/price; отсутствующий id → `500` (дефект); удаления/деактивации/default нет.

## Flow 14. Админ: склад, остатки и резервации — [ЧАСТИЧНО, критические дефекты]

1. Просмотр остатков: `GET /api/admin/inventory/balances?categoryId=&sizeId=&sku=&page=&size=` → `PagedModel<InventoryBalanceResponse>`; сортировка фиксированная `productName ASC, sku ASC`.
2. Операции: `POST .../balances/{variantId}/receipt` (приход), `/write-off` (списание, 409 при нехватке доступного), `/adjustment` (`direction=INCREASE|DECREASE`), `PATCH .../threshold` (порог, без движения). Все возвращают `200 InventoryBalanceResponse`; первые три создают движение (`RECEIPT/WRITE_OFF/ADJUSTMENT_IN/OUT`, `orderId=null`).
3. Движения: `GET /api/admin/inventory/movements?...` — **сейчас по коду падает `500`** из-за `variant.join("product")` в `InventoryMovementSearchDao` (у `ProductVariant` нет поля `product`); кроме того `InventoryMapper` кладёт в `productName` название цвета. Использовать нельзя до исправления.
4. Резервация: `POST /api/admin/inventory/reservations` `{ variantId, orderId, quantity, expiresAt (future) }` → `201`, статус `ACTIVE`. `orderId` не проверяется на существование заказа. Нехватка доступного → `409`.
5. Список: `GET /api/admin/inventory/reservations?status=ACTIVE` (по умолчанию только ACTIVE) → `PagedModel`.
6. Освобождение: `PATCH /api/admin/inventory/reservations/{id}/release` → `204`; повторное/неактивное → `500` (IllegalStateException не обработан).
7. Списание продажи: `PUT /api/admin/inventory/reservations/{id}/consumed` с `{ "salePrice": ... }` → `204`. **Критический дефект:** на свежем балансе `costPrice=null`, а SALE-движение требует непустой `costPrice`; endpoint упадёт `400 "Cost price must be non-negative"`, и задать costPrice через API нечем. Без ручного заполнения БД продажа/аналитика недостижимы. Просроченная/неактивная резервация → `500`.
8. Автоматическое истечение: планировщик каждые 60 секунд (`@Scheduled(fixedDelay=60_000)`) переводит просроченные `ACTIVE` в `EXPIRED` и возвращает reserved в доступное. Отдельного ручного endpoint'а expire нет.

## Flow 15. Админ: аналитика — [ЧАСТИЧНО, зависит от продаж]

1. Финансовые показатели (только `ADMIN`):
   `GET /api/admin/analytics/financial?type=REVENUE|GROSS_PROFIT&from=YYYY-MM-DD&to=YYYY-MM-DD` → `200` голое JSON-число (`BigDecimal`). Считается по `inventory_movements` с `movement_type='SALE'`, `order_id IS NOT NULL`; для `GROSS_PROFIT` также нужны `sale_price` и `cost_price`. Нет продаж → `0`.
2. Топ товаров:
   `GET /api/admin/analytics/top-products?type=SALES|PROFIT&page=0&size=3&from=&to=` → `200 TopProductsPageResponse` (`content[]`, `page`, `size`, `totalElements`, `totalPages`, `totalValue`).
   - `SALES`: доступно `MANAGER` и `ADMIN`; `revenue/profit=null`, `percentage` — доля проданных штук от общего количества, `totalValue` — общее количество.
   - `PROFIT`: только `ADMIN`; заполнены `soldQuantity/revenue/profit`, `percentage` — доля прибыли, `totalValue` — общая валовая прибыль.
3. Ограничения: `imageUrl` всегда `null`; валидация `page>=0`, `size 1..100`, `from<=to` (400); неверные типы/даты query, вероятно, дают `500`; подсчёт `totalElements` для PROFIT может расходиться с выборкой (count не проверяет sale/cost price).
4. Практическое следствие: поскольку Flow 10/11 не реализованы, а Flow 14 consume падает без costPrice, аналитика на чистом MVP будет пустой/нулевой, пока данные не созданы вручную через склад/БД. Frontend должен корректно показывать пустые состояния и скрывать `PROFIT`/`financial` от ролей без прав.
