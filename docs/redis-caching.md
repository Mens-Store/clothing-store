# Redis-кэширование каталога — Mens Clothing Store backend

> Практическое руководство по Redis-инфраструктуре и кэшированию публичного
> каталога: локальный запуск, конфигурация, ключи, TTL, инвалидация, тесты и
> осознанные ограничения.

## 1. Назначение и принцип работы

Redis используется только как **вспомогательный слой кэширования** готовых
read-моделей (DTO) публичного каталога. Источником истины остаётся PostgreSQL:
цены, остатки, резервации, заказы и checkout всегда читают актуальные данные
из БД.

Схема работы — **cache-aside**:

1. Сервис формирует ключ и обращается к `CacheManager`.
2. При попадании (hit) возвращается DTO из Redis, запрос в БД не выполняется.
3. При промахе (miss) или недоступности Redis данные читаются из PostgreSQL и
   кладутся в кэш с TTL.
4. После успешного commit изменений каталога соответствующие кэши очищаются.

Redis не является обязательным для работы приложения: при ошибке подключения
`CacheErrorHandler` логирует предупреждение и не пробрасывает исключение,
поэтому запрос обслуживается из БД.

## 2. Локальная инфраструктура

В корне репозитория находится `docker-compose.yml` с двумя сервисами:

| Сервис | Образ | Порт на хосте | Volume | Healthcheck |
|---|---|---|---|---|
| `postgres` | `postgres:17-alpine` | `127.0.0.1:${DEV_DB_PORT:-5432}` | `postgres_data:/var/lib/postgresql/data` | `pg_isready` |
| `redis` | `redis:7-alpine` | `127.0.0.1:${REDIS_PORT:-6379}` | `redis_data:/data` | `redis-cli ping` |

Оба сервиса находятся в одной пользовательской сети `backend`. Порты
опубликованы только на loopback-интерфейсе `127.0.0.1`: приложение запускается
на хосте (не в Docker) и подключается к `localhost`. Redis не публикуется
наружу.

Запуск:

```powershell
# при необходимости создайте .env по образцу .env.example
docker compose up -d --wait
docker compose ps
```

Если порт PostgreSQL `5432` уже занят локальной БД, задайте свободный порт,
например `DEV_DB_PORT=5433` в `.env` (и такой же `DEV_DB_PORT` для приложения).

Остановка:

```powershell
docker compose down          # контейнеры и сеть удаляются, данные в volumes сохраняются
docker compose down -v       # дополнительно удаляет volumes с данными (осторожно!)
```

Redis запускается с `appendonly yes` и хранит данные в именованном volume
`redis_data`, поэтому `docker compose down` без `-v` не удаляет данные.
Пароль Redis необязателен: если задан `REDIS_PASSWORD`, compose запускает
`redis-server --requirepass` и healthcheck использует этот пароль.

## 3. Конфигурация приложения

Базовые настройки находятся в `src/main/resources/application.yml`:

```yaml
spring:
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

app:
  cache:
    categories-ttl: ${CACHE_CATEGORIES_TTL:PT1H}
    catalog-ttl: ${CACHE_CATALOG_TTL:PT5M}
```

`src/test/resources/application-test.yml` переопределяет TTL для тестов
(`PT30M` для категорий и `PT10M` для каталога), а подключение к Redis в тестах
поднимается через Testcontainers (`TestContainersConfiguration`).

Профили:

- `dev` (локальный запуск) — использует `DEV_DB_*` и `REDIS_*` из окружения
  (`.env` читает только Docker Compose; приложению передайте те же значения
  через переменные окружения shell/IDE);
- `test` — PostgreSQL и Redis через Testcontainers, без production-сервисов;
- `prod` — использует `DB_*` и `REDIS_*`; пароль и адрес Redis задаются
  инфраструктурой/секретами, TTL можно переопределить через
  `CACHE_CATEGORIES_TTL` и `CACHE_CATALOG_TTL`.

Переменные окружения:

| Переменная | Назначение | По умолчанию |
|---|---|---|
| `REDIS_HOST` | Хост Redis | `localhost` |
| `REDIS_PORT` | Порт Redis | `6379` |
| `REDIS_DATABASE` | Номер БД Redis | `0` |
| `REDIS_PASSWORD` | Пароль Redis (если включён) | пусто |
| `REDIS_TIMEOUT` | Таймаут команд Redis | `2s` |
| `REDIS_CONNECT_TIMEOUT` | Таймаут подключения | `2s` |
| `CACHE_CATEGORIES_TTL` | TTL кэша категорий (ISO-8601 duration) | `PT1H` |
| `CACHE_CATALOG_TTL` | TTL кэша каталога (ISO-8601 duration) | `PT5M` |

## 4. Cache names, ключи, TTL и сериализация

Конфигурация находится в
`common/cache/CacheConfiguration.java`, имена — в `CacheNames`.

| Cache name | Что кэшируется | Ключ | TTL по умолчанию |
|---|---|---|---|
| `categories` | `List<CategoryResponse>` — публичный список категорий | `'all'` (ключ `categories::all`) | `PT1H` |
| `catalogProducts` | `CatalogPage` — страница `CatalogProductResponse` + `totalElements` | строка из `CatalogCacheKey` | `PT5M` |

Ключ каталога формируется `CatalogCacheKey.forCatalog(filter, pageable)` и
учитывает:

- `categoryId`;
- `minPrice` и `maxPrice` (нормализуются через `stripTrailingZeros()`, поэтому
  `100.0` и `100.00` дают один ключ);
- номер и размер страницы (`page`, `size`);
- полную сортировку: свойство, направление, `ignoreCase`, `nullHandling`.

Пример ключа:

```text
catalogProducts::categoryId=3&minPrice=100&maxPrice=200.5&page=2&size=10&sort=price,DESC,false,NATIVE
```

Сериализация настроена явно и отдельно для каждого cache name:

- ключи — `StringRedisSerializer` (UTF-8), читаемые строковые ключи;
- значения — типизированный `JacksonJsonRedisSerializer` с общим `JsonMapper`
  Spring Boot (Jackson 3), без полиморфного `@class` и без Java-сериализации;
- для `categories` тип значения — `List<CategoryResponse>`;
- для `catalogProducts` тип значения — `CatalogPage`;
- Java Time (`Instant`, `LocalDateTime` и т.д.) поддерживается настроенным
  `JsonMapper`;
- кэшируются только DTO, никогда не JPA-сущности и не Hibernate-прокси;
- создание неизвестных cache names отключено
  (`disableCreateOnMissingCache()`), чтобы каждый кэш имел явный тип, TTL и
  сериализатор.

`CatalogPage` — внутренний DTO (`List<CatalogProductResponse> content`,
`long totalElements`). При чтении из кэша он превращается обратно в
`PageImpl` с текущим `Pageable`, поэтому API-контракт `Page` и параметры
сортировки сохраняются, а `PageImpl` не сериализуется.

Совместимость DTO: при добавлении новых полей старые записи читаются с
`null`/дефолтами; при несовместимом изменении структуры DTO кэш нужно очистить
(например, `redis-cli FLUSHDB` в нужной БД или дождаться TTL) и/или изменить
версию ключа. TTL ограничивает время жизни несовместимых записей.

## 5. Что кэшируется и что сознательно не кэшируется

Кэшируются только публичные read-модели:

- `CategoryService.getAllCategories()` — список категорий;
- `CatalogProductService.getAllProducts(filter, pageable)` — страница каталога
  через `CatalogCacheReader`.

Сознательно **не кэшируются**:

- `ProductDetailsResponse` / `ProductSizeResponse` — содержит
  `availableQuantity` и `available`, то есть остатки;
- админские списки и операции (`ProductService.getAllProducts`,
  `ProductVariantService.getAllVariants`, `ProductImageService.getImageResponses`
  и т.д.);
- корзина, пользователи, аутентификация, refresh-токены;
- остатки, резервации, движения склада и аналитика;
- checkout, заказы, платежи, возвраты — checkout читает актуальные цены и
  остатки из БД.

### Почему refresh-токены остаются в PostgreSQL

Refresh-токены — это не кэш, а данные безопасности с требованиями к
надёжности и аудиту. В PostgreSQL они хранятся транзакционно вместе с
ротацией, `@Lock(PESSIMISTIC_WRITE)`, reuse detection, grace-окном и
отзывом семьи токенов. Перенос в Redis как в кэш с TTL/eviction создал бы
риск потери или преждевременного удаления токенов, усложнил бы
согласованность ротации и проверку повторного использования, а также
уменьшил бы durability. Поэтому refresh-токены остаются в PostgreSQL.

## 6. Инвалидация

Инвалидация выполняется после успешного commit транзакции:

1. Сервисы публикуют доменные события:
   - `CatalogChangedEvent` — `ProductService` (create/update/delete),
     `ProductVariantService` (`createVariants`, `createVariant`,
     `updateVariant`), `ProductColorService.changeDefaultVariant`,
     `ProductImageService.createImages`;
   - `CategoryChangedEvent` — `CategoryService.createCategory`.
2. `CatalogCacheEventListener` обрабатывает события через
   `@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)`.
3. `CatalogCacheInvalidator` очищает кэш:
   - `CatalogChangedEvent` → `catalogProducts`;
   - `CategoryChangedEvent` → `categories` и `catalogProducts` (название
     категории входит в `CatalogProductResponse`).

Почему так:

- listener вынесен в отдельный bean, поэтому вызов не зависит от
  self-invocation и Spring-прокси;
- `AFTER_COMMIT` гарантирует, что кэш не будет очищен при откате транзакции;
- `fallbackExecution = true` позволяет обработать событие, если оно
  опубликовано вне транзакции;
- `RedisCacheWriter` настроен на `immediateWrites()`, поэтому очистка
  выполняется синхронно и предсказуемо, без гонки «прочитали старый кэш сразу
  после коммита»;
- очищается весь `catalogProducts`, а не отдельные ключи: вариантов фильтров,
  страниц и сортировок много, а объём MVP-каталога невелик — это проще и
  безопаснее, чем точечно вычислять затронутые ключи.

При ошибке Redis `CatalogCacheInvalidator` логирует предупреждение и не
пробрасывает исключение, чтобы успешный бизнес-коммит не превращался в 500.

## 7. Тестирование

Unit-тесты:

- `CatalogCacheKeyTest` — состав ключа, нормализация цен, разные фильтры,
  пагинация и сортировка;
- `CatalogCacheReaderTest` — маппинг строки DAO, URL изображения и отсутствие
  изображения;
- `CatalogCacheInvalidatorTest` — очистка кэшей, отсутствие кэша, ошибка Redis;
- `CatalogCacheEventListenerTest` — маршрутизация событий в инвалидатор;
- `LoggingCacheErrorHandlerTest` — обработчик ошибок не пробрасывает исключения;
- `CatalogProductServiceTest` / `ProductServiceTest` /
  `CatalogReferenceServiceTest` — ключ кэша, восстановление `Page`, публикация
  событий.

Интеграционный тест `CatalogRedisCacheIntegrationTest` поднимает реальные
PostgreSQL и Redis через Testcontainers (`@ServiceConnection`) и проверяет:

- cache miss → запрос в БД, затем cache hit без запроса в БД;
- разные ключи для фильтров, пагинации, сортировки и нормализацию цен;
- разные TTL для `categories` и `catalogProducts`;
- инвалидацию при создании категории, create/update/delete товара,
  изменении варианта и смене default-варианта;
- типизированную JSON-сериализацию без `@class` и поддержку Java Time.

Тесты изолированы: перед каждым тестом кэши очищаются, тестовые данные
создаются с уникальными именами/slug/SKU, production Redis не используется.
Test-профиль автоматически поднимает контейнеры Redis и PostgreSQL через
`TestContainersConfiguration`.

Команды:

```powershell
# Все тесты, включая интеграционные (нужен запущенный Docker)
.\mvnw.cmd verify

# Только Redis-интеграция
.\mvnw.cmd test "-Dtest=CatalogRedisCacheIntegrationTest"

# Только unit-тесты Redis-компонентов
.\mvnw.cmd test "-Dtest=CatalogCacheKeyTest,CatalogCacheReaderTest,CatalogCacheInvalidatorTest,CatalogCacheEventListenerTest,LoggingCacheErrorHandlerTest"
```

CI (`.github/workflows/ci.yml`) выполняет `./mvnw --batch-mode
--no-transfer-progress verify` на `ubuntu-latest`, где Docker доступен для
Testcontainers; тесты не отключаются.

## 8. Эксплуатационные заметки

- При недоступности Redis приложение продолжает обслуживать каталог из БД;
  запросы могут добавить задержку до `REDIS_CONNECT_TIMEOUT`/`REDIS_TIMEOUT`.
- Следите за потреблением памяти Redis: TTL ограничивает жизнь записей, но
  количество уникальных фильтров/страниц может расти.
- Для production задайте `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` и при
  необходимости TTL через окружение; не используйте публичный Redis без
  аутентификации и сетевой изоляции.
- `docker-compose.yml` предназначен для локальной разработки и не запускает
  само приложение.
