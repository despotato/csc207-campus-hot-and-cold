package campus.domain.explore;

import static campus.domain.explore.ExpeditionTest.T0;
import static campus.domain.explore.ExpeditionTest.at;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import campus.domain.explore.CampusMap.Building;
import campus.domain.explore.CampusMap.CampusLandmark;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Spread-out campuses get a bigger zone, with the starts moved out by as much. */
class CampusZoneRadiusTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    /** An open 1,300 m field with Target Hall at (1000, 75) and a daily puzzle around it. */
    private static CampusMap field(double zoneRadius) {
        OpenSpace ground = new OpenSpace(at(-20, -20), at(1300, 200), 1.5, List.of());
        List<Building> buildings = List.of(new Building(1, "Target Hall", at(1000, 75), 22),
                new Building(2, "Far Hall", at(100, 140), 11));
        List<CampusLandmark> landmarks = List.of(new CampusLandmark(1, 1, "Target Hall", "Library", null),
                new CampusLandmark(2, 2, "Far Hall", "Residence", null));
        Map<LocalDate, CampusMap.DailyPuzzle> daily = Map.of(DAY,
                new CampusMap.DailyPuzzle(1, at(1000, 75), at(300, 75)));
        return new CampusMap("field", "Field", java.time.ZoneOffset.UTC, daily, buildings, landmarks, ground, Set.of(),
                zoneRadius);
    }

    @Test void aCampusWithTheNormalRadiusKeepsTheSettings() {
        assertSame(Difficulty.NORMAL, Difficulty.NORMAL.on(field(90)));
    }

    @Test void aBiggerZoneMovesTheStartsOutByAsMuch() {
        Difficulty normal = Difficulty.NORMAL.on(field(130));
        assertEquals(130, normal.zoneRadius());
        assertEquals(490, normal.minStartDistance());
        assertEquals(940, normal.maxStartDistance());
        assertEquals(Difficulty.NORMAL.checks(), normal.checks());
        assertEquals(Difficulty.NORMAL.name(), normal.name());
        Difficulty practice = Expedition.PRACTICE.on(field(130));
        assertEquals(130, practice.zoneRadius());
        assertEquals(190, practice.minStartDistance());
        assertEquals(340, practice.maxStartDistance());
    }

    @Test void theDailyUsesTheCampusRadius() {
        assertEquals(90, Expedition.daily(field(90), DAY, T0).zoneForDiagnostics().radiusMetres());
        assertEquals(130, Expedition.daily(field(130), DAY, T0).zoneForDiagnostics().radiusMetres());
    }

    @Test void theRadiusStaysBetweenNormalAndTheLimit() {
        assertThrows(IllegalArgumentException.class, () -> field(80));
        assertThrows(IllegalArgumentException.class, () -> field(CampusMap.MAX_ZONE_RADIUS + 1));
        assertEquals(CampusMap.MAX_ZONE_RADIUS, field(CampusMap.MAX_ZONE_RADIUS).zoneRadius());
    }
}
