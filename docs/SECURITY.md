# Security — Mens Clothing Store backend

> Документ описывает фактическую модель безопасности: аутентификацию, JWT,
> refresh-токены, правила доступа к URL, CORS и подтверждённые риски.
> Детальный гайд с примерами запросов — в [AUTHENTICATION_GUIDE.md](AUTHENTICATION_GUIDE.md).

## 1. Резюме модели безопасности

| Механизм | Реализация | Статус |
|---|---|---|
| Пароли | `BCryptPasswordEncoder(12)` | Implemented |
| Access token | JWT (HMAC-SHA256), TTL `PT15M` по умолчанию | Implemented |
| Refresh token | Opaque, 256 бит, SHA-256-хеш в БД, TTL `P30D` | Implemented |
| Ротация refresh | Новая запись в той же `family_id`, старая отзывается | Implemented |
| Reuse detection | Повтор отозванного токена вне grace-окна отзывает всю семью | Implemented |
| Grace-окно ротации | `PT5S` по умолчанию | Implemented |
| Logout | Отзыв всей семьи refresh-токенов | Implemented |
| Stateless API | `SessionCreationPolicy.STATELESS`, CSRF отключён | Implemented |
| Роли | `CUSTOMER`, `MANAGER`, `ADMIN`; читаются из БД на каждом запросе | Implemented |
| Проверка `enabled` | `JwtFilter` и ротация refresh проверяют `user.isEnabled()` | Implemented |
| CORS | 3 захардкоженных origin | Partially Implemented (см. §6) |
| Rate limiting / lockout | Отсутствует | Not Implemented |
| Отзыв access-токена | Невозможен до истечения TTL | Not Implemented |
| Refresh token в HttpOnly cookie | Нет, передаётся в JSON body | Not Implemented |

## 2. Аутентификация и фильтр-цепочка

### Компоненты

| Компонент | Роль |
|---|---|
| `SecurityConfiguration` | `SecurityFilterChain`, URL-правила, CORS, BCrypt, `AuthenticationManager` |
| `JwtFilter` (`OncePerRequestFilter`) | Извлекает `Bearer`-токен, валидирует, кладёт `Authentication` в контекст |
| `JwtService` | Генерация и парсинг JWT; ключ из `JWT_SECRET` (Base64) |
| `MyUserDetailsService` | Загружает `Users` по email, оборачивает в `UserPrincipal` |
| `UserPrincipal` | `UserDetails`: username = email, authorities = `ROLE_<role>`, `enabled` из БД |
| `RefreshTokenGenerator` | Генерирует 256-бит токен и SHA-256-хеш |
| `RefreshTokenService` | Выдача, ротация, отзыв семьи, reuse detection |
| `RestAuthenticationEntryPoint` | 401 JSON при отсутствии/невалидности аутентификации |
| `RestAccessDeniedHandler` | 403 JSON при отказе на уровне URL |
| `ApiErrorResponseWriter` | Единая сериализация 401/403 в `ApiErrorResponse` |

### JWT access token

- Алгоритм: HMAC-SHA256 (JJWT `signWith(SecretKey)`).
- Claims: `sub` = email, `iat`, `exp`. **Ролей и других данных в токене нет.**
- Ключ: `security.jwt.secret` ← env `JWT_SECRET`. Ожидается Base64-строка,
  декодированная в ключ длиной **не менее 256 бит**; иначе при старте
  выбрасывается `IllegalStateException`.
- TTL: `security.jwt.expiration` ← env `JWT_EXPIRATION`, по умолчанию `PT15M`.
  Нулевой/отрицательный TTL отклоняется при старте.
- При каждом запросе `JwtFilter`:
  1. Извлекает заголовок `Authorization: Bearer <token>`.
  2. Парсит подпись и срок действия.
  3. Загружает пользователя из БД по `sub`.
  4. Проверяет `enabled` и совпадение `sub` с `userDetails.getUsername()`.
  5. Устанавливает `UsernamePasswordAuthenticationToken` с актуальными ролями
     из БД.
- Ошибка парсинга/аутентификации → контекст очищается, возвращается
  `401 {"message":"Authentication required", ...}`.

> Следствие: смена роли или блокировка пользователя действуют **сразу**, даже
> по ещё не истёкшему access-токену. Обратная сторона — каждый защищённый
> запрос делает запрос в БД.

### Refresh token

- Формат: 32 случайных байта `SecureRandom` → base64url без padding (43 символа).
- В БД хранится только `SHA-256` в hex (64 символа) в `refresh_tokens.token_hash`.
- Схема хранения: `family_id` (UUID), `user_id`, `token_hash`, `issued_at`,
  `expires_at`, `revoked_at`, `replaced_by_id`.
- Ротация (`rotate`):
  - берёт `PESSIMISTIC_WRITE`-блокировку на строку по хешу;
  - если токен отозван — запускает reuse detection;
  - проверяет срок и `enabled` пользователя;
  - создаёт новую запись в той же семье, старую помечает `revoked_at` и
    `replaced_by_id`;
  - транзакция имеет `noRollbackFor = InvalidRefreshTokenException`, чтобы
    отзыв семьи при reuse detection **фиксировался**, даже если запрос
    отклонён.
- Grace-окно: если повторно использован только что ротированный токен в пределах
  `rotation-grace-period`, семья **не** отзывается, но запрос всё равно
  отклоняется.
- Logout: если строка токена соответствует regex `^[A-Za-z0-9_-]{43}$`,
  находится строка под блокировкой и отзывается вся семья; иначе операция
  молча завершается успешно (идемпотентно).

## 3. Правила доступа к URL

Фактические правила из `SecurityConfiguration` (порядок важен — первое
совпадение выигрывает):

| # | Условие | Доступ |
|---|---|---|
| 1 | `DispatcherType.ERROR` | permitAll |
| 2 | `POST /api/auth/register`, `/login`, `/refresh`, `/logout` | permitAll |
| 3 | `GET /api/catalog/**`, `GET /uploads/**` | permitAll |
| 4 | `/api/admin/analytics/financial` | `ADMIN` |
| 5 | `GET /api/admin/analytics/top-products` | `MANAGER` или `ADMIN` |
| 6 | `/api/admin/products/**`, `/api/admin/product-colors/**`, `/api/admin/categories/**`, `/api/admin/colors/**`, `/api/admin/sizes/**`, `/api/admin/inventory/**` | `MANAGER` или `ADMIN` |
| 7 | `/api/admin/**` (остальное) | `ADMIN` |
| 8 | `/api/cart`, `/api/cart/**` | authenticated |
| 9 | `anyRequest()` | denyAll |

Дополнительно на методе `ProductAnalyticsController.getTopProducts` стоит
`@PreAuthorize("hasRole('ADMIN') or #type.name() == 'SALES'")`:

- `ADMIN` может запрашивать и `SALES`, и `PROFIT`;
- `MANAGER` может запрашивать только `SALES`; `PROFIT` → 403;
- правило метода ужесточает URL-правило №5.

## 4. Sequence-диаграммы

### 4.1 Регистрация

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant U as UserController
    participant S as UserService
    participant DB as PostgreSQL
    participant CS as CartService
    participant RT as RefreshTokenService
    participant JWT as JwtService

    C->>U: POST /api/auth/register {email, password, firstName, lastName, phone}
    U->>S: register(request)
    S->>S: email = trim().toLowerCase(Locale.ROOT)
    S->>DB: existsByEmail(email)
    alt email уже существует
        S-->>C: 409? (фактически 500 — EmailAlreadyExistsException не обработан)
    else email свободен
        S->>S: BCrypt encode(password)
        S->>DB: INSERT users (role=CUSTOMER, enabled=true)
        S->>CS: createForUser(user)
        CS->>DB: INSERT carts
        S->>RT: issue(user)
        RT->>DB: INSERT refresh_tokens (family_id, sha256(token))
        S->>JWT: generateToken(email)
        S-->>C: 201 {user, accessToken, refreshToken}
    end
```

Примечание: `firstName` и `lastName` принимаются DTO и валидируются, но
`UserService.register` их **не сохраняет** (запись в `user_profiles` не
создаётся).

### 4.2 Логин

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant U as UserController
    participant S as UserService
    participant AM as AuthenticationManager
    participant UDS as MyUserDetailsService
    participant DB as PostgreSQL
    participant RT as RefreshTokenService
    participant JWT as JwtService

    C->>U: POST /api/auth/login {email, password}
    U->>S: login(request)
    S->>AM: authenticate(email, password)
    AM->>UDS: loadUserByUsername(email)
    UDS->>DB: findByEmail(email)
    alt пользователь найден и пароль верен
        AM-->>S: Authentication
        S->>DB: findByEmail(authentication.name)
        S->>RT: issue(user)
        RT->>DB: INSERT refresh_tokens
        S->>JWT: generateToken(email)
        S-->>C: 200 {user, accessToken, refreshToken}
    else неверные данные
        AM-->>S: AuthenticationException
        S-->>C: 401 Invalid email or password
    end
```

> Важное текущее поведение: `login` **не нормализует email** (не делает
> `trim().toLowerCase()`), в отличие от `register`. Регистр email при логине
> должен совпадать с сохранённым. Это подтверждается текущим кодом
> `UserService.login`.

### 4.3 Защищённый запрос и обновление access token

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant F as JwtFilter
    participant JWT as JwtService
    participant UDS as MyUserDetailsService
    participant DB as PostgreSQL
    participant API as Controller

    C->>F: GET /api/cart (Authorization: Bearer access)
    F->>JWT: parseToken(token)
    JWT-->>F: Claims (sub=email, exp)
    F->>UDS: loadUserByUsername(email)
    UDS->>DB: findByEmail(email)
    UDS-->>F: UserPrincipal (role, enabled)
    alt token валиден, user enabled
        F->>API: authenticated request
        API-->>C: 200
    else истёк/невалиден/disabled
        F-->>C: 401 Authentication required
    end

    Note over C,API: Access истёк — клиент обновляет токен
    C->>API: POST /api/auth/refresh {refreshToken}
    API->>API: RefreshTokenService.rotate()
    API-->>C: 200 {accessToken, refreshToken}
```

### 4.4 Reuse detection refresh-токена

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant RT as RefreshTokenService
    participant DB as PostgreSQL

    C->>RT: rotate(oldRefreshToken)
    RT->>DB: SELECT ... WHERE token_hash = ? FOR UPDATE
    DB-->>RT: revoked row (replaced_by != null)
    alt повтор в пределах grace-окна (PT5S)
        RT-->>C: 401 Refresh token is invalid or expired
        Note over RT,DB: Семья не отзывается
    else повтор вне grace-окна
        RT->>DB: UPDATE refresh_tokens SET revoked_at = now WHERE family_id = ?
        RT-->>C: 401 Refresh token is invalid or expired
        Note over RT,DB: Вся семья отозвана, транзакция коммитится
    end
```

## 5. Ошибки безопасности и их формат

Единый формат `ApiErrorResponse`:

```json
{
  "timestamp": "2026-01-01T12:00:00",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication required",
  "path": "/api/cart",
  "validationErrors": null
}
```

| Ситуация | HTTP | `message` |
|---|---|---|
| Нет/невалидный/истёкший access token | 401 | `Authentication required` |
| Неверный email/пароль | 401 | `Invalid email or password` |
| Невалидный/истёкший/отозванный refresh | 401 | `Refresh token is invalid or expired` |
| Отказ URL-правила (`AccessDeniedHandler`) | 403 | `Access denied` |
| Отказ `@PreAuthorize` (`GlobalExceptionHandler`) | 403 | `Access denied` |
| Пользователь `enabled=false` | 401 | `Authentication required` |

## 6. CORS

Фактическая конфигурация в `SecurityConfiguration`:

- Allowed origins: `http://localhost:5173`, `http://localhost:3000`,
  `http://192.168.0.15:5173`.
- Allowed methods: `GET, POST, PUT, PATCH, DELETE, OPTIONS`.
- Allowed headers: `*`.
- `allowCredentials = true`.
- CSRF отключён (stateless API).

Ограничения:

- Origin захардкожены в коде, а не вынесены в конфигурацию/переменные
  окружения. Для production-домена потребуется изменение кода или вынос в
  properties.
- `allowCredentials=true` в сочетании с `allowedHeaders=*` без явного перечня
  заголовков — нормально для Spring, но требует осознанного списка origin.

## 7. Подтверждённые риски и пробелы

| # | Риск | Уровень | Где |
|---|---|---|---|
| S1 | `login` не нормализует email — пользователь с `User@Example.com` не войдёт | High (UX/доступ) | `UserService.login` |
| S2 | Дубликат email при гонке регистрации не обработан как 409: `EmailAlreadyExistsException` не входит в `GlobalExceptionHandler` → 500 | High | `GlobalExceptionHandler`, `UserService` |
| S3 | Нет rate limiting / brute-force защиты / lockout | High (prod) | отсутствует |
| S4 | Access-токен нельзя отозвать до истечения TTL | Medium | архитектура JWT |
| S5 | Refresh-токен передаётся в JSON body, а не в `HttpOnly` cookie — XSS-риск | Medium | `AuthResponse`, `TokenResponse` |
| S6 | Нет HTTPS-принуждения на уровне приложения (обычно решается reverse proxy) | Medium (deploy) | конфигурация |
| S7 | CORS origins захардкожены | Medium | `SecurityConfiguration` |
| S8 | Нет аудита входов/отказов, нет мониторинга reuse detection | Medium | логирование только debug/warn |
| S9 | `JWT_SECRET` по умолчанию пустой; приложение не стартует без env — это безопасно, но требует явной документации | Informational | `application.yml`, `JwtService` |
| S10 | `enabled=false` проверяется в `JwtFilter` и ротации, но не при логине (Spring `DaoAuthenticationProvider` сам отклоняет `DisabledException`) | Informational | `UserPrincipal`, Spring Security |

### Рекомендуемые исправления (кратко)

1. Нормализовать email и в `login` (единая функция нормализации).
2. Добавить `EmailAlreadyExistsException` в обработчик 409 и полагаться на
   unique constraint при гонке.
3. Добавить rate limiting на `/api/auth/*` (на уровне приложения или proxy).
4. Рассмотреть refresh в `HttpOnly; Secure; SameSite=Strict` cookie.
5. Вынести CORS origins в конфигурацию.
6. Сократить TTL access-токена при необходимости и/или добавить `jti` +
   blacklist (но это уже про надёжность, см. [ROADMAP.md](ROADMAP.md)).

## 8. Матрица статусов

| Возможность | Статус |
|---|---|
| Регистрация, логин, refresh, logout | Implemented |
| Ротация refresh и reuse detection | Implemented |
| Проверка ролей на URL и методе | Implemented |
| Блокировка пользователя (`enabled=false`) | Implemented |
| Стандартизированные 401/403 JSON | Implemented |
| Конфигурируемый CORS | Partially Implemented |
| Rate limiting / lockout | Not Implemented |
| Отзыв access-токенов | Not Implemented |
| Аудит безопасности | Not Implemented |
| Refresh в HttpOnly cookie | Not Implemented |

## 9. Связанные документы

- [AUTHENTICATION_GUIDE.md](AUTHENTICATION_GUIDE.md) — подробные примеры запросов и lifecycle.
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md) — эндпоинты и коды ответов.
- [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) — переменные окружения.
- [ROADMAP.md](ROADMAP.md) — план усиления безопасности.
