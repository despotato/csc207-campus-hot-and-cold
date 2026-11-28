package campus.application.explore;

import campus.adapters.explore.ExplorePresenter;
import campus.domain.explore.CampusMap;
import campus.domain.explore.Expedition;
import campus.domain.explore.GeoPoint;
import campus.infrastructure.PackCatalog;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The page learns how to show a clue photo, never which building it shows (real rounds and practice alike). */
class PracticeClueTest {
    @Test void roundsAndPracticeSendThePhotoNotTheBuilding() throws Exception {
        PackCatalog catalog = new PackCatalog();
        CampusMap map = catalog.campus("st-george").orElseThrow();
        ExplorePresenter presenter = new ExplorePresenter(catalog);
        var interactor = new PracticeClueInteractor(catalog, presenter);
        int photos = 0;
        for (var date = LocalDate.of(2026, 12, 1); date.isBefore(LocalDate.of(2026, 12, 21)); date = date.plusDays(1)) {
            Expedition daily = Expedition.daily(map, date, Instant.EPOCH);
            int target = map.landmark(map.dailyPuzzle(date).orElseThrow().landmarkId()).orElseThrow().buildingId();
            GeoPoint centre = daily.zoneForDiagnostics().centre();
            interactor.clue("st-george", centre, target);
            Map<String, Object> body = presenter.viewModel().body();
            assertEquals("practiceClue", body.get("type"));
            assertFalse(body.containsKey("clueBuilding"), "never the building");
            assertEquals(daily.clueText().orElse(null), body.get("clueText"));
            if (daily.clueBuilding().isPresent()) {
                photos++;
                assertEquals(catalog.view("st-george", daily.clueBuilding().get()).orElseThrow(), body.get("cluePhoto"));
                @SuppressWarnings("unchecked")
                Map<String, Object> photo = (Map<String, Object>) body.get("cluePhoto");
                assertFalse(photo.containsKey("location"), "no camera location");
                assertFalse(photo.containsKey("building"));
            }
        }
        assertTrue(photos > 0, "some of these dailies have a photo");
    }

    @Test void practiceCluesNeedATargetInsideTheZone() throws Exception {
        PackCatalog catalog = new PackCatalog();
        CampusMap map = catalog.campus("st-george").orElseThrow();
        ExplorePresenter presenter = new ExplorePresenter(catalog);
        var landmark = map.landmarks().getFirst();
        GeoPoint far = map.buildingOf(landmark).centre().offset(0, 500);
        new PracticeClueInteractor(catalog, presenter).clue("st-george", far, landmark.buildingId());
        assertEquals(400, presenter.viewModel().status());
        new PracticeClueInteractor(catalog, presenter).clue("nowhere", far, landmark.buildingId());
        assertEquals(400, presenter.viewModel().status());
    }
}
