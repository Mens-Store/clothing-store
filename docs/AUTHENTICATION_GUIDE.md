# Authentication Guide — JWT, refresh tokens, security, HTTP-последовательности

Документ фиксирует фактическую реализацию в ветке `feature/cart`. Все выводы сделаны по коду; интеграционные проверки с PostgreSQL не выполнялись (в тестах используется MockMvc/unit).

## 1. Модель аутентификации

- **Stateless HTTP API:** `SessionCreationPolicy.STATELESS`, CSRF отключён, cookie не используются.
- **Access token:** JWT, подписан HMAC-ключом (JJWT 0.12.6; ключ декодируется из Base64 `JWT_SECRET`, должен быть не менее 256 бит, иначе приложение не стартует). Claims: только `sub` (email), `iat`, `exp`. Ролей/прав в токене нет.
- **TTL access token:** `security.jwt.expiration`, по умолчанию `PT15M`. TTL должен быть положительным, иначе ошибка старта.
- **Refresh token:** непрозрачная строка 256 бит `SecureRandom`, base64url без padding — ровно 43 символа `[A-Za-z0-9_-]`. В БД хранится только SHA-256 hex (64 символа), сама строка клиенту не восстанавливается.
- **Refresh TTL:** `security.refresh-token.expiration`, по умолчанию `P30D`. Grace-период ротации: `security.refresh-token.rotation-grace-period`, по умолчанию `PT5S`.
- **Пароли:** BCrypt strength 12.
- **Роли:** `CUSTOMER`, `MANAGER`, `ADMIN`; `UserPrincipal` выдаёт authority `ROLE_<role>`. Самостоятельная регистрация всегда создаёт `CUSTOMER`.
- **Загрузка пользователя на каждом запросе:** `JwtFilter` парсит JWT, берёт `sub` (email), вызывает `MyUserDetailsService.loadUserByUsername(email)` и загружает актуального пользователя из БД. Поэтому смена роли, отключение (`enabled=false`) или удаление пользователя действуют на следующий же запрос, несмотря на старый JWT.
- **Проверка JWT:** подпись + `exp` проверяются JJWT; дополнительно `userDetails.getUsername().equals(claims.getSubject())` и `userDetails.isEnabled()`. Ошибка парсинга/просрочка/неизвестный пользователь/disabled → `JwtFilter` очищает контекст и вызывает `RestAuthenticationEntryPoint` → `401` `"Authentication required"` (JSON `ApiErrorResponse`).
- **Отсутствие заголовка:** если `Authorization` отсутствует или не начинается с `Bearer `, фильтр просто пропускает запрос дальше; публичные endpoint'ы работают, защищённые возвращают `401` от entry point; для аутентифицированного пользователя без прав — `403`.
- **Важно:** невалидный/просроченный `Bearer` отклоняется с `401` **даже на публичных URL** (`/api/auth/login`, `/api/auth/refresh`, `/api/auth/logout`, каталог, `/uploads/**`), потому что `JwtFilter` срабатывает до авторизации. Фронтенд не должен отправлять просроченный access token на `/api/auth/refresh` и `/api/auth/login`.
- **401 vs 403:**
  - нет/невалидный/просроченный токен, disabled/удалённый пользователь → `401` `"Authentication required"` (entry point).
  - аутентифицированный пользователь без нужной роли (URL-правило или `@PreAuthorize`) → `403` `"Access denied"` (`RestAccessDeniedHandler` или `GlobalExceptionHandler`).
  - неверные учётные данные на `/login` → `401` `"Invalid email or password"`.
  - невалидный refresh token → `401` `"Refresh token is invalid or expired"`.

## 2. Ролевая матрица URL (порядок правил в `SecurityConfiguration`)

Правила проверяются сверху вниз; первое совпадение выигрывает.

| # | Правило | Кто допущен |
|---|---|---|
| 1 | `DispatcherType.ERROR` | permitAll (внутренний error dispatch) |
| 2 | `POST /api/auth/register`, `/login`, `/refresh`, `/logout` | permitAll |
| 3 | `GET /api/catalog/**`, `GET /uploads/**` | permitAll |
| 4 | `/api/admin/analytics/financial` | только `ADMIN` |
| 5 | `GET /api/admin/analytics/top-products` | `MANAGER`, `ADMIN` (+ method security) |
| 6 | `/api/admin/products`, `/api/admin/products/**`, `/api/admin/product-colors/**`, `/api/admin/categories`, `/api/admin/categories/**`, `/api/admin/colors`, `/api/admin/colors/**`, `/api/admin/sizes`, `/api/admin/sizes/**`, `/api/admin/inventory`, `/api/admin/inventory/**` | `MANAGER`, `ADMIN` |
| 7 | `/api/admin/**` (остальное) | только `ADMIN` |
| 8 | `/api/cart`, `/api/cart/**` | любой аутентифицированный (`CUSTOMER`, `MANAGER`, `ADMIN`) |
| 9 | `anyRequest()` | `denyAll()` |

Дополнительно на `GET /api/admin/analytics/top-products` стоит `@PreAuthorize("hasRole('ADMIN') or #type.name() == 'SALES'")`: `MANAGER` может запрашивать только `type=SALES`; `PROFIT` для него → `403`. `ADMIN` может оба.

Следствие `denyAll()`: неизвестный URL (не совпавший с правилами выше) для анонима даст `401`, для аутентифицированного — `403`, а не `404`.

## 3. Сроки, ротация и reuse detection

1. `POST /api/auth/register` и `/login` создают новую refresh-family (`familyId = UUID`), сохраняют hash токена, `issuedAt=now`, `expiresAt=now+expiration`, возвращают raw refresh + access.
2. `POST /api/auth/refresh`:
   - проверяет формат raw token по regex (иначе сразу `InvalidRefreshTokenException`, без запроса в БД);
   - ищет hash с `PESSIMISTIC_WRITE`;
   - если токен уже отозван:
     - если у него есть `replacedBy` и `revokedAt` попадает в grace-окно (`revokedAt.isAfter(now.minus(grace))`) — возвращает `401` без отзыва family (защита от параллельного refresh);
     - иначе отзывает всю family и возвращает `401`;
   - если токен просрочен — `401` без отзыва family;
   - если пользователь disabled — отзывает family и `401`;
   - иначе создаёт replacement в той же family, отзывает текущий, привязывает `replacedBy`, возвращает новый access + refresh.
   - Транзакция `rotate` помечена `noRollbackFor = InvalidRefreshTokenException`, чтобы отзыв family при reuse сохранился.
3. `POST /api/auth/logout`:
   - невалидный формат или неизвестный токен — молча `204`;
   - найденный токен — отзывает всю его family; `204`.
4. Access token не хранится на сервере и при logout/refresh не отзывается; он живёт до `exp`.
5. Каждый новый login создаёт отдельную family; logout одной family не завершает другие сессии.
6. Нет endpoint'а `/me`, нет logout-all, нет списка сессий.

## 4. Текущая особенность логина (незакоммиченное изменение)

В рабочем дереве `UserService.login` передаёт `request.email()` в `UsernamePasswordAuthenticationToken` без `trim()`/`toLowerCase()`. При регистрации email нормализуется (`trim().toLowerCase(Locale.ROOT)`). Поэтому:

- зарегистрированный `User@Example.com` сохранится как `user@example.com`;
- вход с `User@Example.com` в текущем коде не найдёт пользователя → `401` `"Invalid email or password"`;
- вход с `user@example.com` работает.

Фронтенд должен нормализовать email (trim + lower-case) перед отправкой login/register, пока backend не исправлен. Это рекомендация, а не скрытие бага; в отчёте о готовности он отмечен как дефект.

## 5. Хранение токенов на клиенте (рекомендация, не текущее поведение backend)

Backend возвращает оба токена в JSON body и не умеет ставить HttpOnly cookie. Для текущего MVP:

- access token можно держать в памяти вкладки/приложения;
- refresh token нельзя считать защищённым от XSS при хранении в `localStorage`; допустимый компромисс MVP — `sessionStorage`/`localStorage` с пониманием риска, либо последующий перевод refresh на HttpOnly Secure SameSite cookie (потребует изменений backend);
- не логировать токены и пароли;
- при `401` от защищённого endpoint'а пытаться выполнить refresh **один раз** (single-flight), затем повторить исходный запрос; при неудаче очистить сессию и показать login;
- не отправлять `Authorization` на `/api/auth/login`, `/register`, `/refresh`, `/logout`, если токен мог истечь.

## 6. Семь HTTP-последовательностей

Обозначения: `FE` — фронтенд, `BE` — backend, `AT` — access token, `RT` — refresh token. Все ошибки — JSON `ApiErrorResponse`.

### Последовательность 1 — Регистрация

```http
FE -> BE: POST /api/auth/register
Content-Type: application/json

{"email":" User@Example.com ","password":"password123","firstName":"John","lastName":"Doe","phone":"+79990000000"}

BE: 201 Created
{"user":{"id":1,"email":"user@example.com","role":"CUSTOMER","phone":"+79990000000","createdAt":"..."},
 "accessToken":"<AT>","refreshToken":"<RT>"}
```

BE: валидирует DTO → нормализует email/phone → проверяет `existsByEmail` → создаёт `Users` (BCrypt 12, CUSTOMER, enabled) → создаёт пустую корзину → сохраняет refresh-family → возвращает токены. Имя/фамилия не сохраняются. При сбое корзины — `500 "Could not create cart"` и откат. При дубликате email — `500 "Internal server error"` (дефект: ожидается 409).

### Последовательность 2 — Вход

```http
FE -> BE: POST /api/auth/login
Content-Type: application/json

{"email":"user@example.com","password":"password123"}

BE -> FE: 200 OK
{"user":{...},"accessToken":"<AT1>","refreshToken":"<RT1>"}
```

Новый `login` создаёт новую refresh-family. Неверный пароль/неизвестный email/disabled → `401 {"status":401,"message":"Invalid email or password",...}`. Инфраструктурная ошибка → `500 "Internal server error"`.

### Последовательность 3 — Защищённый запрос с валидным access token

```http
FE -> BE: GET /api/cart
Authorization: Bearer <AT1>

BE: JwtFilter извлекает AT1 -> проверяет подпись/exp -> sub=email -> загружает Users из БД
    -> проверяет enabled -> кладёт UserPrincipal в SecurityContext
BE -> FE: 200 OK
{"id":10,"items":[],"totalQuantity":0,"totalPrice":0}
```

Если пользователь disabled или удалён после выпуска AT1 — `401 "Authentication required"`. Если роль изменена — применяются новые authorities из БД.

### Последовательность 4 — Истёк access token → refresh → повтор

```http
FE -> BE: GET /api/cart
Authorization: Bearer <expired AT1>
BE -> FE: 401 {"status":401,"error":"Unauthorized","message":"Authentication required","path":"/api/cart","validationErrors":null}

FE -> BE: POST /api/auth/refresh
Content-Type: application/json
(без Authorization)

{"refreshToken":"<RT1>"}

BE: 200 OK
{"accessToken":"<AT2>","refreshToken":"<RT2>"}
(старый RT1 отозван, RT2 в той же family)

FE -> BE: GET /api/cart
Authorization: Bearer <AT2>
BE -> FE: 200 OK ...
```

Фронтенд должен сохранить `RT2` (а не `RT1`) и повторить исходный запрос один раз. Параллельные refresh-запросы нужно объединять (single-flight), иначе второй запрос с тем же `RT1` получит `401`, хотя в пределах 5 секунд family останется жива.

### Последовательность 5 — Повторное использование refresh token / конкурентный refresh

```http
FE -> BE: POST /api/auth/refresh {"refreshToken":"<RT1>"}   -> 200 {"accessToken":"<AT2>","refreshToken":"<RT2>"}
FE -> BE: POST /api/auth/refresh {"refreshToken":"<RT1>"}   (повтор)
BE -> FE: 401 {"status":401,"message":"Refresh token is invalid or expired",...}
```

- Если повтор произошёл **в пределах grace (5s)**: `RT2` остаётся валидным, family не отозвана.
- Если повтор произошёл **позже grace**: `revokeFamily` отзывает `RT2` и все последующие токены family; все они дадут `401`.
- Если `RT1` просрочен: `401`, family не отзывается автоматически.
- Если пользователь disabled: family отзывается, `401`.

### Последовательность 6 — Выход (logout)

```http
FE -> BE: POST /api/auth/logout
Content-Type: application/json

{"refreshToken":"<RT2>"}

BE -> FE: 204 No Content
```

BE отзывает всю family токена `RT2`. `RT2` и любые ротированные из него токены больше не пройдут refresh. При этом текущий `AT2` **остаётся валидным до exp** — фронтенд обязан удалить его из памяти сам. Повторный logout/неизвестный/некорректный по формату (но непустой) refresh token тоже вернёт `204`; пустой/отсутствующий `refreshToken` — `400 "Validation failed"`.

### Последовательность 7 — Отказ по роли и невалидный JWT

```http
# CUSTOMER или MANAGER на финансовую аналитику (только ADMIN)
FE -> BE: GET /api/admin/analytics/financial?type=REVENUE
Authorization: Bearer <AT>
BE -> FE: 403 {"status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/analytics/financial","validationErrors":null}

# MANAGER на top-products с type=PROFIT (URL пускает, method security запрещает)
GET /api/admin/analytics/top-products?type=PROFIT
Authorization: Bearer <AT manager>
BE -> FE: 403 "Access denied"

# любой клиент с испорченным/просроченным токеном
GET /api/catalog/products
Authorization: Bearer bad.token.value
BE -> FE: 401 "Authentication required"  (несмотря на публичность каталога)

# без токена на защищённом URL
GET /api/cart
BE -> FE: 401 "Authentication required"
```

## 7. CORS и security-заголовки

- Разрешённые origins (жёстко в коде): `http://localhost:5173`, `http://localhost:3000`, `http://192.168.0.15:5173`.
- Методы: `GET, POST, PUT, PATCH, DELETE, OPTIONS`.
- Разрешённые заголовки: `*`; credentials: `true` (`Access-Control-Allow-Credentials: true`).
- `exposedHeaders` не настроены.
- Для production-домена фронтенда потребуется изменить `SecurityConfiguration` (или вынести origins в конфигурацию); сейчас запросы с иного origin будут отклонены браузером/Spring CORS.
- CSRF отключён (ожидаемо для stateless Bearer API, но означает, что при переходе на cookie-based refresh понадобится CSRF-защита).
- Нет rate limiting, блокировки после неудачных попыток, HTTPS/HSTS-принуждения на уровне приложения, аудита входов.

## 8. Проверка тестами

Запуск: `.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"` → **130 тестов, 0 failures, 0 errors** (BUILD SUCCESS). `MensClothingStoreApplicationTests.contextLoads` исключён: для полного контекста нужны PostgreSQL и переменные окружения (`DEV_DB_*`, `JWT_SECRET` и др.). Auth-тесты покрывают refresh lifecycle, reuse/grace, logout, JWT validation, 401/403 и правила доступа; интеграционный тест с реальной БД не выполнялся.
