# Mens Clothing Store — backend интернет-магазина мужской одежды

Модульный монолит на **Java 21 / Spring Boot 4.1.2** для магазина мужской
одежды (classic / smart casual / understated premium).

Проект находится на стадии **MVP**: работают аутентификация, публичный и
административный каталог, корзина, склад с резервациями и аналитика. Заказы,
оплата, доставка и возвраты пока существуют только на уровне моделей/DTO и
**не реализованы как API**. Подробное разделение на Implemented / Partially
Implemented / Planned / Not Implemented — в документации.

> Вся техническая документация — в каталоге [`docs/`](docs/). Она составлена по
> фактическому коду репозитория; при расхождении кода и Markdown приоритет у кода.

## Стек

| Компонент | Версия / примечание |
|---|---|
| Java | 21 |
| Spring Boot | 4.1.2 |
| Spring MVC, Spring Data JPA / Hibernate, Spring Security | starter-зависимости |
| PostgreSQL | основная БД |
| Flyway | миграции схемы (`V1`–`V8`), Hibernate `ddl-auto: validate` во всех профилях |
| Spring Boot Actuator | `/actuator/health` для Docker healthcheck |
| Redis + Spring Cache | кэширование публичного каталога (Lettuce, JSON) |
| JJWT | 0.12.6 |
| Lombok | optional |
| Maven Wrapper | `mvnw` / `mvnw.cmd` |
| Тесты | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers |
| Docker Compose | PostgreSQL + Redis для локальной разработки |

Не подключены: springdoc/OpenAPI, message broker, платёжные/доставочные
интеграции.

## Быстрый старт

1. Запустите PostgreSQL и Redis локально:

   ```powershell
   Copy-Item .env.example .env   # замените пароли/секреты в .env
   docker compose up -d --wait
   ```

   Если порт PostgreSQL `5432` занят, укажите свободный `DEV_DB_PORT` в `.env`
   и для приложения. Redis опубликован только на `127.0.0.1`.

2. Подготовьте переменные окружения (`DEV_DB_*`, `REDIS_*`, `JWT_SECRET`,
   `SPRING_PROFILES_ACTIVE=dev`) в shell/IDE. `docker compose` читает `.env`
   для подстановки, но Spring Boot `.env` автоматически не загружает.
   Секреты не храните в репозитории.
3. Запустите приложение:

```powershell
.\mvnw.cmd spring-boot:run
```

При старте Flyway автоматически применит миграции `src/main/resources/db/migration`,
после чего Hibernate проверит схему (`ddl-auto: validate`). Приложение слушает
порт `8080`. Каталог загрузок по умолчанию — `./uploads` (в `dev`). Подробнее о
кэше, TTL и инвалидации — в [redis-caching.md](docs/redis-caching.md).

### Тесты

```powershell
# Полный прогон: unit + integration (Testcontainers PostgreSQL/Redis), нужен Docker
.\mvnw.cmd verify

# Только Flyway-миграции + Hibernate validate на чистой PostgreSQL
.\mvnw.cmd test "-Dtest=FlywayMigrationIntegrationTest"

# Только Redis-интеграция
.\mvnw.cmd test "-Dtest=CatalogRedisCacheIntegrationTest"

# Только unit-тесты Redis-компонентов
.\mvnw.cmd test "-Dtest=CatalogCacheKeyTest,CatalogCacheReaderTest,CatalogCacheInvalidatorTest,CatalogCacheEventListenerTest,LoggingCacheErrorHandlerTest"
```

Тестовый профиль `test` сам поднимает PostgreSQL и Redis через Testcontainers
(`TestContainersConfiguration`) и не использует production-сервисы.

Подробности о тестах, CI и окружении — в
[TESTING.md](docs/TESTING.md),
[redis-caching.md](docs/redis-caching.md) и
[DEPLOYMENT_AND_CONFIGURATION.md](docs/DEPLOYMENT_AND_CONFIGURATION.md).

## Текущее состояние (кратко)

| Область | Статус |
|---|---|
| Регистрация, вход, JWT, refresh-ротация, logout | Implemented |
| Публичный каталог, карточка товара | Implemented |
| Корзина | Implemented |
| Админ-каталог: товары, варианты, изображения, словари (создание) | Implemented |
| Склад: остатки, движения, резервы, scheduler | Implemented |
| Аналитика | Implemented (SALES/PROFIT, REVENUE/GROSS_PROFIT) |
| Заказы / checkout | Implemented (API, истечение неоплаченных заказов) |
| Платежи / возвраты | Implemented (fake gateway в dev/test; в prod — fail-closed placeholder до подключения провайдера) |
| Доставка | Partially Implemented (snapshot в заказе; API доставки/трекинга нет) |
| Возвраты (`return_requests`) | Partially Implemented (entity/таблица; API нет) |
| Redis-кэширование каталога, Docker Compose | Implemented (fallback в БД при ошибках Redis) |
| Flyway-миграции (`V1`–`V8`), Hibernate `validate` | Implemented |
| OpenAPI | Not Implemented |

Исторический снимок дефектов и актуальное примечание — в
[BACKEND_READINESS_REPORT.md](docs/BACKEND_READINESS_REPORT.md); текущие
контракты и ограничения — в [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md),
[checkout-payment.md](docs/checkout-payment.md) и [TESTING.md](docs/TESTING.md).

## Документация

### Новые документы

| Документ | Содержание |
|---|---|
| [PROJECT_OVERVIEW.md](docs/PROJECT_OVERVIEW.md) | Назначение проекта, стек, состояние модулей, карта документации |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | Модульный монолит, слои, зависимости модулей, Mermaid-диаграммы |
| [SECURITY.md](docs/SECURITY.md) | Аутентификация, JWT, refresh-токены, URL-правила, CORS, риски |
| [DATABASE.md](docs/DATABASE.md) | ER-диаграмма, таблицы, ограничения, индексы, блокировки, миграции |
| [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) | Все 35 HTTP mappings, доступ, DTO, ошибки, расхождения |
| [BUSINESS_FLOWS.md](docs/BUSINESS_FLOWS.md) | Ключевые сценарии и sequence-диаграммы |
| [INVENTORY_AND_ORDER_LIFECYCLE.md](docs/INVENTORY_AND_ORDER_LIFECYCLE.md) | Инварианты остатков, резервы, lifecycle заказа |
| [PAYMENT_AND_REFUNDS.md](docs/PAYMENT_AND_REFUNDS.md) | Модель платежей/возвратов и планируемый поток |
| [DEPLOYMENT_AND_CONFIGURATION.md](docs/DEPLOYMENT_AND_CONFIGURATION.md) | Профили, env, Docker, CI, production-чек-лист |
| [TESTING.md](docs/TESTING.md) | Состав тестов, Testcontainers, пробелы, рекомендации |
| [redis-caching.md](docs/redis-caching.md) | Redis-инфраструктура, ключи, TTL, инвалидация, тесты |
| [ROADMAP.md](docs/ROADMAP.md) | 4 этапа развития, кандидаты в сервисы, анализ Redis |

### Существующие документы

| Документ | Содержание |
|---|---|
| [API_CONTRACT.md](docs/API_CONTRACT.md) | Детальный контракт API с примерами запросов/ответов |
| [AUTHENTICATION_GUIDE.md](docs/AUTHENTICATION_GUIDE.md) | Практический гайд по auth/JWT/refresh |
| [FRONTEND_INTEGRATION_GUIDE.md](docs/FRONTEND_INTEGRATION_GUIDE.md) | Ограничения интеграции для frontend |
| [USER_FLOWS.md](docs/USER_FLOWS.md) | 15 пользовательских сценариев |
| [BACKEND_READINESS_REPORT.md](docs/BACKEND_READINESS_REPORT.md) | Отчёт о готовности backend и дефектах |

## Структура проекта

```text
src/main/java/com/example/mens_clothing_store/
├── analytics/     # топ товаров и финансовая аналитика
├── cart/          # корзина
├── catalog/       # товары, цвета, варианты, изображения, категории/размеры, cache
├── common/        # config, cache, security, exception, response, validation
├── delivery/      # модель/enum (API отсутствует)
├── inventory/     # остатки, движения, резервы, scheduler
├── loyalty/       # пустой каталог (Not Implemented)
├── order/         # модель/enum/DTO (API отсутствует)
├── payment/       # модель/enum (API отсутствует)
├── promotion/     # пустой каталог (Not Implemented)
└── user/          # пользователи, аутентификация, refresh-токены
```

Документация не изменяет Java-код и бизнес-логику; исходники и тесты —
источник истины для контрактов и статусов.
