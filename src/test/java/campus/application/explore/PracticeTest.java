package campus.application.explore;

import campus.adapters.explore.ExplorePresenter;
import campus.domain.explore.CampusMap;
import campus.domain.explore.Expedition;
import campus.domain.explore.GeoPoint;
import campus.domain.explore.Zone;
import campus.infrastructure.PackCatalog;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Practice rounds are chosen here; the page learns how to show a clue photo, never which building it shows. */
class PracticeTest {
    @SuppressWarnings("unchecked")
    @Test void practiceRoundsComeWithTheirAnswerAndAPhotoViewNotABuilding() throws Exception {
        PackCatalog catalog = new PackCatalog();
        CampusMap map = catalog.campus("st-george").orElseThrow();
        ExplorePresenter presenter = new ExplorePresenter(catalog);
        var practice = new PracticeInteractor(catalog, new Random(7), Clock.systemUTC(), presenter);
        int photos = 0;
        for (int i = 0; i < 8; i++) {
            practice.practice("st-george");
            Map<String, Object> body = presenter.viewModel().body();
            assertEquals("practice", body.get("type"));
            assertFalse(body.containsKey("clueBuilding"), "never the photographed building");
            List<Double> zone = (List<Double>) body.get("zone");
            List<Double> start = (List<Double>) body.get("start");
            GeoPoint centre = new GeoPoint(zone.get(1), zone.get(0));
            var target = map.landmark(((Number) body.get("target")).intValue()).orElseThrow();
            assertTrue(new Zone(centre, 90).contains(map.buildingOf(target).centre()), "the target is in the zone");
            double walk = centre.distanceTo(new GeoPoint(start.get(1), start.get(0)));
            assertTrue(walk >= 140 && walk <= 310, "a short walk: " + walk);
            if (body.get("cluePhoto") instanceof Map<?, ?> photo) {
                photos++;
                assertFalse(photo.containsKey("location") || photo.containsKey("building"));
            }
        }
        assertTrue(photos > 0, "practice keeps its clue photo");
        practice.practice("nowhere");
        assertEquals(400, presenter.viewModel().status());
    }

    @SuppressWarnings("unchecked")
    @Test void realRoundsSendThePhotoViewNotTheBuilding() throws Exception {
        PackCatalog catalog = new PackCatalog();
        CampusMap map = catalog.campus("st-george").orElseThrow();
        ExplorePresenter presenter = new ExplorePresenter(catalog);
        var date = LocalDate.of(2026, 12, 1);
        Expedition daily = Expedition.daily(map, date, Instant.EPOCH);
        presenter.present(new ExploreResponse.Started(daily.id(), map.id(), map.name(), daily.start(), 6, 3, "normal",
                "daily", date.toString(), daily.clueBuilding().orElse(null), daily.clueText().orElse(null)));
        Map<String, Object> body = presenter.viewModel().body();
        assertFalse(body.containsKey("clueBuilding"));
        daily.clueBuilding().ifPresent(building -> assertEquals(catalog.view("st-george", building).orElseThrow(),
                body.get("cluePhoto")));
    }
}
