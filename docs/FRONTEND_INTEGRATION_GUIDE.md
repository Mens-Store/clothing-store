# Frontend Integration Guide

Практическое руководство по интеграции frontend с **фактическим** backend. Разделы «Обязательно», «Желательно», «Отложено» — рекомендации по порядку работ; они не являются описанием уже реализованного поведения.

## 1. Базовые параметры

- **API base URL (локально):** `http://localhost:8080`.
- **Формат:** JSON, кроме `POST /api/admin/products` (`multipart/form-data`).
- **Auth:** `Authorization: Bearer <accessToken>`.
- **CORS разрешён только для** `http://localhost:5173`, `http://localhost:3000` и `http://192.168.0.15:5173`. Другие origin (включая production-домен) будут заблокированы, пока backend не изменён.
- **Проверка backend перед стартом frontend:** нужны PostgreSQL, переменные `DEV_DB_*`, `JWT_SECRET` (Base64 ≥ 32 байта). Приложение стартует с профилем `dev` по умолчанию (`spring.profiles.active: dev` в `application.yml`).

## 2. Аутентификация в клиенте

Фактическое поведение:

- `/api/auth/register`, `/api/auth/login` возвращают `{ user, accessToken, refreshToken }`.
- `/api/auth/refresh` возвращает `{ accessToken, refreshToken }`; старый refresh token становится недействительным (ротация).
- `/api/auth/logout` возвращает `204`; access token продолжает работать до истечения срока.
- Access token TTL по умолчанию 15 минут; refresh — 30 дней.
- В JWT нет ролей, поэтому роль берётся из `response.user.role` при login/register. Endpoint'а `GET /me` нет: после перезагрузки страницы без сохранённого `user` роль узнать неоткуда (можно декодировать `sub` как email, но не роль). Рекомендуется хранить `user` вместе с сессией до появления `/me`.
- **Логин чувствителен к регистру/пробелам email** в текущем рабочем дереве: перед отправкой login и register нормализуйте email: `email.trim().toLowerCase()`. После исправления backend это станет необязательным, но безопасно и сейчас.
- `refresh` нельзя вызывать с просроченным `Authorization` — не отправляйте его на `/api/auth/*`.
- На `401` от защищённого запроса выполните один refresh (single-flight), сохраните новую пару и повторите ровно один раз. При `401` от самого refresh — очистите сессию и редиректните на login.
- При logout отправьте refresh token, затем удалите оба токена и `user` локально.

Хранение (рекомендация MVP): access token — в памяти; refresh token — с осознанием XSS-риска (HttpOnly cookie backend пока не поддерживает). Не логируйте токены/пароли.

## 3. Практические правила по контракту

### 3.1 Изображения

Фактические форматы URL различаются:

| Источник | Поле | Формат |
|---|---|---|
| `GET /api/catalog/products` | `primaryImage` | сырой `storage_key` (`products/uuid.jpg`) или `null` |
| `GET /api/catalog/products/{id}` | `commonImages[].url`, `colors[].images[].url` | сырой `storage_key` или `null` |
| `GET/POST/PUT /api/admin/products` | `commonImages[].url`, `colors[].images[].url` | сырой `storage_key` или `null` |
| `GET /uploads/**` | — | статическая раздача файлов |
| `/api/cart` | `items[].imageUrl` | `/uploads/products/uuid.jpg` или `null` |
| `/api/admin/analytics/top-products` | `imageUrl` | всегда `null` |

**Обязательная нормализация на frontend:** для полей каталога/админки, если строка не начинается с `/uploads/` или `http(s)://`, подставлять `/uploads/${value}`. Для `cart.items[].imageUrl` использовать как есть. Для `null` — placeholder. Физические файлы лежат в `./uploads/products/` (в dev), раздаются публично без авторизации.

### 3.2 Деньги и даты

- Деньги приходят JSON-числами (`BigDecimal`). Точность/валюта в API не указаны; форматирование — на frontend. Не считайте итоги на клиенте как источник истины: `totalPrice` корзины приходит с сервера, но включает недоступные позиции.
- `LocalDateTime` приходит без таймзоны (например `2026-01-15T12:00:00`). Не прибавляйте `Z`/смещение без согласования с сервером; отображайте как локальное серверное время либо согласуйте обработку.
- `LocalDate` — `YYYY-MM-DD`; в аналитике `from`/`to` включительно.

### 3.3 Пагинация

- `PagedModel` (админские списки, резервации): `content` + `page { size, number, totalElements, totalPages }`.
- Публичный каталог возвращает сырой `Page` Spring Data; используйте `content`, `totalElements`, `totalPages`, `number`, `size`, не завязываясь на остальные поля.
- `GET /api/admin/inventory/movements` **не пагинируется** — возвращает весь массив (и сейчас, вероятно, падает с `500`, см. ниже).
- `GET /api/admin/analytics/top-products` использует собственные `page` (default 0), `size` (default 3, допустимо 1..100) и возвращает `TopProductsPageResponse`.
- Публичный каталог игнорирует `sort` (всегда `created_at DESC`); складские остатки игнорируют `sort` (всегда `productName ASC, sku ASC`). Не показывайте пользователю сортировку каталога, пока backend не поддержит её.

### 3.4 Ошибки

Единый формат:
```json
{ "timestamp": "...", "status": 400, "error": "Bad Request", "message": "...", "path": "...", "validationErrors": { "field": "..." } }
```
- `validationErrors` — объект только для bean validation; `message` там `"Validation failed"`.
- Показывайте `message` для 4xx/5xx, если оно не техническое; для `500` общий текст.
- **Не рассчитывайте на 400 для неверных query-параметров** (неверный enum/дата/тип): эти исключения не обработаны отдельно и, вероятно, дадут `500`. Валидируйте параметры на frontend.
- **Не рассчитывайте на 404/409 в ряде мест:** дубликат email при регистрации → `500`; неизвестный `productColorId` при создании варианта → `500`; отсутствующий вариант при `PUT` → `500`; неактивная резервация → `500`; общий лимит >10 изображений → `500`; неверный Content-Type/размер multipart → вероятно `500`.
- `403` означает «аутентифицирован, но нет прав»; `401` — «не аутентифицирован/токен недействителен/неверные credentials».

### 3.5 Публичный каталог

- `GET /api/catalog/products` — фильтры `categoryId`, `minPrice`, `maxPrice`; пагинация `page/size` (default 20). Нет поиска, сортировки, фильтров по цвету/размеру/наличию.
- `categoryId` можно получить только из другого источника: **endpoint'ов списка категорий/цветов/размеров нет**. Если нужно меню категорий, придётся временно захардкодить ID/заполнить из БД/добавить endpoint. Ответы `POST /api/admin/categories|colors|sizes` не содержат `id`.
- `GET /api/catalog/products/{id}` возвращает цвета/размеры/`variantId`/цены/остатки. Для корзины нужен именно `variantId` из `colors[].sizes[].variantId` (не `sizeId` и не `productId`).
- `defaultVariantId/defaultColorId/defaultSizeId` могут быть `null`, если у товара нет активных вариантов.
- Товар с `available=false` или `availableQuantity=0` всё ещё можно добавить в корзину (backend не блокирует), но frontend должен визуально блокировать выбор/показывать «нет в наличии».

### 3.6 Корзина

- `GET /api/cart` возвращает `items`, `totalQuantity`, `totalPrice`.
- `POST /api/cart/items` `{ variantId, quantity }` (1..20); повторное добавление увеличивает количество, суммарно не более 20 (иначе `400`).
- `PATCH /api/cart/items/{itemId}` `{ quantity }` (1..20) — `itemId` — это `items[].id`, не `variantId`.
- `DELETE /api/cart/items/{itemId}` → `204`.
- Backend **не резервирует товар** при добавлении в корзину и не проверяет остаток при add/update. `available` и `availableQuantity` в ответе — актуальный расчёт на момент запроса. Если `available=false`, позиция остаётся в корзине и входит в `totalPrice`; блокируйте оформление и предлагайте уменьшить/удалить.
- Чужая позиция возвращает `404` (не `403`) — это нормально для ownership-модели.
- Если корзины нет (например, пользователь создан в обход регистрации) — `404 "Cart not found"`, восстановления через API нет.

### 3.7 Checkout, заказы, оплата, доставка, возвраты

**Не реализовано.** Нет ни одного endpoint'а:
- нельзя создать заказ, получить список/детали заказов, отменить, повторить;
- нельзя получить/создать адрес (`AddressCreateRequest` не подключён, `GET/POST /addresses` отсутствуют);
- нельзя инициировать оплату, получить статус, обработать callback/webhook; `Payment`, `PaymentProvider` (`TBANK`, `YOOMONEY`), `PaymentStatus` — только модели/enum'ы;
- нельзя рассчитать/выбрать доставку, получить трекинг; `Delivery*` — только модели/enum'ы;
- нельзя оформить возврат; `ReturnRequest/ReturnItem/ReturnStatus` — только модели.

Кнопка «Оплатить» на frontend не должна вызывать несуществующий endpoint: на MVP её нужно отключить/показывать «оплата скоро» или реализовывать backend. Checkout-кнопка может вести на заглушку/форму без отправки заказа.

### 3.8 Админка: что реально можно делать

- Создать справочники: `POST /api/admin/categories|colors|sizes` (но без `id` в ответе; списков нет).
- Создать товар с цветами/вариантами/изображениями одним multipart-запросом `POST /api/admin/products`.
- Смотреть/обновлять товары (`GET`, `PUT`), удалять (`DELETE`). `PUT` **не меняет `active`**, хотя поле обязательно.
- Добавлять варианты `POST .../variants`; смотреть все варианты и обновлять SKU/цену; удаления/деактивации/default-варианта нет. `productColorId` в GET/PUT игнорируется.
- Склад: остатки, receipt/write-off/adjustment/threshold, резервации create/list/release/consume.
  - **Важно:** `consume` на свежем балансе падает `400 "Cost price must be non-negative"`, потому что `costPrice` нигде не задаётся через API. Не обещайте пользователю рабочее списание продажи, пока backend не добавит установку себестоимости.
  - `GET /api/admin/inventory/movements` по коду падает `500` из-за неверного join `variant.product`; не используйте его в UI до исправления.
  - `GET /api/admin/inventory/reservations` по умолчанию отдаёт только `ACTIVE`; для остальных статусов передавайте `status`.
- Аналитика: `financial` — только ADMIN; `top-products` — ADMIN (оба типа) / MANAGER (только `SALES`). Пока нет успешных `SALE`-движений с `order_id`, аналитика будет пустой/нулевой. `imageUrl` всегда `null`.

## 4. План интеграции

### Обязательно (MVP, можно делать сейчас против реального API)

1. HTTP-клиент с base URL, JSON, перехватом `Authorization`, обработкой `ApiErrorResponse` и single-flight refresh на `401`.
2. Auth-экраны: регистрация (учитывать, что имя/фамилия не сохраняются, но обязательны в форме), логин (нормализация email), logout, восстановление сессии по refresh token; хранение `user` для роли.
3. Публичный каталог: список с `page/size`, фильтры `categoryId/minPrice/maxPrice` (ID категорий — из согласованного временного источника), карточка товара, выбор цвета/размера по `variantId`, нормализация URL изображений.
4. Корзина: получить, добавить, изменить количество, удалить; отображение `available`/`availableQuantity`; запрет checkout при `available=false`; пустое состояние; обработка `404`.
5. Заглушки для checkout/оплаты/заказов/профиля/адресов с явным «недоступно» — без вызова отсутствующих endpoint'ов.
6. Role-aware UI: скрывать админ-разделы для CUSTOMER, финансовую аналитику для MANAGER, `PROFIT` для MANAGER; обрабатывать `403`.

### Желательно (после небольших backend-исправлений)

- Исправить login (trim/lowercase) и вернуть `/api/users/me` или класть роль в ответ refresh/токен, чтобы frontend не зависел от кэшированного `user`.
- Унифицировать URL изображений (`/uploads/...`) в каталоге/админке и исправить `ProductMapper`.
- Добавить `GET /api/categories`, `/colors`, `/sizes` (и id в ответы создания) — без них админка и фильтры неполноценны.
- Исправить `active` в `PUT /api/admin/products/{id}` и возвращать 404/409 вместо 500 для известных доменных ошибок.
- Добавить costPrice в склад (или способ его задания), исправить `InventoryMovementSearchDao` и `InventoryMapper`.
- Настроить CORS через конфигурацию для production-origin, ограничить размеры загрузки в prod.

### Отложено (требует реализации backend)

- Checkout/order lifecycle и address management.
- Payment integration (TBANK/YOOMONEY) + callback/webhook + статусы.
- Delivery (CDEK/Русская почта), трекинг.
- Returns/refunds.
- Полноценное управление каталогом: изображения (загрузка отдельно, reorder, delete, set primary), категории/цвета/размеры CRUD, цвета товара CRUD, варианты delete/deactivate/default.
- Admin user management, audit, rate limiting, OpenAPI, интеграционные тесты с БД/Testcontainers, Flyway-миграции.

## 5. Чек-лист перед подключением frontend

- [ ] Запущен PostgreSQL и заданы `DEV_DB_*`, `JWT_SECRET`; backend отвечает на `http://localhost:8080`.
- [ ] Frontend origin входит в `http://localhost:5173` / `http://localhost:3000` / `http://192.168.0.15:5173`.
- [ ] Проверены register → login → refresh → logout на реальном backend.
- [ ] Учтён регистрозависимый login (нормализация email на клиенте).
- [ ] URL изображений нормализуются через `/uploads/`.
- [ ] Для checkout/оплаты нет вызовов несуществующих endpoint'ов.
- [ ] Ошибки 400/401/403/404/409/500 отображаются по `ApiErrorResponse`.
