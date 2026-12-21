# Deployment and Configuration — L'ESSENCE backend

> Профили Spring, переменные окружения, локальный запуск, Dockerfile, CI и
> production-чек-лист. Секреты и значения переменных не приводятся — только
> имена и назначение.

## 1. Требования к окружению

| Компонент | Версия / примечание |
|---|---|
| JDK | 21 |
| Maven | через Maven Wrapper (`mvnw` / `mvnw.cmd`) |
| PostgreSQL | доступная БД; схема создаётся в dev через Hibernate |
| ОС | любая с JDK 21 (в репозитории есть `mvnw` и `mvnw.cmd`) |
| Сеть | порт приложения по умолчанию 8080 |

## 2. Конфигурационные файлы

| Файл | Отслеживается Git | Назначение |
|---|---|---|
| `src/main/resources/application.yml` | да | Общие настройки: активный профиль `dev`, JWT, refresh |
| `src/main/resources/application-dev.yml` | **нет** (в `.gitignore`) | Локальная БД, `ddl-auto: update`, upload-dir, multipart |
| `src/main/resources/application-prod.yml` | да | Prod-БД, `ddl-auto: validate`, `spring.flyway.enabled=true` |
| `.github/workflows/ci.yml` | да | CI: сборка и тесты |
| `Dockerfile` | да | Multi-stage образ |

### 2.1 `application.yml`

```yaml
spring:
  profiles:
    active: dev

security:
  jwt:
    secret: ${JWT_SECRET:}
    expiration: ${JWT_EXPIRATION:PT15M}
  refresh-token:
    expiration: ${REFRESH_TOKEN_EXPIRATION:P30D}
    rotation-grace-period: ${REFRESH_ROTATION_GRACE:PT5S}
```

### 2.2 `application-dev.yml` (не в Git)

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
      ddl-auto: update
    show-sql: true
    properties:
      hibernate:
        format_sql: true
    database: postgresql
    database-platform: org.hibernate.dialect.PostgreSQLDialect
```

> Файл игнорируется `.gitignore` (`*application-dev.yml`). В свежем клоне его
> нужно создать вручную или задать свойства через переменные окружения.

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
```

Особенности prod-профиля:
- `ddl-auto: validate` — Hibernate только проверяет схему.
- `spring.flyway.enabled=true`, но **зависимость Flyway закомментирована** в
  `pom.xml` → Flyway не выполняет миграции, а миграций для большинства таблиц
  нет.
- `app.storage.upload-dir` не задан в `application-prod.yml`, хотя
  `ImageStorageService` требует `@Value("${app.storage.upload-dir}")` без
  значения по умолчанию. Без переменной `APP_STORAGE_UPLOAD_DIR` контекст в
  prod-профиле не стартует.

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
| `APP_STORAGE_UPLOAD_DIR` | prod (и любой не-dev) | Каталог загрузок | да (из-за отсутствия дефолта) | — (в dev `./uploads`) |

> Никакие значения секретов в документацию не включены. Для локального запуска
> создайте собственный ключ и БД.

## 4. Профили: сравнение

| Параметр | `dev` | `prod` |
|---|---|---|
| Активен по умолчанию | да (`spring.profiles.active: dev`) | нет, задаётся `SPRING_PROFILES_ACTIVE=prod` |
| `ddl-auto` | `update` | `validate` |
| `show-sql` | `true` | `false` |
| Multipart | 10 MB / 100 MB | не задано (дефолты Spring Boot) |
| Upload-dir | `./uploads` | не задано → нужна env |
| Flyway | не настроен | `enabled: true`, но зависимости нет |
| Security | одинаково | одинаково |

> В `Dockerfile` профиль **не задаётся**. Контейнер без `SPRING_PROFILES_ACTIVE`
> стартует в профиле `dev` (из `application.yml`) и пытается использовать
> `DEV_DB_*` и `ddl-auto: update`. Для production-образа нужно явно задать
> `SPRING_PROFILES_ACTIVE=prod`.

## 5. Локальный запуск

1. Создайте PostgreSQL-базу.
2. Создайте `src/main/resources/application-dev.yml` (по образцу §2.2) или
   задайте переменные окружения `DEV_DB_*`.
3. Задайте `JWT_SECRET` — Base64-строка, декодирующаяся в ≥ 32 байта.
   Пример генерации (в PowerShell, без вывода значения в документацию):
   ```powershell
   [Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Max 256 }))
   ```
4. Запуск:
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
5. Приложение слушает порт `8080` (Spring Boot default).
6. Каталог загрузок `./uploads` создаётся автоматически при старте
   `ImageStorageService`.

### Запуск тестов

```powershell
# Офлайн, без contextLoads (не требует PostgreSQL)
.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"
```

`contextLoads` (`MensClothingStoreApplicationTests`) — полноценный
`@SpringBootTest`, требующий PostgreSQL и `JWT_SECRET`. В CI он запускается
в составе `verify` (см. §7).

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
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Фактические особенности и пробелы:

| # | Замечание |
|---|---|
| DF1 | Тесты в образе не запускаются (`-DskipTests`) |
| DF2 | Нет `USER` — контейнер работает от root |
| DF3 | Нет `HEALTHCHECK` |
| DF4 | `SPRING_PROFILES_ACTIVE` не задан → по умолчанию `dev` |
| DF5 | Нет тома для `/app/uploads` (изображения теряются при пересоздании контейнера) |
| DF6 | Нет `.dockerignore` (в `target/` может попасть лишнее) |
| DF7 | `ddl-auto: update` в dev-профиле внутри контейнера небезопасен для production |
| DF8 | Нет `docker-compose.yml` — PostgreSQL и приложение не поднимаются одной командой |

Рекомендуемые доработки: задать `ENV SPRING_PROFILES_ACTIVE=prod`,
`ENV APP_STORAGE_UPLOAD_DIR=/app/uploads`, создать non-root пользователя,
добавить volume, healthcheck, `.dockerignore` и `docker-compose.yml` для
локальной разработки.

## 7. CI

`.github/workflows/ci.yml`:

- Триггеры: `push` в `main` и `"**"` (фактически все ветки), `pull_request` в `main`.
- Permissions: `contents: read`.
- Concurrency: `backend-ci-${{ github.ref }}`, `cancel-in-progress: true`.
- Шаги:
  1. `actions/checkout@v6`;
  2. `actions/setup-java@v6` (Temurin 21, cache maven);
  3. `chmod +x mvnw`;
  4. `./mvnw --batch-mode --no-transfer-progress verify`.

### Подтверждённый разрыв CI

- CI запускает `verify`, который включает `MensClothingStoreApplicationTests.contextLoads`.
- `contextLoads` — `@SpringBootTest`, требующий PostgreSQL и `JWT_SECRET`.
- В `ci.yml` **нет** сервиса PostgreSQL и **нет** переменных окружения.
- `application-dev.yml` не в Git (`.gitignore`), поэтому в CI активный профиль
  `dev` не имеет настроек datasource.
- Следовательно, без дополнительной настройки CI-шаг, скорее всего, падает на
  `contextLoads`, а не на остальных 130 тестах.

Рекомендации:
- добавить в CI сервис `postgres` и `env` (`JWT_SECRET`, `DEV_DB_*`), либо
- вынести `contextLoads` в отдельный профиль/тег и исключать его в unit-CI, либо
  использовать Testcontainers (сейчас их нет).

## 8. Production-чек-лист

- [ ] `SPRING_PROFILES_ACTIVE=prod`
- [ ] Заданы `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`
- [ ] Задан `JWT_SECRET` (Base64, ≥ 256 бит), не хранится в репозитории
- [ ] Задан `APP_STORAGE_UPLOAD_DIR` и примонтирован постоянный volume
- [ ] Схема БД создана/мигрирована вручную или после включения Flyway
- [ ] Решён вопрос с Flyway: включить зависимость и написать миграции **или**
      убрать `spring.flyway.enabled` и управлять схемой отдельно
- [ ] CORS origins вынесены из кода под production-домен
- [ ] HTTPS терминируется на reverse proxy / ingress
- [ ] Настроены лимиты multipart и прокси (≥ 100 MB или меньше)
- [ ] Health-check/actuator (сейчас отсутствует) — добавить или настроить внешний
- [ ] Бэкапы PostgreSQL
- [ ] Секреты платёжных провайдеров (когда появятся) — только через секреты
- [ ] Проверено, что `Dockerfile` не запускает образ в `dev`-профиле

## 9. Известные проблемы развёртывания

| Код | Проблема | Влияние |
|---|---|---|
| DEP1 | `application-dev.yml` в `.gitignore` | Свежий клон/CI не имеет dev-конфигурации |
| DEP2 | CI `verify` требует БД и env, но не предоставляет их | Красный CI на `contextLoads` |
| DEP3 | Flyway включён в prod-конфиге, но зависимости нет | Схема не мигрируется |
| DEP4 | Нет миграций для большинства таблиц | Prod `validate` не пройдёт на пустой БД |
| DEP5 | `APP_STORAGE_UPLOAD_DIR` не задан в prod-профиле | Контекст не стартует без env |
| DEP6 | Dockerfile не задаёт prod-профиль | Контейнер работает как dev |
| DEP7 | Нет Docker Compose | Сложнее локальный старт |
| DEP8 | Нет health-check | Нет автоматического контроля живости |
| DEP9 | CORS захардкожен | Production-домен заблокирован |
| DEP10 | Изображения на локальной ФС | Нет масштабирования/персистентности без volume |

## 10. Матрица статусов

| Возможность | Статус |
|---|---|
| Профили dev/prod | Implemented |
| Переменные окружения | Implemented |
| Multi-stage Dockerfile | Implemented (с пробелами) |
| GitHub Actions CI | Partially Implemented (без БД/env) |
| Docker Compose | Not Implemented |
| Flyway-миграции | Not Implemented (зависимости закомментированы) |
| Health-check / Actuator | Not Implemented |
| Конфигурируемый CORS | Not Implemented |

## 11. Связанные документы

- [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) — стек и состояние.
- [SECURITY.md](SECURITY.md) — JWT, CORS, безопасность.
- [DATABASE.md](DATABASE.md) — миграции и схема.
- [TESTING.md](TESTING.md) — тесты и CI.
