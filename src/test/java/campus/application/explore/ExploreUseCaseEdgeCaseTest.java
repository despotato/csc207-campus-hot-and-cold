package campus.application.explore;

import campus.domain.explore.CampusMap;
import campus.domain.explore.Difficulty;
import campus.domain.explore.Expedition;
import campus.domain.explore.FootTrail;
import campus.domain.explore.TestCampus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static campus.domain.explore.TestCampus.at;
import static org.junit.jupiter.api.Assertions.*;

/** Failure paths of the Explore use cases: stale rounds, bad input, and storage that breaks. */
class ExploreUseCaseEdgeCaseTest {
    private static final LocalDate TODAY = TestCampus.DAILY_DATE;
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-25T12:00:00Z"), ZoneOffset.UTC);
    private final List<ExploreResponse> out = new ArrayList<>();
    private final ExploreOutputBoundary output = out::add;
    private final ExpeditionSession session = new ExpeditionSession(DailyRunStore.NONE, clock);
    private final RoundFinisher finisher =
            new RoundFinisher(LandmarkInfoGateway.NONE, ExpeditionResultRepository.DISABLED, clock);

    private static CampusCatalog catalogOf(CampusMap... maps) {
        return new CampusCatalog() {
            @Override public List<String> campusIds() {
                return java.util.Arrays.stream(maps).map(CampusMap::id).toList();
            }

            @Override public Optional<CampusMap> campus(String id) {
                return java.util.Arrays.stream(maps).filter(map -> map.id().equals(id)).findFirst();
            }
        };
    }

    private static DailyAttempts alwaysFirstTry() {
        return (campus, date) -> true;
    }

    private static final DailyRunStore BROKEN_STORE = new DailyRunStore() {
        @Override public void save(String campus, LocalDate date, Expedition.Snapshot round) throws IOException {
            throw new IOException("disk full");
        }

        @Override public Optional<Expedition.Snapshot> load(String campus, LocalDate date) throws IOException {
            throw new IOException("unreadable");
        }
    };

    private String lastFailure() {
        return assertInstanceOf(ExploreResponse.Failed.class, out.getLast()).message();
    }

    /** Today's daily on the test campus, started in {@link #session}. */
    private Expedition startDaily() {
        session.startDaily(Expedition.daily(TestCampus.withDaily(), TODAY, clock.instant()), "test", TODAY);
        return session.current().orElseThrow();
    }

    /** Today's daily, with the zone just found (stage two). */
    private Expedition dailyInZone() {
        Expedition round = startDaily();
        round.travelTo(at(930, 78), clock.instant());
        assertTrue(round.check(clock.instant()).inZone());
        return round;
    }

    @Test void everyRoundCommandRejectsAStaleRound() {
        startDaily();
        UUID stale = UUID.randomUUID();
        new TravelInteractor(clock, session, output).execute(stale, at(100, 75));
        assertEquals(ExpeditionSession.STALE, lastFailure());
        new MoveInteractor(clock, session, output).execute(stale, List.of(at(10, 75)));
        assertEquals(ExpeditionSession.STALE, lastFailure());
        new ChooseHintInteractor(session, output).execute(stale, Expedition.HintLevel.EASY);
        assertEquals(ExpeditionSession.STALE, lastFailure());
        new GuessBuildingInteractor(session, finisher, output).execute(stale, 1);
        assertEquals(ExpeditionSession.STALE, lastFailure());
    }

    @Test void travellingIntoABuildingIsRefused() {
        Expedition round = startDaily();
        new TravelInteractor(clock, session, output).execute(round.id(), at(100, 140));
        assertEquals("You can't travel into a building.", lastFailure());
    }

    @Test void hintsNeedALevelAndTheZoneAndCanBeChosenOnce() {
        Expedition round = startDaily();
        var hints = new ChooseHintInteractor(session, output);
        hints.execute(round.id(), null);
        assertEquals("Choose easy, normal, or hard.", lastFailure());
        hints.execute(round.id(), Expedition.HintLevel.EASY);
        assertInstanceOf(ExploreResponse.Failed.class, out.getLast(), "no hint before the zone is found");

        dailyInZone();
        UUID id = session.current().orElseThrow().id();
        hints.execute(id, Expedition.HintLevel.EASY);
        assertInstanceOf(ExploreResponse.HintChosen.class, out.getLast());
        hints.execute(id, Expedition.HintLevel.HARD);
        assertEquals("You already chose a hint.", lastFailure());
    }

    @Test void checkingAfterTheZoneIsFoundIsRefused() {
        Expedition round = dailyInZone();
        new CheckTemperatureInteractor(clock, session, finisher, output).execute(round.id());
        assertInstanceOf(ExploreResponse.Failed.class, out.getLast());
    }

    @Test void startingNeedsARequestARecordedAttemptAndRoomForARound() {
        var start = new StartExpeditionInteractor(catalogOf(TestCampus.withDaily(), TestCampus.tiny()),
                alwaysFirstTry(), new Random(1), clock, session, output);
        start.execute(null);
        assertEquals("Choose a campus and mode.", lastFailure());

        new StartExpeditionInteractor(catalogOf(TestCampus.withDaily()), (campus, date) -> {
            throw new IOException("read-only");
        }, new Random(1), clock, session, output)
                .execute(new StartRequest("test", StartRequest.Mode.DAILY, Difficulty.NORMAL));
        assertEquals("Couldn't record today's daily attempt. Please retry.", lastFailure());

        start.execute(new StartRequest("tiny", StartRequest.Mode.UNLIMITED, Difficulty.NORMAL));
        assertEquals("Could not set up a round. Please retry.", lastFailure());
    }

    @Test void aPracticeRoundNeedsRoomForAWalk() {
        new PracticeInteractor(catalogOf(TestCampus.tiny()), new Random(1), clock, output).practice("tiny");
        assertEquals("Could not set up a practice round. Please retry.", lastFailure());
    }

    @Test void dailyStatusAndResumeReportUnknownCampusesMissingDailiesAndUnreadableSaves() {
        var daily = new DailyRunInteractor(catalogOf(TestCampus.withDaily(), TestCampus.tiny()), alwaysFirstTry(),
                BROKEN_STORE, session, finisher, clock, output);
        daily.status("nowhere");
        assertEquals("Unknown campus.", lastFailure());
        daily.resume("nowhere");
        assertEquals("Unknown campus.", lastFailure());

        daily.status("tiny");
        assertEquals("unavailable", assertInstanceOf(ExploreResponse.DailyStatus.class, out.getLast()).status());

        daily.status("test");
        assertEquals("Couldn't read today's daily. Please retry.", lastFailure());
        daily.resume("test");
        assertEquals("Couldn't restore today's daily. Please retry.", lastFailure());
    }

    @Test void dailyStatusUsesTheRoundStillInMemory() {
        startDaily();
        new DailyRunInteractor(catalogOf(TestCampus.withDaily()), alwaysFirstTry(), BROKEN_STORE, session, finisher,
                clock, output).status(null);
        assertEquals("inProgress", assertInstanceOf(ExploreResponse.DailyStatus.class, out.getLast()).status());
    }

    @Test void aDailyKeepsPlayingWhenItsCheckpointCannotBeSaved() {
        var brokenSession = new ExpeditionSession(BROKEN_STORE, clock);
        Expedition round = Expedition.daily(TestCampus.withDaily(), TODAY, clock.instant());
        brokenSession.startDaily(round, "test", TODAY);
        assertEquals(Optional.of(round), brokenSession.current(round.id()));
        assertEquals(Optional.of(TODAY), brokenSession.dailyDate(round.id()));
        assertEquals(Optional.empty(), brokenSession.dailyDate(UUID.randomUUID()));
        brokenSession.start(round);
        assertEquals(Optional.empty(), brokenSession.dailyDate(round.id()), "an unlimited round has no date");
        assertEquals(Optional.empty(), new ExpeditionSession().dailyDate(round.id()));
    }

    @Test void aTrailThatCannotBeStoredNeverSpoilsTheResult() {
        FootTrailRepository broken = new FootTrailRepository() {
            @Override public void record(FootTrail trail) throws IOException {
                throw new IOException("offline");
            }

            @Override public List<FootTrail> recent(String campusId, int limit) {
                return List.of();
            }
        };
        var finishing = new RoundFinisher(LandmarkInfoGateway.NONE, ExpeditionResultRepository.DISABLED, clock,
                broken);
        Expedition round = dailyInZone();
        round.chooseHint(Expedition.HintLevel.EASY);
        new GuessBuildingInteractor(session, finishing, output).execute(round.id(), 1);
        var guessed = assertInstanceOf(ExploreResponse.Guessed.class, out.getLast());
        assertTrue(guessed.correct());
        assertNotNull(guessed.finished());
    }

    @Test void nullObjectsKeepNothing() throws IOException {
        ExpeditionResultRepository.DISABLED.save(null);
        assertTrue(ExpeditionResultRepository.DISABLED.find(UUID.randomUUID()).isEmpty());
        assertTrue(ExpeditionResultRepository.DISABLED.all().isEmpty());
        assertFalse(ExpeditionResultRepository.DISABLED.enabled());
        assertTrue(DailyRunStore.NONE.load("test", TODAY).isEmpty());
        assertTrue(FootTrailRepository.NONE.recent("test", 5).isEmpty());
        assertFalse(alwaysFirstTry().claimed("test", TODAY), "claimed() defaults to not yet played");
    }
}
