package campus.domain.explore;

import campus.domain.explore.CampusMap.Building;
import campus.domain.explore.CampusMap.CampusLandmark;
import campus.domain.explore.Expedition.HintLevel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static campus.domain.explore.ExpeditionTest.START;
import static campus.domain.explore.ExpeditionTest.T0;
import static campus.domain.explore.ExpeditionTest.at;
import static campus.domain.explore.ExpeditionTest.square;
import static org.junit.jupiter.api.Assertions.*;

/** Invalid input and rarely reached branches of the Explore entities. */
class EntityEdgeCaseTest {

    /** The test campus, with Target Hall's OpenStreetMap history replaced. */
    private static CampusMap campusWithTargetHistory(Integer built, String architect) {
        CampusMap base = ExpeditionTest.campus();
        List<Building> buildings = new java.util.ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            Building b = base.building(id).orElseThrow();
            buildings.add(id == 1 ? new Building(1, b.name(), b.centre(), b.height(), "stone", false, built,
                    architect, null) : b);
        }
        return new CampusMap("campus", "Test campus", ZoneOffset.UTC, Map.of(), buildings, base.landmarks(),
                base.openSpace());
    }

    /** A round on {@code map} that has just found the zone around Target Hall. */
    private static Expedition inZone(CampusMap map) {
        Expedition round = new Expedition(map, map.landmarks().getFirst(), new Zone(at(1000, 75), 90), START, T0);
        round.travelTo(at(930, 78), T0.plusSeconds(1));
        assertTrue(round.check(T0.plusSeconds(2)).inZone());
        return round;
    }

    /** 100 m x 80 m: five tall buildings close together, so zones fit but no start is far enough away. */
    private static CampusMap tinyCampus() {
        List<Building> buildings = List.of(new Building(1, "A Hall", at(30, 40), 11),
                new Building(2, "B Hall", at(50, 40), 11), new Building(3, "C Hall", at(70, 40), 11),
                new Building(4, null, at(50, 15), 11), new Building(5, null, at(50, 65), 11));
        OpenSpace ground = new OpenSpace(at(0, 0), at(100, 80), 1.5, List.of(square(30, 40, 4),
                square(50, 40, 4), square(70, 40, 4), square(50, 15, 4), square(50, 65, 4)));
        return new CampusMap("tiny", "Tiny campus", ZoneOffset.UTC, Map.of(), buildings,
                List.of(new CampusLandmark(1, 1, "A Hall", "Teaching", null)), ground);
    }

    @Test void aRoundRejectsAStartInABuildingATargetOutsideItsZoneAndAStartInsideIt() {
        CampusMap map = ExpeditionTest.campus();
        CampusLandmark target = map.landmarks().getFirst();
        Zone zone = new Zone(at(1000, 75), 90);
        assertThrows(IllegalArgumentException.class, () -> new Expedition(map, target, zone, at(100, 140), T0));
        assertThrows(IllegalArgumentException.class,
                () -> new Expedition(map, target, new Zone(at(300, 75), 90), START, T0));
        assertThrows(IllegalArgumentException.class, () -> new Expedition(map, target, zone, at(930, 75), T0));
    }

    @Test void aCampusTooSmallForAWalkCannotStartARoundOrAPractice() {
        CampusMap map = tinyCampus();
        assertThrows(IllegalStateException.class, () -> Expedition.begin(map, new Random(1), T0));
        assertThrows(IllegalStateException.class, () -> Expedition.practice(map, new Random(1), T0));
    }

    @Test void noHintIsShownBeforeOneIsChosen() {
        Expedition round = inZone(ExpeditionTest.campus());
        assertTrue(round.hint().isEmpty());
        assertEquals(T0, round.startedAt());
    }

    @Test void aHardHintWithoutFactsFallsBackToTheYearBuiltThenTheArchitect() {
        Expedition built = inZone(campusWithTargetHistory(1965, "Someone"));
        assertTrue(built.chooseHint(HintLevel.HARD, target -> List.of()).contains("It was built in 1965."));
        Expedition designed = inZone(campusWithTargetHistory(null, "E. J. Lennox"));
        assertTrue(designed.chooseHint(HintLevel.HARD, target -> List.of())
                .contains("It was designed by E. J. Lennox."));
    }

    @Test void aSingleItemIsListedAsItIs() {
        assertEquals("coffee", Expedition.listed(List.of("coffee")));
        assertEquals("coffee and the bookstore", Expedition.listed(List.of("coffee", "the bookstore")));
    }

    @Test void aRestoredRoundStandingOutsideItsZoneCountsEveryMetreWalked() {
        Expedition round = new Expedition(ExpeditionTest.campus(), ExpeditionTest.campus().landmarks().getFirst(),
                new Zone(at(1000, 75), 90), START, T0);
        Expedition.Snapshot s = round.snapshot();
        Expedition.Snapshot odd = new Expedition.Snapshot(s.id(), s.difficulty(), s.targetLandmarkId(),
                s.zoneCentre(), s.zoneRadius(), s.start(), s.startedAt(), s.position(), s.lastMoveAt(), 42,
                s.travelSeconds(), Expedition.Stage.IDENTIFY, T0, null, null, false, List.of(), List.of(), List.of());
        Expedition restored = Expedition.restore(ExpeditionTest.campus(), odd);
        assertEquals(42, restored.metresToZone());
        assertEquals(List.of(START), restored.track(), "an empty saved track restarts from the start");
    }

    @Test void zonesNeedAPositiveRadiusAndPlayersANonNegativeOne() {
        assertThrows(IllegalArgumentException.class, () -> new Zone(at(0, 0), 0));
        assertThrows(IllegalArgumentException.class, () -> new Zone(at(0, 0), Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Zone(at(0, 0), 10).overlaps(at(0, 0), -1));
    }

    @Test void coordinatesMustBeOnEarth() {
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(91, 0));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(0, 181));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(Double.NaN, 0));
    }

    @Test void openSpaceRejectsBadBoundsAndRoutesNothingFromInsideABuilding() {
        assertThrows(IllegalArgumentException.class, () -> new OpenSpace(at(0, 0), at(10, 10), 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new OpenSpace(at(10, 10), at(0, 0), 1, List.of()));
        OpenSpace ground = ExpeditionTest.campus().openSpace();
        GeoPoint insideFarHall = at(100, 140);
        assertFalse(ground.clearPath(insideFarHall, at(200, 140)));
        assertTrue(ground.shortestRoute(insideFarHall, point -> true).isEmpty());
    }

    @Test void aTrailAlwaysEndsWhereTheWalkEnded() {
        FootTrail trail = FootTrail.of("test", List.of(at(0, 0), at(20, 0), at(23, 0)), T0);
        assertEquals(List.of(at(0, 0), at(20, 0), at(23, 0)), trail.points());
    }

    @Test void campusDataIsValidated() {
        assertThrows(IllegalArgumentException.class, () -> new Building(0, "X", at(0, 0), 10));
        assertEquals("brick", new Building(1, "X", at(0, 0), 10, null, false, null, null, null).material());
        assertThrows(IllegalArgumentException.class, () -> new CampusLandmark(1, 1, " ", "Teaching", null));
        assertThrows(IllegalArgumentException.class, () -> new CampusLandmark(0, 1, "X", "Teaching", null));
        assertThrows(IllegalArgumentException.class, () -> new CampusLandmark(1, 1, "X", null, null));
        CampusMap base = ExpeditionTest.campus();
        List<Building> buildings = List.of(base.building(1).orElseThrow());
        assertThrows(IllegalArgumentException.class,
                () -> new CampusMap("Test campus", buildings, List.of(), base.openSpace()));
        assertThrows(IllegalArgumentException.class, () -> new CampusMap("Test campus", buildings,
                List.of(new CampusLandmark(9, 99, "Nowhere Hall", "Teaching", null)), base.openSpace()));
    }

    @Test void difficultySettingsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new Difficulty(" ", 6, 90, 450, 900));
        assertThrows(IllegalArgumentException.class, () -> new Difficulty("x", -1, 90, 450, 900));
        assertThrows(IllegalArgumentException.class, () -> new Difficulty("x", 6, 90, 80, 900));
        assertThrows(IllegalArgumentException.class, () -> new Difficulty("x", 6, 90, 450, 400));
        assertThrows(IllegalArgumentException.class, () -> Difficulty.named(null));
        assertSame(Difficulty.NORMAL, Difficulty.NORMAL.grownBy(0));
        assertEquals(110, Difficulty.NORMAL.grownBy(20).zoneRadius());
    }

    @Test void startedAtIsTheRoundsStartTime() {
        Instant start = T0.plusSeconds(5);
        CampusMap map = ExpeditionTest.campus();
        assertEquals(start, new Expedition(map, map.landmarks().getFirst(), new Zone(at(1000, 75), 90), START,
                start).startedAt());
    }
}
