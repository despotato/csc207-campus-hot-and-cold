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
        int seed = 1;
        for (String campusId : catalog.campusIds()) {
            CampusMap map = catalog.campus(campusId).orElseThrow();
            for (Difficulty difficulty : Difficulty.presets()) {
                for (int round = 0; round < 20; round++) {
                    Expedition expedition = Expedition.begin(difficulty, map, new Random(seed++),
                            Instant.parse("2026-11-28T12:00:00Z"));
                    assertEquals(difficulty.checks(), expedition.checksRemaining(),
                            campusId + " starts with the selected check count on " + difficulty.name());
                    assertTrue(map.openSpace().isOpen(expedition.start()));
                    assertEquals(difficulty.zoneRadius(), expedition.snapshot().zoneRadius());
                    assertTrue(map.metresFromCampus(expedition.start()) <= 120,
                            campusId + " start remains on campus on " + difficulty.name());
                    double zoneDistance = expedition.start().distanceTo(expedition.zoneForDiagnostics().centre());
                    assertTrue(zoneDistance >= difficulty.minStartDistance() - 1.5,
                            campusId + " start is far enough on " + difficulty.name());
                }
            }
        }
    }
}
