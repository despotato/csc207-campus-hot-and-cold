package campus.domain.explore;

import static campus.domain.explore.ExpeditionTest.T0;
import static campus.domain.explore.ExpeditionTest.at;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import campus.domain.explore.CampusMap.Building;
import campus.domain.explore.CampusMap.CampusLandmark;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Zones are 90 m unless no zone that size offers a real choice; then that zone grows, and its starts move out. */
class CampusZoneRadiusTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    /**
     * An open 1,300 m field with Target Hall at (1000, 75) and four halls {@code spacing} metres from it, plus a far
     * landmark. With a spacing of 95 m, no 90 m zone holds the five buildings a real choice needs.
     */
    private static CampusMap field(double spacing, double dailyRadius) {
        OpenSpace ground = new OpenSpace(at(-20, -200), at(1300, 300), 1.5, List.of());
        List<Building> buildings = List.of(new Building(1, "Target Hall", at(1000, 75), 22),
                new Building(2, "North Hall", at(1000, 75 + spacing), 11),
                new Building(3, "South Hall", at(1000, 75 - spacing), 11),
                new Building(4, "East Hall", at(1000 + spacing, 75), 11),
                new Building(5, "West Hall", at(1000 - spacing, 75), 11),
                new Building(6, "Far Hall", at(100, 140), 11));
        List<CampusLandmark> landmarks = List.of(
                new CampusLandmark(1, 1, "Target Hall", "Library", null, List.of("It was built in 1960.")),
                new CampusLandmark(2, 6, "Far Hall", "Residence", null));
        Map<LocalDate, CampusMap.DailyPuzzle> daily = Map.of(DAY,
                new CampusMap.DailyPuzzle(1, at(1000, 75), at(300, 75), dailyRadius));
        return new CampusMap("field", "Field", java.time.ZoneOffset.UTC, daily, buildings, landmarks, ground, Set.of());
    }

    @Test void growingMovesTheStartsOutByAsMuch() {
        assertSame(Difficulty.NORMAL, Difficulty.NORMAL.grownBy(0));
        Difficulty grown = Difficulty.NORMAL.grownBy(40);
        assertEquals(130, grown.zoneRadius());
        assertEquals(490, grown.minStartDistance());
        assertEquals(940, grown.maxStartDistance());
        assertEquals(Difficulty.NORMAL.checks(), grown.checks());
        assertEquals(Difficulty.NORMAL.name(), grown.name());
    }

    @Test void theDailyUsesItsOwnZoneRadius() {
        assertEquals(90, Expedition.daily(field(60, 90), DAY, T0).zoneForDiagnostics().radiusMetres());
        assertEquals(130, Expedition.daily(field(60, 130), DAY, T0).zoneForDiagnostics().radiusMetres());
    }

    @Test void aDailyZoneStaysBetweenNormalAndTheLimit() {
        assertThrows(IllegalArgumentException.class, () -> new CampusMap.DailyPuzzle(1, at(0, 0), at(1, 1), 80));
        assertThrows(IllegalArgumentException.class,
                () -> new CampusMap.DailyPuzzle(1, at(0, 0), at(1, 1), Expedition.MAX_ZONE_RADIUS + 1));
        assertEquals(90, new CampusMap.DailyPuzzle(1, at(0, 0), at(1, 1)).zoneRadius());
    }

    @Test void aZoneThatWorksAtNinetyMetresStaysThatSize() {
        CampusMap map = field(60, 90);
        for (int seed = 0; seed < 5; seed++) {
            assertEquals(90, Expedition.begin(map, new Random(seed), T0).zoneForDiagnostics().radiusMetres());
        }
    }

    @Test void aZoneGrowsOnlyAsMuchAsItNeeds() {
        CampusMap map = field(95, 90);
        for (int seed = 0; seed < 5; seed++) {
            Expedition round = Expedition.begin(map, new Random(seed), T0);
            Zone zone = round.zoneForDiagnostics();
            assertEquals(110, zone.radiusMetres(), "the smallest step that holds all five buildings");
            double start = round.start().distanceTo(zone.centre());
            assertTrue(start >= 470 && start <= 920, "the start moved out by the 20 m the zone grew: " + start);
        }
    }
}
