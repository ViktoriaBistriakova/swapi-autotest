# SWAPI Autotest

Автотест для REST API [SWAPI](https://swapi.dev/api/), реализованный на Java 17 с использованием Maven, RestAssured, JUnit 5, AssertJ и Jackson.

## Стек

| Технология | Версия |
|---|---|
| Java | 17 |
| Maven | 3.9+ |
| RestAssured | 5.5.0 |
| JUnit 5 | 5.11.4 |
| AssertJ | 3.27.3 |
| Jackson | 2.18.2 |
| SLF4J Simple | 2.0.16 |

## Структура проекта

```text
swapi-autotest/
├── pom.xml
├── README.md
└── src/
    └── test/
        └── java/
            └── com/
                └── example/
                    └── swapi/
                        └── SwapiTest.java
```

## Тестовый сценарий

Все тесты находятся в одном классе `SwapiTest` и выполняются последовательно с помощью `@TestMethodOrder(OrderAnnotation.class)`.

1. **`entityCollectionsAreAvailable`** — `GET /`
   - получение списка корневых коллекций сущностей API;
   - проверка статуса `200` и `Content-Type: application/json`;
   - проверка наличия коллекций `films`, `planets`, `species`, `people`, `starships`, `vehicles`.

2. **`filmCatalogAndFilmDetailsAreAvailable`** — `GET /films/`, `GET /films/{id}`
   - получение списка фильмов;
   - выбор случайного фильма;
   - получение информации по выбранному фильму;
   - проверка, что `title` не пустой, а `characters`, `planets`, `starships` не пустые;
   - проверка, что `url` фильма соответствует запрошенному ресурсу.

3. **`planetCatalogAndFilmPlanetDetailsAreAvailable`** — `GET /planets/`, `GET /planets/{id}`
   - получение полного списка планет (все страницы пагинации `/planets/`);
   - выбор планеты из поля `planets` выбранного фильма;
   - проверка, что выбранная планета присутствует в общем списке планет;
   - получение информации по планете через `GET /planets/{id}`;
   - проверка непустых полей `name`, `climate`, `terrain` и соответствия `url` запрошенному ресурсу;
   - проверка связи `film → planet`.

4. **`speciesListMatchesFilmPlanet`** — `GET /species/`
   - получение полного списка рас (все страницы пагинации `/species/`);
   - поиск видов, у которых `homeworld` совпадает с выбранной планетой выбранного фильма;
   - проверка, что найден хотя бы один вид;
   - проверка связи `planet → species`.

5. **`starshipPilotsArePresentInPeopleList`** — `GET /starships/{id}`, `GET /people/`, `GET /people/{id}`
   - выбор корабля из поля `starships` выбранного фильма;
   - получение информации о корабле через `GET /starships/{id}`;
   - проверка наличия поля `pilots` в JSON-ответе и того, что это массив;
   - выбор корабля с непустым списком пилотов и проверка связи `starship → film`;
   - получение полного списка людей (все страницы пагинации `/people/`);
   - проверка, что все пилоты корабля присутствуют в списке `/people/`;
   - проверка пилота через `GET /people/{id}`: имя не пустое и совпадает с данными из списка, `url` совпадает со ссылкой из `pilots`.

## Особенности реализации

- В `@BeforeAll` задаются `RestAssured.baseURI` и общие спецификации запроса/ответа:
  - `requestSpec` — `baseURI`, `Content-Type: application/json`, фильтры логирования;
  - `responseSpec` — ожидаемый статус `200` и `Content-Type: application/json`.
- Каждый запрос дополнительно проверяет `statusCode(200)` и `contentType(ContentType.JSON)`.
- Списки `/planets/`, `/species/` и `/people/` загружаются полностью по всем страницам пагинации; дополнительно проверяется, что количество загруженных элементов совпадает с полем `count` из ответа API.
- Для позитивного сценария случайный фильм выбирается только среди фильмов, у которых есть корабль и планета, связанная с хотя бы одним видом через `homeworld`. Это исключает нестабильность из-за особенностей данных SWAPI: например, в эпизодах IV и V нет планет, на которые ссылается `homeworld` какого-либо вида.
- Ответы преобразуются в типизированные модели Jackson (`RootResponse`, `PageResponse<T>`, `Film`, `Planet`, `Species`, `Starship`, `Person`).
- Логирование шагов выполняется через SLF4J на уровне `INFO`; ошибки HTTP-запросов, десериализации и падения тестов логируются на уровне `ERROR` вместе со стектрейсом (через `TestWatcher` и `try/catch` в helper-методах).
- Для запросов включены фильтры RestAssured `RequestLoggingFilter` (URI) и `ResponseLoggingFilter` (статус ответа).

## Требования для запуска

- JDK 17 или выше;
- Maven 3.9+;
- доступ к сети по адресу `https://swapi.dev/api/`.

## Запуск тестов

Из корневой директории проекта:

```bash
mvn clean test
```

Запуск только тестового класса:

```bash
mvn -Dtest=SwapiTest test
```

Просмотр отчёта Surefire после запуска:

```text
target/surefire-reports/com.example.swapi.SwapiTest.txt
```
