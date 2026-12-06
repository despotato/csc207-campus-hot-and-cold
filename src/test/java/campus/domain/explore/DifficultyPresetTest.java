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

    @Test void everyPresetStartsFiveRoundsOnEveryCampus() throws IOException {
        PackCatalog catalog = new PackCatalog();
        int seed = 1;
        for (String campusId : catalog.campusIds()) {
            CampusMap map = catalog.campus(campusId).orElseThrow();
            for (Difficulty difficulty : Difficulty.presets()) {
                for (int round = 0; round < 5; round++) {
                    Expedition expedition = Expedition.begin(difficulty, map, new Random(seed++),
                            Instant.parse("2026-11-28T12:00:00Z"));
                    assertEquals(difficulty.checks(), expedition.checksRemaining(),
                            campusId + " starts with the selected check count on " + difficulty.name());
                    assertTrue(map.openSpace().isOpen(expedition.start()));
                    // A zone keeps the preset's radius unless that spot needs more (it then grows, and the
                    // start moves out by as much: Difficulty.grownBy).
                    double radius = expedition.snapshot().zoneRadius();
                    assertTrue(radius >= difficulty.zoneRadius() && radius <= Expedition.MAX_ZONE_RADIUS,
                            campusId + " zone radius on " + difficulty.name());
                    double zoneDistance = expedition.start().distanceTo(expedition.zoneForDiagnostics().centre());
                    double growth = radius - difficulty.zoneRadius();
                    assertTrue(map.metresFromCampus(expedition.start())
                                    <= campusLimit(map, expedition, difficulty.grownBy(growth)),
                            campusId + " start remains on (or as near as possible to) campus on " + difficulty.name());
                    assertTrue(zoneDistance >= difficulty.minStartDistance() + growth - 1.5,
                            campusId + " start is far enough on " + difficulty.name());
                }
            }
        }
    }

    /** Expedition.onCampus's limit: 120 m from a landmark, or just past the nearest start at the right distance. */
    private static double campusLimit(CampusMap map, Expedition expedition, Difficulty grown) {
        GeoPoint centre = expedition.zoneForDiagnostics().centre();
        double nearest = map.startGround().points().stream()
                .filter(p -> p.distanceTo(centre) >= grown.minStartDistance()
                        && p.distanceTo(centre) <= grown.maxStartDistance())
                .mapToDouble(map::metresFromCampus).min().orElse(0);
        return Math.max(Expedition.CAMPUS_REACH, nearest + Expedition.CAMPUS_REACH / 2) + 1e-6;
    }
}
