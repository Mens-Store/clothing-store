# Deployment and Configuration — Mens Clothing Store backend

> Профили Spring, переменные окружения, локальный запуск, Dockerfile, CI и
> production-чек-лист. Секреты и значения переменных не приводятся — только
> имена и назначение.

## 1. Требования к окружению

| Компонент | Версия / примечание |
|---|---|
| JDK | 21 |
| Maven | через Maven Wrapper (`mvnw` / `mvnw.cmd`) |
| PostgreSQL | доступная БД; локально поднимается через `docker-compose.yml` |
| Redis | доступный Redis 7+; локально поднимается через `docker-compose.yml` |
| Docker | нужен для `docker compose` и Testcontainers-интеграции |
| ОС | любая с JDK 21 (в репозитории есть `mvnw` и `mvnw.cmd`) |
| Сеть | порт приложения по умолчанию 8080 |

## 2. Конфигурационные файлы

| Файл | Отслеживается Git | Назначение |
|---|---|---|
| `src/main/resources/application.yml` | да | Общие настройки: Flyway (`db/migration`), Hibernate `validate`, JWT, refresh, Redis, TTL кэша |
| `src/main/resources/application-dev.yml` | да | Локальная БД (`DEV_DB_*`), `ddl-auto: validate`, upload-dir, multipart |
| `src/main/resources/application-prod.yml` | да | Prod-БД (`DB_*`), `ddl-auto: validate`, Flyway `enabled: true`, upload-dir из `APP_STORAGE_UPLOAD_DIR` |
| `src/test/resources/application-test.yml` | да | Test-профиль: `ddl-auto: validate`, TTL кэша, upload-dir |
| `docker-compose.yml` | да | PostgreSQL + Redis для локальной разработки |
| `.env.example` | да | Образец локальных env-переменных (без секретов) |
| `.github/workflows/ci.yml` | да | CI: сборка и все тесты (Testcontainers) |
| `Dockerfile` | да | Multi-stage образ |

### 2.1 `application.yml`

```yaml
spring:
  flyway:
    enabled: true
    locations: classpath:db/migration
  jpa:
    hibernate:
      ddl-auto: validate
  cache:
    type: redis
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      database: ${REDIS_DATABASE:0}
      password: ${REDIS_PASSWORD:}
      timeout: ${REDIS_TIMEOUT:2s}
      connect-timeout: ${REDIS_CONNECT_TIMEOUT:2s}

security:
  jwt:
    secret: ${JWT_SECRET:}   # значения по умолчанию нет: пустой секрет отклоняется при старте
    expiration: ${JWT_EXPIRATION:PT15M}
  refresh-token:
    expiration: ${REFRESH_TOKEN_EXPIRATION:P30D}
    rotation-grace-period: ${REFRESH_ROTATION_GRACE:PT5S}

app:
  cache:
    categories-ttl: ${CACHE_CATEGORIES_TTL:PT1H}
    catalog-ttl: ${CACHE_CATALOG_TTL:PT5M}
```

Активный профиль не зафиксирован в `application.yml`: для локального запуска
задайте `SPRING_PROFILES_ACTIVE=dev`, для production — `prod`.

### 2.2 `application-dev.yml`

```yaml
app:
  storage:
    upload-dir: ./uploads

spring:
  servlet:
    multipart:
      max-file-size: 10MB
      max-request-size: 100MB
  datasource:
    url: jdbc:postgresql://${DEV_DB_HOST}:${DEV_DB_PORT}/${DEV_DB_NAME}
    username: ${DEV_DB_USERNAME}
    password: ${DEV_DB_PASSWORD}
    driver-class-name: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: true
    properties:
      hibernate:
        format_sql: true
    database: postgresql
    database-platform: org.hibernate.dialect.PostgreSQLDialect
```

> Файл хранится в репозитории; значения подключения берутся из `DEV_DB_*`.
> Секреты задавайте через окружение или локальный `.env` (он в `.gitignore`).

### 2.3 `application-prod.yml`

```yaml
spring:
  datasource:
    url: jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
    driver-class-name: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false
    properties:
      hibernate:
        format_sql: false
    database: postgresql
    database-platform: org.hibernate.dialect.PostgreSQLDialect
  flyway:
    enabled: true
    locations: classpath:db/migration

app:
  storage:
    upload-dir: ${APP_STORAGE_UPLOAD_DIR}
```

Особенности prod-профиля:
- `ddl-auto: validate` — Hibernate только проверяет схему.
- Flyway подключён (`spring-boot-starter-flyway`, `flyway-database-postgresql`),
  `spring.flyway.enabled=true`; при старте применяются `V1`–`V8` из
  `classpath:db/migration` до проверки схемы Hibernate.
- `app.storage.upload-dir` берётся из `APP_STORAGE_UPLOAD_DIR` (без значения
  по умолчанию; в образе задано `/app/uploads`).
- `spring-boot-starter-actuator` подключён, `GET /actuator/health` и
  `/actuator/health/**` открыты в `SecurityConfiguration` для healthcheck.
- В профиле `prod` активен `UnconfiguredPaymentGateway` (fail-closed):
  контекст стартует, но любые платёжные операции возвращают `502`, пока не
  подключён реальный провайдер (см. `checkout-payment.md`).

## 3. Переменные окружения

| Переменная | Профиль | Назначение | Обязательна | Значение по умолчанию |
|---|---|---|---|---|
| `JWT_SECRET` | все | Base64-ключ HMAC-SHA256 (≥ 256 бит) | да | пусто → ошибка старта |
| `JWT_EXPIRATION` | все | TTL access token (ISO-8601 duration) | нет | `PT15M` |
| `REFRESH_TOKEN_EXPIRATION` | все | TTL refresh token | нет | `P30D` |
| `REFRESH_ROTATION_GRACE` | все | Grace-окно ротации refresh | нет | `PT5S` |
| `DEV_DB_HOST` | dev | Хост БД | да (dev) | — |
| `DEV_DB_PORT` | dev | Порт БД | да (dev) | — |
| `DEV_DB_NAME` | dev | Имя БД | да (dev) | — |
| `DEV_DB_USERNAME` | dev | Пользователь БД | да (dev) | — |
| `DEV_DB_PASSWORD` | dev | Пароль БД | да (dev) | — |
| `DB_HOST` | prod | Хост БД | да (prod) | — |
| `DB_PORT` | prod | Порт БД | да (prod) | — |
| `DB_NAME` | prod | Имя БД | да (prod) | — |
| `DB_USERNAME` | prod | Пользователь БД | да (prod) | — |
| `DB_PASSWORD` | prod | Пароль БД | да (prod) | — |
| `REDIS_HOST` | все | Хост Redis | нет | `localhost` |
| `REDIS_PORT` | все | Порт Redis | нет | `6379` |
| `REDIS_DATABASE` | все | Номер БД Redis | нет | `0` |
| `REDIS_PASSWORD` | все | Пароль Redis | нет | пусто |
| `REDIS_TIMEOUT` | все | Таймаут команд Redis | нет | `2s` |
| `REDIS_CONNECT_TIMEOUT` | все | Таймаут подключения к Redis | нет | `2s` |
| `CACHE_CATEGORIES_TTL` | все | TTL кэша категорий | нет | `PT1H` |
| `CACHE_CATALOG_TTL` | все | TTL кэша каталога | нет | `PT5M` |
| `APP_STORAGE_UPLOAD_DIR` | prod (и любой не-dev) | Каталог загрузок | да (из-за отсутствия дефолта) | — (в dev `./uploads`) |

> Никакие значения секретов в документацию не включены. Для локального запуска
> создайте собственный ключ и БД.

## 4. Профили: сравнение

| Параметр | `dev` | `prod` |
|---|---|---|
| Активен по умолчанию | нет, задаётся `SPRING_PROFILES_ACTIVE=dev` | нет, задаётся `SPRING_PROFILES_ACTIVE=prod` (в образе) |
| `ddl-auto` | `validate` | `validate` |
| `show-sql` | `true` | `false` |
| Multipart | 10 MB / 100 MB | не задано (дефолты Spring Boot) |
| Upload-dir | `./uploads` | `${APP_STORAGE_UPLOAD_DIR}` (в образе `/app/uploads`) |
| Flyway | `enabled: true` (из `application.yml`) | `enabled: true` |
| Security | одинаково (плюс `/actuator/health` разрешён) | одинаково (плюс `/actuator/health` разрешён) |

> В `Dockerfile` задано `SPRING_PROFILES_ACTIVE=prod` и
> `APP_STORAGE_UPLOAD_DIR=/app/uploads`, поэтому контейнер стартует в
> production-профиле.

## 5. Локальный запуск

1. Запустите PostgreSQL и Redis через Docker Compose:
   ```powershell
   Copy-Item .env.example .env   # замените пароли и JWT_SECRET
   docker compose up -d --wait
   docker compose ps
   ```
   Если порт `5432` уже занят локальной БД, задайте свободный `DEV_DB_PORT`
   (например, `5433`) в `.env` и для приложения.
2. Задайте переменные окружения `DEV_DB_*`, `REDIS_*`, `JWT_SECRET` и
   `SPRING_PROFILES_ACTIVE=dev` в shell/IDE. Docker Compose читает локальный
   `.env` (он в `.gitignore`), но Spring Boot не загружает `.env` автоматически,
   поэтому передайте те же значения приложению через окружение.
   `JWT_SECRET` — Base64-строка, декодирующаяся в ≥ 32 байта. Пример
   генерации (в PowerShell, без вывода значения в документацию):
   ```powershell
   [Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Max 256 }))
   ```
3. Запуск:
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   При старте Flyway применит миграции `V1`–`V8` к БД (на чистой БД создаст все
   26 таблиц), затем Hibernate проверит схему (`validate`).
4. Приложение слушает порт `8080` (Spring Boot default).
5. Каталог загрузок `./uploads` создаётся автоматически при старте
   `ImageStorageService`.
6. Остановка инфраструктуры: `docker compose down` (данные в named volumes
   сохраняются; `-v` удаляет их).

Подробнее о Redis-кэше, ключах, TTL и инвалидации —
в [redis-caching.md](redis-caching.md).

### Запуск тестов

```powershell
# Полный прогон: unit + integration с Testcontainers PostgreSQL/Redis (нужен Docker)
.\mvnw.cmd verify

# Только Flyway-миграции + Hibernate validate на чистой PostgreSQL
.\mvnw.cmd test "-Dtest=FlywayMigrationIntegrationTest"

# Только Redis-интеграция
.\mvnw.cmd test "-Dtest=CatalogRedisCacheIntegrationTest"
```

Тестовый профиль `test` (`src/test/resources/application-test.yml`) и
`TestContainersConfiguration` автоматически поднимают PostgreSQL и Redis в
контейнерах; production-сервисы не используются. `contextLoads` и
`FlywayMigrationIntegrationTest` также проходят через Testcontainers.

## 6. Docker

`Dockerfile` — multi-stage:

```dockerfile
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn clean package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --home-dir /app app
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
RUN mkdir -p /app/uploads && chown -R app:app /app
ENV SPRING_PROFILES_ACTIVE=prod \
    APP_STORAGE_UPLOAD_DIR=/app/uploads
USER app
VOLUME ["/app/uploads"]
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Фактические особенности:

| # | Замечание |
|---|---|
| DF1 | Тесты в образе не запускаются (`-DskipTests`); они выполняются в CI |
| DF2 | Контейнер работает от non-root пользователя `app` |
| DF3 | `HEALTHCHECK` обращается к `/actuator/health` (actuator + curl в образе) |
| DF4 | `SPRING_PROFILES_ACTIVE=prod` задан в образе |
| DF5 | `/app/uploads` объявлен volume; для персистентности подключите внешний volume |
| DF6 | `.dockerignore` исключает `target/`, `uploads/`, `.env`, IDE-файлы |
| DF7 | `docker-compose.yml` поднимает только PostgreSQL и Redis; приложение запускается на хосте или отдельным контейнером |

### 6.1 `docker-compose.yml`

- `postgres` (`postgres:17-alpine`) и `redis` (`redis:7-alpine`) в одной сети
  `backend`;
- named volumes `postgres_data` и `redis_data`; `docker compose down` без `-v`
  данные не удаляет;
- healthchecks для обоих сервисов;
- порты опубликованы только на `127.0.0.1`;
- используются существующие имена переменных `DEV_DB_*`, `REDIS_*` (см.
  `.env.example`);
- Redis поддерживает необязательный `REDIS_PASSWORD` и запускается с AOF;
- приложение в compose не входит — запускается локально на хосте.

## 7. CI

`.github/workflows/ci.yml`:

- Триггеры: `push` в `main` и `"**"` (фактически все ветки), `pull_request` в `main`.
- Permissions: `contents: read`.
- Concurrency: `backend-ci-${{ github.ref }}`, `cancel-in-progress: true`.
- Шаги:
  1. `actions/checkout@v6`;
  2. `actions/setup-java@v6` (Temurin 21, cache maven);
  3. `chmod +x mvnw`;
  4. проверка доступности Docker (`docker info`) для Testcontainers;
  5. `./mvnw --batch-mode --no-transfer-progress verify`.

`verify` запускает все unit- и интеграционные тесты, включая
`MensClothingStoreApplicationTests.contextLoads`,
`FlywayMigrationIntegrationTest` и `CatalogRedisCacheIntegrationTest`. Они
используют Testcontainers (PostgreSQL и Redis) через `@ServiceConnection`,
поэтому CI не требует внешних сервисов или production-секретов. На
`ubuntu-latest` Docker доступен по умолчанию; тесты не отключаются.

## 8. Production-чек-лист

- [ ] `SPRING_PROFILES_ACTIVE=prod`
- [ ] Заданы `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`
- [ ] Заданы `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` (если Redis с auth),
      при необходимости `REDIS_DATABASE`, `CACHE_*_TTL`
- [ ] Redis изолирован в сети, не опубликован в интернет, настроен мониторинг
      памяти/доступности
- [ ] Задан `JWT_SECRET` (Base64, ≥ 256 бит), не хранится в репозитории
- [ ] Задан `APP_STORAGE_UPLOAD_DIR` и примонтирован постоянный volume
- [ ] Проверено, что Flyway применяет `V1`–`V8` на пустой БД и Hibernate
      `validate` проходит; перед деплоем с существующими данными проверена
      история `flyway_schema_history` и сделан бэкап
- [ ] CORS origins вынесены из кода под production-домен
- [ ] HTTPS терминируется на reverse proxy / ingress
- [ ] Настроены лимиты multipart и прокси (≥ 100 MB или меньше)
- [ ] Health-check настроен на `/actuator/health` (Docker `HEALTHCHECK` или
      внешний мониторинг)
- [ ] Подключён реальный `PaymentGateway` для prod (до этого платежи
      возвращают `502` через `UnconfiguredPaymentGateway`)
- [ ] Бэкапы PostgreSQL
- [ ] Секреты платёжных провайдеров (когда появятся) — только через секреты
- [ ] Проверено, что образ запускается с `SPRING_PROFILES_ACTIVE=prod`

## 9. Известные проблемы развёртывания

| Код | Проблема | Влияние |
|---|---|---|
| DEP9 | CORS захардкожен | Production-домен нужно добавить в конфигурацию (требует решения) |
| DEP10 | Изображения на локальной ФС | Для персистентности/масштабирования нужен внешний volume или object storage |
| DEP11 | Нет реального платёжного провайдера в prod | `UnconfiguredPaymentGateway` намеренно возвращает `502` на платёжные операции |

## 10. Матрица статусов

| Возможность | Статус |
|---|---|
| Профили dev/prod | Implemented |
| Переменные окружения | Implemented |
| Multi-stage Dockerfile | Implemented (non-root, volume, healthcheck) |
| GitHub Actions CI | Implemented (Testcontainers PostgreSQL/Redis) |
| Docker Compose (PostgreSQL + Redis) | Implemented |
| Redis-кэширование каталога | Implemented |
| Flyway-миграции | Implemented (`V1`–`V8`, `ddl-auto: validate` во всех профилях) |
| Health-check / Actuator | Implemented (`/actuator/health`) |
| Конфигурируемый CORS | Not Implemented |

## 11. Связанные документы

- [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) — стек и состояние.
- [SECURITY.md](SECURITY.md) — JWT, CORS, безопасность.
- [DATABASE.md](DATABASE.md) — миграции и схема.
- [TESTING.md](TESTING.md) — тесты и CI.
- [redis-caching.md](redis-caching.md) — Redis-кэш, ключи, TTL, инвалидация.
