# L'ESSENCE — backend интернет-магазина мужской одежды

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
| JJWT | 0.12.6 |
| Lombok | optional |
| Maven Wrapper | `mvnw` / `mvnw.cmd` |
| Тесты | JUnit 5, Mockito, AssertJ, MockMvc |

Не подключены: Redis, Flyway (зависимости закомментированы), Testcontainers,
springdoc/OpenAPI, Docker Compose, message broker, платёжные/доставочные
интеграции.

## Быстрый старт

1. Подготовьте PostgreSQL и переменные окружения (`DEV_DB_*`, `JWT_SECRET`).
   Секреты не храните в репозитории.
2. Для профиля `dev` создайте локальный `src/main/resources/application-dev.yml`
   (файл в `.gitignore`) или задайте переменные окружения.
3. Запустите приложение:

```powershell
.\mvnw.cmd spring-boot:run
```

Приложение слушает порт `8080`. Каталог загрузок по умолчанию — `./uploads`
(в `dev`).

### Тесты

```powershell
# Офлайн-прогон без contextLoads (не требует PostgreSQL): 130 тестов, 13 классов
.\mvnw.cmd -o test "-Dtest=!MensClothingStoreApplicationTests"

# Полный прогон (contextLoads требует PostgreSQL и JWT_SECRET)
.\mvnw.cmd test
```

Подробности о тестах, CI и окружении — в
[TESTING.md](docs/TESTING.md) и
[DEPLOYMENT_AND_CONFIGURATION.md](docs/DEPLOYMENT_AND_CONFIGURATION.md).

## Текущее состояние (кратко)

| Область | Статус |
|---|---|
| Регистрация, вход, JWT, refresh-ротация, logout | Implemented |
| Публичный каталог, карточка товара | Implemented |
| Корзина | Implemented |
| Админ-каталог: товары, варианты, изображения, словари (создание) | Implemented |
| Склад: остатки, движения, резервы, scheduler | Partially Implemented (есть критические дефекты) |
| Аналитика | Partially Implemented (зависит от продаж) |
| Заказы / checkout | Partially Implemented (entity/DTO, API нет) |
| Платежи / доставка / возвраты | Partially Implemented (модели/enum, API нет) |
| Redis, Flyway-миграции, OpenAPI, Docker Compose | Not Implemented |

Известные критические дефекты и пробелы зафиксированы в
[BACKEND_READINESS_REPORT.md](docs/BACKEND_READINESS_REPORT.md) и
[API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md).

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
| [TESTING.md](docs/TESTING.md) | Состав тестов, пробелы, рекомендации |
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
├── catalog/       # товары, цвета, варианты, изображения, категории/размеры
├── common/        # config, security, exception, response, validation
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
