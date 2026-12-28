package com.example.swapi;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.filter.log.LogDetail;
import io.restassured.filter.log.RequestLoggingFilter;
import io.restassured.filter.log.ResponseLoggingFilter;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestWatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SwapiTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(SwapiTest.class);
    private static final String BASE_URI = "https://swapi.dev/api";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @RegisterExtension
    static final TestWatcher ERROR_LOGGING_WATCHER = new TestWatcher() {
        @Override
        public void testFailed(ExtensionContext context, Throwable cause) {
            LOGGER.error("Test '{}' failed: {}", context.getDisplayName(), cause.getMessage(), cause);
        }
    };

    private static RequestSpecification requestSpec;
    private static ResponseSpecification responseSpec;

    private static List<Species> speciesForSelection;
    private static Film selectedFilm;
    private static int selectedFilmId;
    private static Planet selectedPlanet;
    private static Species selectedSpecies;
    private static Starship selectedStarship;

    @BeforeAll
    static void setUp() {
        RestAssured.baseURI = BASE_URI;

        requestSpec = new RequestSpecBuilder()
                .setBaseUri(BASE_URI)
                .setContentType(ContentType.JSON)
                .addFilter(new RequestLoggingFilter(LogDetail.URI))
                .addFilter(new ResponseLoggingFilter(LogDetail.STATUS))
                .build();

        responseSpec = new ResponseSpecBuilder()
                .expectStatusCode(200)
                .expectContentType(ContentType.JSON)
                .build();

        LOGGER.info("Initialization: baseURI={}", BASE_URI);
    }

    @Test
    @Order(1)
    void entityCollectionsAreAvailable() throws IOException {
        LOGGER.info("Step 1. GET / - checking available entity collections");

        Response response = get("/");
        RootResponse root = read(response, RootResponse.class);

        assertThat(root.films)
                .as("Root resource films must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/films/");
        assertThat(root.planets)
                .as("Root resource planets must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/planets/");
        assertThat(root.species)
                .as("Root resource species must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/species/");
        assertThat(root.people)
                .as("Root resource people must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/people/");
        assertThat(root.starships)
                .as("Root resource starships must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/starships/");
        assertThat(root.vehicles)
                .as("Root resource vehicles must be present")
                .isNotBlank()
                .startsWith(BASE_URI)
                .endsWith("/vehicles/");

        LOGGER.info("Step 1 completed: films={}, planets={}, species={}, people={}, starships={}, vehicles={}",
                root.films, root.planets, root.species, root.people, root.starships, root.vehicles);
    }

    @Test
    @Order(2)
    void filmCatalogAndFilmDetailsAreAvailable() throws IOException {
        LOGGER.info("Step 2. GET /films/ - loading film catalog");

        Response filmsResponse = get("/films/");
        PageResponse<Film> filmPage = parseFilmPage(filmsResponse);

        assertThat(filmPage.results)
                .as("Films list must not be empty")
                .isNotNull()
                .isNotEmpty();
        LOGGER.info("Films found in catalog: {}", filmPage.results.size());

        // Некоторые фильмы (например, эпизоды 4 и 5) не содержат планет, на которые ссылается
        // поле homeworld хотя бы одного вида. Чтобы позитивный сценарий был стабильным,
        // случайный фильм выбирается среди фильмов, для которых такая связь существует.
        LOGGER.info("Step 2. GET /species/ - loading species to choose a film with a linked planet");
        speciesForSelection = fetchAllSpecies();
        Set<String> speciesHomeworlds = speciesForSelection.stream()
                .map(species -> normalizeUrl(species.homeworld))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<Film> eligibleFilms = filmPage.results.stream()
                .filter(film -> film.starships != null && !film.starships.isEmpty())
                .filter(film -> film.planets != null && film.planets.stream()
                        .map(SwapiTest::normalizeUrl)
                        .anyMatch(speciesHomeworlds::contains))
                .toList();

        assertThat(eligibleFilms)
                .as("At least one film with starships and a planet linked to a species must exist")
                .isNotEmpty();

        Film filmFromList = eligibleFilms.get(
                ThreadLocalRandom.current().nextInt(eligibleFilms.size()));
        int filmId = extractId(filmFromList.url);
        String filmPath = "/films/" + filmId + "/";
        LOGGER.info("Step 2. GET {} - fetching randomly selected film '{}'",
                filmPath, filmFromList.title);

        Response filmResponse = get(filmPath);
        Film film = read(filmResponse, Film.class);

        assertThat(film.title)
                .as("Film title must not be blank")
                .isNotBlank();
        assertThat(film.characters)
                .as("Film characters must not be empty")
                .isNotNull()
                .isNotEmpty();
        assertThat(film.planets)
                .as("Film planets must not be empty")
                .isNotNull()
                .isNotEmpty();
        assertThat(film.starships)
                .as("Film starships must not be empty")
                .isNotNull()
                .isNotEmpty();
        assertThat(normalizeUrl(film.url))
                .as("Film url must point to the requested film")
                .isEqualTo(normalizeUrl(BASE_URI + filmPath));

        selectedFilm = film;
        selectedFilmId = filmId;
        LOGGER.info("Step 2 completed: selected film '{}' (id={}), characters={}, planets={}, starships={}",
                film.title, selectedFilmId, film.characters.size(),
                film.planets.size(), film.starships.size());
    }

    @Test
    @Order(3)
    void planetCatalogAndFilmPlanetDetailsAreAvailable() throws IOException {
        assertThat(selectedFilm)
                .as("Film must be selected in step 2")
                .isNotNull();
        assertThat(speciesForSelection)
                .as("Species list must be loaded in step 2")
                .isNotNull()
                .isNotEmpty();

        LOGGER.info("Step 3. GET /planets/ - loading planet catalog");
        List<Planet> allPlanets = fetchAllPlanets();
        assertThat(allPlanets)
                .as("Planets list must not be empty")
                .isNotEmpty();
        LOGGER.info("Planets loaded: {}", allPlanets.size());

        Set<String> speciesHomeworlds = speciesForSelection.stream()
                .map(species -> normalizeUrl(species.homeworld))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // Берём планету именно из поля planets выбранного фильма, но только такую,
        // для которой существует вид с совпадающим homeworld.
        List<String> linkedPlanets = selectedFilm.planets.stream()
                .filter(planetUrl -> speciesHomeworlds.contains(normalizeUrl(planetUrl)))
                .toList();

        assertThat(linkedPlanets)
                .as("Film '%s' must have a planet linked to a species", selectedFilm.title)
                .isNotEmpty();

        String planetUrl = linkedPlanets.get(
                ThreadLocalRandom.current().nextInt(linkedPlanets.size()));
        int planetId = extractId(planetUrl);
        String planetPath = "/planets/" + planetId + "/";

        // Проверяем, что выбранная планета действительно присутствует в общем списке планет.
        assertThat(allPlanets)
                .as("Planet '%s' from film '%s' must be present in /planets/ list",
                        planetUrl, selectedFilm.title)
                .anyMatch(planetFromList -> normalizeUrl(planetFromList.url)
                        .equals(normalizeUrl(planetUrl)));

        LOGGER.info("Step 3. GET {} - checking planet details for film '{}'",
                planetPath, selectedFilm.title);

        Response planetResponse = get(planetPath);
        Planet planet = read(planetResponse, Planet.class);

        assertThat(planet.name)
                .as("Planet name must not be blank")
                .isNotBlank();
        assertThat(planet.climate)
                .as("Planet climate must not be blank")
                .isNotBlank();
        assertThat(planet.terrain)
                .as("Planet terrain must not be blank")
                .isNotBlank();
        assertThat(normalizeUrl(planet.url))
                .as("Planet url must point to the requested planet")
                .isEqualTo(normalizeUrl(BASE_URI + planetPath));

        selectedPlanet = planet;
        LOGGER.info("Step 3 completed: planet '{}' (id={}), climate='{}', terrain='{}'",
                planet.name, planetId, planet.climate, planet.terrain);
    }

    @Test
    @Order(4)
    void speciesListMatchesFilmPlanet() throws IOException {
        assertThat(selectedPlanet)
                .as("Planet must be selected in step 3")
                .isNotNull();
        assertThat(selectedPlanet.url)
                .as("Selected planet must have a non-blank url")
                .isNotBlank();

        LOGGER.info("Step 4. GET /species/ - searching for species whose homeworld matches planet '{}'",
                selectedPlanet.name);

        List<Species> allSpecies = fetchAllSpecies();
        String selectedPlanetUrl = normalizeUrl(selectedPlanet.url);

        List<Species> matchingSpecies = allSpecies.stream()
                .filter(species -> selectedPlanetUrl.equals(normalizeUrl(species.homeworld)))
                .toList();

        assertThat(matchingSpecies)
                .as("At least one species with homeworld = %s must exist", selectedPlanet.url)
                .isNotEmpty();

        selectedSpecies = matchingSpecies.get(
                ThreadLocalRandom.current().nextInt(matchingSpecies.size()));
        assertThat(selectedSpecies.name)
                .as("Species name must not be blank")
                .isNotBlank();
        assertThat(normalizeUrl(selectedSpecies.homeworld))
                .as("Species homeworld must match the selected planet")
                .isEqualTo(selectedPlanetUrl);

        LOGGER.info("Step 4 completed: planet '{}' has matching species={}, selected species '{}' ({})",
                selectedPlanet.name, matchingSpecies.size(), selectedSpecies.name, selectedSpecies.url);
    }

    @Test
    @Order(5)
    void starshipPilotsArePresentInPeopleList() throws IOException {
        assertThat(selectedFilm)
                .as("Film must be selected in step 2")
                .isNotNull();
        assertThat(selectedFilm.starships)
                .as("Film must have a starships list")
                .isNotNull()
                .isNotEmpty();

        List<String> starshipUrls = new ArrayList<>(selectedFilm.starships);
        Collections.shuffle(starshipUrls);

        Starship starshipWithPilots = null;
        int starshipId = -1;

        for (String starshipUrl : starshipUrls) {
            int currentId = extractId(starshipUrl);
            String starshipPath = "/starships/" + currentId + "/";
            LOGGER.info("Step 5. GET {} - checking starship from film '{}'",
                    starshipPath, selectedFilm.title);

            Response starshipResponse = get(starshipPath);
            Starship starship = read(starshipResponse, Starship.class);

            assertThat(starship.name)
                    .as("Starship name must not be blank")
                    .isNotBlank();

            JsonNode json = OBJECT_MAPPER.readTree(starshipResponse.asByteArray());
            assertThat(json.has("pilots"))
                    .as("Field pilots must be present in /starships/%s/ response", currentId)
                    .isTrue();
            assertThat(json.get("pilots").isArray())
                    .as("Field pilots in /starships/%s/ response must be an array", currentId)
                    .isTrue();
            assertThat(starship.pilots)
                    .as("Field pilots must not be null")
                    .isNotNull();

            if (!starship.pilots.isEmpty()) {
                assertThat(normalizeUrl(starship.url))
                        .as("Starship url must point to the requested starship")
                        .isEqualTo(normalizeUrl(BASE_URI + starshipPath));
                assertThat(starship.films)
                        .as("Starship must be linked to the selected film")
                        .isNotNull()
                        .anyMatch(filmUrl -> normalizeUrl(filmUrl).equals(normalizeUrl(selectedFilm.url)));

                starshipWithPilots = starship;
                starshipId = currentId;
                break;
            }

            LOGGER.info("Starship '{}' (id={}) has no pilots, trying the next one",
                    starship.name, currentId);
        }

        assertThat(starshipWithPilots)
                .as("At least one starship of film '%s' must have non-empty pilots",
                        selectedFilm.title)
                .isNotNull();
        assertThat(starshipWithPilots.pilots)
                .as("Selected starship pilots must not be empty")
                .isNotEmpty();

        LOGGER.info("Step 5. GET /people/ - loading people list to find pilots of starship '{}'",
                starshipWithPilots.name);
        List<Person> allPeople = fetchAllPeople();
        assertThat(allPeople)
                .as("People list must not be empty")
                .isNotEmpty();
        LOGGER.info("People loaded: {}", allPeople.size());

        List<String> pilotUrls = starshipWithPilots.pilots.stream()
                .map(SwapiTest::normalizeUrl)
                .toList();
        List<Person> starshipPilots = allPeople.stream()
                .filter(person -> pilotUrls.contains(normalizeUrl(person.url)))
                .toList();

        assertThat(starshipPilots)
                .as("All pilots of starship '%s' must be present in /people/ list",
                        starshipWithPilots.name)
                .hasSameSizeAs(starshipWithPilots.pilots);

        List<String> foundPilotUrls = starshipPilots.stream()
                .map(person -> normalizeUrl(person.url))
                .toList();
        assertThat(foundPilotUrls)
                .as("Pilots found in /people/ list must match starship pilots")
                .containsExactlyInAnyOrderElementsOf(pilotUrls);

        Person listedPilot = starshipPilots.get(
                ThreadLocalRandom.current().nextInt(starshipPilots.size()));
        String pilotUrl = listedPilot.url;
        int pilotId = extractId(pilotUrl);
        String pilotPath = "/people/" + pilotId + "/";
        LOGGER.info("Step 5. GET {} - checking pilot '{}' of starship '{}'",
                pilotPath, listedPilot.name, starshipWithPilots.name);

        Response pilotResponse = get(pilotPath);
        Person pilot = read(pilotResponse, Person.class);

        assertThat(pilot.name)
                .as("Pilot name must not be blank")
                .isNotBlank()
                .isEqualTo(listedPilot.name);
        assertThat(normalizeUrl(pilot.url))
                .as("Pilot url must match the link from field pilots")
                .isEqualTo(normalizeUrl(pilotUrl));

        selectedStarship = starshipWithPilots;
        LOGGER.info("Step 5 completed: starship '{}' (id={}) has pilots={}; pilot '{}' (id={})",
                selectedStarship.name, starshipId, starshipPilots.size(),
                pilot.name, pilotId);
    }

    private static Response get(String path) {
        try {
            return RestAssured.given()
                    .spec(requestSpec)
                    .when()
                    .get(path)
                    .then()
                    .statusCode(200)
                    .contentType(ContentType.JSON)
                    .spec(responseSpec)
                    .extract()
                    .response();
        } catch (RuntimeException | AssertionError e) {
            // Логируем ошибку запроса или валидации ответа и пробрасываем исключение дальше.
            LOGGER.error("GET {} failed: {}", path, e.getMessage(), e);
            throw e;
        }
    }

    private static List<Species> fetchAllSpecies() throws IOException {
        return fetchAllPages("species", SwapiTest::parseSpeciesPage);
    }

    private static List<Planet> fetchAllPlanets() throws IOException {
        return fetchAllPages("planets", SwapiTest::parsePlanetPage);
    }

    private static List<Person> fetchAllPeople() throws IOException {
        return fetchAllPages("people", SwapiTest::parsePersonPage);
    }

    private static <T> List<T> fetchAllPages(String resourceName, PageParser<T> pageParser) throws IOException {
        List<T> allItems = new ArrayList<>();
        String nextPath = "/" + resourceName + "/";
        int pageNumber = 1;
        Integer totalCount = null;

        // Проходим по всем страницам пагинации, пока поле next не станет null.
        while (nextPath != null) {
            LOGGER.info("GET {} - loading {} page {}", nextPath, resourceName, pageNumber);
            Response response = get(nextPath);
            PageResponse<T> page = pageParser.parse(response);

            assertThat(page.results)
                    .as("%s page %s must not be empty", resourceName, pageNumber)
                    .isNotNull()
                    .isNotEmpty();

            totalCount = page.count;
            allItems.addAll(page.results);
            nextPath = toRelativePath(page.next);
            pageNumber++;
        }

        assertThat(allItems)
                .as("Total number of loaded %s items must match API count", resourceName)
                .hasSize(totalCount == null ? 0 : totalCount);

        return allItems;
    }

    private static <T> T read(Response response, Class<T> type) throws IOException {
        try {
            return OBJECT_MAPPER.readValue(response.asByteArray(), type);
        } catch (IOException e) {
            LOGGER.error("Failed to deserialize response into {}: {}",
                    type.getSimpleName(), e.getMessage(), e);
            throw e;
        }
    }

    private static PageResponse<Film> parseFilmPage(Response response) throws IOException {
        return readPage(response, new TypeReference<PageResponse<Film>>() {
        }, "films");
    }

    private static PageResponse<Species> parseSpeciesPage(Response response) throws IOException {
        return readPage(response, new TypeReference<PageResponse<Species>>() {
        }, "species");
    }

    private static PageResponse<Planet> parsePlanetPage(Response response) throws IOException {
        return readPage(response, new TypeReference<PageResponse<Planet>>() {
        }, "planets");
    }

    private static PageResponse<Person> parsePersonPage(Response response) throws IOException {
        return readPage(response, new TypeReference<PageResponse<Person>>() {
        }, "people");
    }

    private static <T> PageResponse<T> readPage(
            Response response,
            TypeReference<PageResponse<T>> typeReference,
            String resourceName
    ) throws IOException {
        try {
            return OBJECT_MAPPER.readValue(response.asByteArray(), typeReference);
        } catch (IOException e) {
            LOGGER.error("Failed to deserialize {} page response: {}",
                    resourceName, e.getMessage(), e);
            throw e;
        }
    }

    @FunctionalInterface
    private interface PageParser<T> {
        PageResponse<T> parse(Response response) throws IOException;
    }

    private static int extractId(String url) {
        assertThat(url).as("Resource URL must not be blank").isNotBlank();

        String withoutQuery = url.trim();
        int queryIndex = withoutQuery.indexOf('?');
        if (queryIndex >= 0) {
            withoutQuery = withoutQuery.substring(0, queryIndex);
        }

        while (withoutQuery.endsWith("/")) {
            withoutQuery = withoutQuery.substring(0, withoutQuery.length() - 1);
        }

        String idPart = withoutQuery.substring(withoutQuery.lastIndexOf('/') + 1);
        return Integer.parseInt(idPart);
    }

    private static String normalizeUrl(String url) {
        if (url == null) {
            return null;
        }

        String normalized = url.trim();
        if (normalized.isEmpty()) {
            return null;
        }

        normalized = normalized.replaceFirst("^http://", "https://");
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized + "/";
    }

    private static String toRelativePath(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }

        String trimmed = url.trim();
        if (trimmed.startsWith("http://swapi.dev/api")) {
            trimmed = "https://" + trimmed.substring("http://".length());
        }

        return trimmed.startsWith(BASE_URI)
                ? trimmed.substring(BASE_URI.length())
                : trimmed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class RootResponse {
        public String people;
        public String planets;
        public String films;
        public String species;
        public String starships;
        public String vehicles;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class PageResponse<T> {
        public int count;
        public String next;
        public String previous;
        public List<T> results;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Film {
        public String title;
        public List<String> characters;
        public List<String> planets;
        public List<String> starships;
        public String url;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Planet {
        public String name;
        public String climate;
        public String terrain;
        public String url;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Species {
        public String name;
        public String homeworld;
        public String url;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Starship {
        public String name;
        public List<String> pilots;
        public List<String> films;
        public String url;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Person {
        public String name;
        public String url;
    }
}
