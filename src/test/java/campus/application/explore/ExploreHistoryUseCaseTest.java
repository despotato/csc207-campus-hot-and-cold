package campus.application.explore;

import campus.domain.explore.Achievement;
import campus.domain.explore.CampusMap;
import campus.domain.explore.Expedition;
import campus.domain.explore.Expedition.HintLevel;
import campus.domain.explore.GeoPoint;
import campus.domain.explore.PlayerRecord;
import campus.domain.explore.TestCampus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ExploreHistoryUseCaseTest {

    private final Clock clock = Clock.fixed(
            Instant.parse("2026-11-25T12:00:00Z"),
            ZoneOffset.UTC);

    private final CampusCatalog campuses = new CampusCatalog() {
        @Override
        public List<String> campusIds() {
            return List.of("test");
        }

        @Override
        public Optional<CampusMap> campus(String id) {
            return "test".equals(id)
                    ? Optional.of(TestCampus.withDaily())
                    : Optional.empty();
        }
    };

    private static class FakeRepository
            implements ExpeditionResultRepository {

        private final boolean fails;

        FakeRepository(boolean fails) {
            this.fails = fails;
        }

        @Override
        public void save(SavedExpedition round) {
        }

        @Override
        public Optional<SavedExpedition> find(UUID id)
                throws IOException {
            if (fails) {
                throw new IOException("Read failed");
            }
            return Optional.empty();
        }

        @Override
        public List<SavedExpedition> all() throws IOException {
            if (fails) {
                throw new IOException("Read failed");
            }
            return List.of();
        }
    }

    private static class StatsOutput
            implements PlayerStatsOutputBoundary {

        private String failure;

        @Override
        public void presentStats(PlayerRecord record) {
        }

        @Override
        public void presentFailure(String message) {
            failure = message;
        }
    }

    private ExploreResponse.Result result() {
        GeoPoint start = new GeoPoint(43.66, -79.39);
        GeoPoint zone = new GeoPoint(43.662, -79.392);
        var route = List.of(start, zone);
        var shortest = List.of(start,
                new GeoPoint(43.661, -79.391), zone);

        return new ExploreResponse.Result(
                true, "Library", "Library", 10, zone, 400, 0.8,
                250, 100, 50, 0, null, 1.5, 900, 420, 336,
                75L, 3, 1, HintLevel.NORMAL,
                new ExploreResponse.ZoneView(zone, 90),
                route, shortest, List.of(
                new Expedition.Check(start, Expedition.Heat.WARM,
                        Expedition.Trend.FIRST, 200, false),
                new Expedition.Check(zone, Expedition.Heat.HOT,
                        Expedition.Trend.WARMER, 0, true)),
                List.of(Achievement.BETA_PLAYER), null);
    }

    @Test
    void rejectsInvalidCampusId() {
        assertThrows(IllegalArgumentException.class,
                () -> new SavedExpedition(
                        UUID.randomUUID(), "St George",
                        clock.instant(), "NORMAL",
                        "unlimited", null, result()));
    }

    @Test
    void rejectsInvalidRoundMode() {
        assertThrows(IllegalArgumentException.class,
                () -> new SavedExpedition(
                        UUID.randomUUID(), "test",
                        clock.instant(), "NORMAL",
                        "invalid", null, result()));
    }

    @Test
    void rejectsDailyRoundWithoutDate() {
        assertThrows(IllegalArgumentException.class,
                () -> new SavedExpedition(
                        UUID.randomUUID(), "test",
                        clock.instant(), "NORMAL",
                        "daily", null, result()));
    }

    @Test
    void reportsHistoryReadFailure() {
        List<ExploreResponse> output = new ArrayList<>();
        var interactor = new ReviewExploreHistoryInteractor(
                campuses, new FakeRepository(true), output::add);

        interactor.history(null);

        assertEquals(new ExploreResponse.Failed(
                        "Could not load Explore history. Please retry."),
                output.getFirst());
    }

    @Test
    void rejectsNullRecapId() {
        List<ExploreResponse> output = new ArrayList<>();
        var interactor = new ReviewExploreHistoryInteractor(
                campuses, new FakeRepository(false), output::add);

        interactor.recap(null);

        assertEquals(new ExploreResponse.Failed(
                "Choose a saved round."), output.getFirst());
    }

    @Test
    void reportsMissingSavedRound() {
        List<ExploreResponse> output = new ArrayList<>();
        var interactor = new ReviewExploreHistoryInteractor(
                campuses, new FakeRepository(false), output::add);

        interactor.recap(UUID.randomUUID());

        assertEquals(new ExploreResponse.Failed(
                "This saved round is missing."), output.getFirst());
    }

    @Test
    void reportsRecapReadFailure() {
        List<ExploreResponse> output = new ArrayList<>();
        var interactor = new ReviewExploreHistoryInteractor(
                campuses, new FakeRepository(true), output::add);

        interactor.recap(UUID.randomUUID());

        assertEquals(new ExploreResponse.Failed(
                        "Could not read this saved round. Check the file and retry."),
                output.getFirst());
    }

    @Test
    void rejectsUnknownCampusForStats() {
        var output = new StatsOutput();
        var interactor = new PlayerStatsInteractor(
                campuses, new FakeRepository(false), output, clock);

        interactor.stats("no-such-campus");

        assertEquals("Unknown campus.", output.failure);
    }

    @Test
    void reportsStatsReadFailure() {
        var output = new StatsOutput();
        var interactor = new PlayerStatsInteractor(
                campuses, new FakeRepository(true), output, clock);

        interactor.stats(null);

        assertEquals("Could not load player statistics.", output.failure);
    }
}