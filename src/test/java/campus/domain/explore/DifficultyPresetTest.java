package campus.domain.explore;

import campus.infrastructure.PackCatalog;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DifficultyPresetTest {
    @Test void presetsAreOrderedAndHaveDistinctSettings() {
        assertEquals(java.util.List.of(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD),
                Difficulty.presets());
        assertTrue(Difficulty.EASY.checks() > Difficulty.NORMAL.checks());
        assertTrue(Difficulty.EASY.zoneRadius() > Difficulty.NORMAL.zoneRadius());
        assertTrue(Difficulty.EASY.minStartDistance() < Difficulty.NORMAL.minStartDistance());
        assertTrue(Difficulty.HARD.checks() < Difficulty.NORMAL.checks());
        assertTrue(Difficulty.HARD.zoneRadius() < Difficulty.NORMAL.zoneRadius());
        assertTrue(Difficulty.HARD.minStartDistance() > Difficulty.NORMAL.minStartDistance());
        assertSame(Difficulty.EASY, Difficulty.named("EASY"));
        assertSame(Difficulty.NORMAL, Difficulty.named("normal"));
        assertSame(Difficulty.HARD, Difficulty.named("Hard"));
        assertThrows(IllegalArgumentException.class, () -> Difficulty.named("nightmare"));
    }

    @Test void everyPresetStartsTwentyRoundsOnEveryCampus() throws IOException {
        PackCatalog catalog = new PackCatalog();
        Instant now = Instant.parse("2026-11-28T12:00:00Z");
        int seed = 1;
        for (String campusId : catalog.campusIds()) {
            CampusMap map = catalog.campus(campusId).orElseThrow();
            for (Difficulty difficulty : Difficulty.presets()) {
                for (int round = 0; round < 20; round++) {
                    int roundSeed = seed++;
                    Expedition expedition = assertDoesNotThrow(
                            () -> Expedition.begin(difficulty, map, new Random(roundSeed), now),
                            () -> campusId + " " + difficulty.name() + " could not start with seed " + roundSeed);
                    assertEquals(difficulty.checks(), expedition.checksRemaining(),
                            campusId + " starts with the selected check count on " + difficulty.name());
                    assertTrue(map.openSpace().isOpen(expedition.start()));
                    assertEquals(difficulty.zoneRadius(), expedition.snapshot().zoneRadius());
                    GeoPoint centre = expedition.zoneForDiagnostics().centre();
                    assertTrue(inStartRange(expedition.start(), centre, difficulty),
                            campusId + " start is within the " + difficulty.name() + " distance range");
                    assertStartNearCampus(map, expedition.start(), centre, difficulty);
                }
            }
        }
    }

    private static boolean inStartRange(GeoPoint point, GeoPoint centre, Difficulty difficulty) {
        double distance = point.distanceTo(centre);
        return distance >= difficulty.minStartDistance() && distance <= difficulty.maxStartDistance();
    }

    private static void assertStartNearCampus(CampusMap map, GeoPoint start, GeoPoint centre, Difficulty difficulty) {
        double distance = map.metresFromCampus(start);
        if (distance <= Expedition.CAMPUS_REACH) {
            return;
        }
        // On compact maps the allowed start ring can miss campus. Check the fallback against the nearest candidate.
        double nearest = map.openSpace().openCells(3).stream()
                .filter(point -> inStartRange(point, centre, difficulty))
                .mapToDouble(map::metresFromCampus).min().orElseThrow();
        assertTrue(distance <= nearest + Expedition.CAMPUS_REACH / 2,
                () -> map.id() + " " + difficulty.name() + ": start " + distance + " m from campus, nearest "
                        + nearest + " m");
    }
}
