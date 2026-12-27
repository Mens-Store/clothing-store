# Project Overview — Mens Clothing Store backend

> Точка входа в техническую документацию проекта. Документ описывает назначение
> продукта, подтверждённый стек, текущее состояние модулей и карту документации.
> Все сведения сверены с кодом в репозитории `mens-clothing-store`.

## 1. Что это за проект

**Mens Clothing Store** — backend интернет-магазина мужской одежды.

Репозиторий и Maven-артефакт: `mens-clothing-store`
(`com.example:mens-clothing-store:0.0.1-SNAPSHOT`).

Текущая стадия — **MVP**. Backend реализован как **модульный монолит** на
Spring Boot: бизнес-логика сгруппирована по предметным модулям, а не по
техническим слоям. Микросервисы, message broker и внешние интеграции
оплаты/доставки в рабочем коде отсутствуют. Redis используется только как
вспомогательный кэш публичного каталога (см. [redis-caching.md](redis-caching.md)).

## 2. Бизнес-контекст

Магазин продаёт мужскую одежду с вариантами товара (цвет + размер). Ключевые
сущности предметной области:

- **Product** — товар с категорией, базовой ценой и набором цветов.
- **ProductColor** — цвет конкретного товара.
- **ProductVariant** — SKU, определяемый комбинацией `ProductColor` + `Size`.
- **InventoryBalance** — остаток, резерв и доступное количество по варианту.
- **Cart / CartItem** — корзина пользователя.
- **Order / OrderItem** — заказ и позиции с purchase-time snapshot.
- **Payment** — платёж по заказу.
- **Delivery** — доставка по заказу.
- **ReturnRequest / ReturnItem** — возврат.

Часть этих сущностей пока существует только на уровне модели и DTO, без
рабочего API. Это намеренно разделено в документации на
**Implemented / Partially Implemented / Planned / Not Implemented**.

## 3. Подтверждённый технологический стек

| Технология | Версия / статус | Подтверждение |
|---|---|---|
| Java | 21 | `pom.xml` (`java.version=21`), CI JDK 21 |
| Spring Boot | 4.1.2 | `pom.xml` parent |
| Spring MVC | starter `spring-boot-starter-webmvc` | `pom.xml` |
| Spring Data JPA / Hibernate | starter `spring-boot-starter-data-jpa` | `pom.xml` |
| Spring Cache + Redis | starters `spring-boot-starter-cache`, `spring-boot-starter-data-redis` | `pom.xml`, `common/cache` |
| Spring Security | starter `spring-boot-starter-security` | `pom.xml` |
| Bean Validation | starter `spring-boot-starter-validation` | `pom.xml` |
| PostgreSQL | runtime driver `org.postgresql:postgresql` | `pom.xml` |
| Flyway | `spring-boot-starter-flyway`, `flyway-database-postgresql`; миграции `V1`–`V8`, `ddl-auto: validate` во всех профилях | `pom.xml`, `src/main/resources/db/migration`, `application.yml` |
| Spring Boot Actuator | `spring-boot-starter-actuator`; `/actuator/health` открыт для healthcheck | `pom.xml`, `SecurityConfiguration` |
| JJWT | 0.12.6 (`jjwt-api`, `jjwt-impl`, `jjwt-jackson`) | `pom.xml` |
| Lombok | optional | `pom.xml` |
| Maven Wrapper | `mvnw` / `mvnw.cmd` | корень репозитория |
| JUnit 5 / Mockito / AssertJ / MockMvc | test starters | `pom.xml`, `src/test` |
| Testcontainers | PostgreSQL + Redis (`testcontainers-postgresql`, `testcontainers-redis`) | `pom.xml`, `TestContainersConfiguration` |
| Docker | multi-stage `Dockerfile`, `docker-compose.yml` (PostgreSQL + Redis) | корень репозитория |
| GitHub Actions | Backend CI | `.github/workflows/ci.yml` |

### Чего в проекте нет (важно не приписывать)

| Технология | Фактический статус |
|---|---|
| Redis | подключён для кэширования публичного каталога и категорий |
| Testcontainers | подключён для интеграционных тестов PostgreSQL + Redis |
| springdoc / OpenAPI / Swagger UI | отсутствует |
| Docker Compose | `docker-compose.yml` с PostgreSQL и Redis |
| Message broker (Kafka/RabbitMQ) | отсутствует |
| Внешние платёжные/доставочные SDK | отсутствуют |
| MapStruct | отсутствует; маппинг ручной |

## 4. Текущее состояние по модулям

| Модуль | Статус | Что реально работает |
|---|---|---|
| `user` / auth | Implemented | Регистрация, логин, refresh с ротацией, logout, JWT, BCrypt |
| `catalog` (публичный) | Implemented | Список товаров с фильтрами и детальная карточка |
| `catalog` (админ) | Implemented | CRUD товаров (create/read/update/delete), варианты, создание категорий/цветов/размеров |
| `cart` | Implemented | Получение корзины, добавление/изменение/удаление позиций |
| `inventory` | Implemented | Остатки, receipt/write-off/adjustment, threshold, движения, резервации, scheduler |
| `analytics` | Implemented | Top products (SALES/PROFIT), financial metric (REVENUE/GROSS_PROFIT) |
| `order` | Implemented | Checkout, заказы пользователя, админские статусы, истечение неоплаченных заказов |
| `payment` | Implemented | Payment/refund flow, идемпотентность, reconciliation PENDING-возвратов; fake gateway в dev/test, fail-closed placeholder в prod |
| `returns` | Partially Implemented | Только entity/enum; API отсутствует |
| `loyalty` | Not Implemented | Пустые каталоги `dto/model/repository/service` |
| `promotion` | Not Implemented | Пустые каталоги `model/repository/service` |
| `user profile/addresses` | Partially Implemented | Entity/DTO есть, API профиля/адресов нет; `firstName/lastName` сохраняются в `user_profiles` при регистрации |

### Подтверждённые количественные факты

- **12 REST-контроллеров** (плюс dev-контроллер симуляции платежей).
- **35 HTTP mappings** (подробная таблица — в [API_DOCUMENTATION.md](API_DOCUMENTATION.md)).
- **355 автоматических тестов** в 50 классах проходят командой
  `.\mvnw.cmd verify` (включая Testcontainers PostgreSQL/Redis, Flyway V1–V8,
  inventory/checkout/payment/refund и fallback при недоступности Redis).

## 5. Карта документации

| Документ | Назначение |
|---|---|
| [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) | Назначение, стек, состояние модулей (этот файл) |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Архитектура, слои, зависимости модулей, Mermaid-диаграммы |
| [SECURITY.md](SECURITY.md) | Аутентификация, JWT, refresh, правила доступа, риски |
| [DATABASE.md](DATABASE.md) | Схема БД, ER-диаграмма, таблицы, ограничения, индексы |
| [API_DOCUMENTATION.md](API_DOCUMENTATION.md) | Справочник всех 35 endpoints, коды, ошибки, пагинация |
| [BUSINESS_FLOWS.md](BUSINESS_FLOWS.md) | Пользовательские и административные сценарии, sequence-диаграммы |
| [INVENTORY_AND_ORDER_LIFECYCLE.md](INVENTORY_AND_ORDER_LIFECYCLE.md) | Остатки, резервы, жизненный цикл заказа |
| [PAYMENT_AND_REFUNDS.md](PAYMENT_AND_REFUNDS.md) | Модель платежей и возвратов, план интеграции |
| [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md) | Профили, env-переменные, Docker, CI, чек-лист |
| [TESTING.md](TESTING.md) | Тестовый стек, Testcontainers, покрытие, команды |
| [redis-caching.md](redis-caching.md) | Redis-кэш, ключи, TTL, инвалидация, тесты |
| [ROADMAP.md](ROADMAP.md) | Этапы развития, кандидаты на сервисы, Redis |
| [API_CONTRACT.md](API_CONTRACT.md) | Детальный контракт API (существующий документ) |
| [AUTHENTICATION_GUIDE.md](AUTHENTICATION_GUIDE.md) | Подробный гайд по auth (существующий документ) |
| [FRONTEND_INTEGRATION_GUIDE.md](FRONTEND_INTEGRATION_GUIDE.md) | Гайд для frontend (существующий документ) |
| [USER_FLOWS.md](USER_FLOWS.md) | 15 пользовательских сценариев (существующий документ) |
| [BACKEND_READINESS_REPORT.md](BACKEND_READINESS_REPORT.md) | Отчёт о готовности и дефектах (существующий документ) |

## 6. Как читать статусы

Во всей документации используются четыре явных статуса:

- **Implemented** — есть рабочий код и доступ через HTTP API.
- **Partially Implemented** — есть часть слоя (например, entity/DTO), но
  сценарий нельзя выполнить end-to-end.
- **Planned** — описано как намерение, кода нет.
- **Not Implemented** — отсутствует и не заявлено как текущая возможность.

Статус всегда относится к конкретному сценарию, а не к «проекту в целом».

## 7. Быстрый старт

Краткая версия; полная — в [DEPLOYMENT_AND_CONFIGURATION.md](DEPLOYMENT_AND_CONFIGURATION.md)
и корневом [README.md](../README.md).

```powershell
# 1. Запустить PostgreSQL и Redis
docker compose up -d --wait

# 2. Задать переменные окружения (имена, без значений)
#    DEV_DB_*, REDIS_*, SPRING_PROFILES_ACTIVE=dev,
#    JWT_SECRET (Base64, >= 256 bit)

# 3. Запустить приложение
.\mvnw.cmd spring-boot:run

# 4. Прогнать все тесты (Testcontainers PostgreSQL + Redis, нужен Docker)
.\mvnw.cmd verify
```

## 8. Важное ограничение документации

Документация описывает **фактическое состояние кода**, а не целевое видение.
Если документ и код расходятся, приоритет имеет код; расхождения перечислены
в [BACKEND_READINESS_REPORT.md](BACKEND_READINESS_REPORT.md) и в разделах
«Известные расхождения» профильных документов.
