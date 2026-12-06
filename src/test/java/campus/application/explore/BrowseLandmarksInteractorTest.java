package campus.application.explore;

import campus.domain.explore.CampusMap;
import campus.domain.explore.TestCampus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BrowseLandmarksInteractorTest {
    @Test void guideIsGroupedByCategoryAndLandmarkReturnsFactsAndSummary() {
        CampusMap map = TestCampus.map();
        List<String> summaries = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicReference<List<LandmarkGuideEntry>> guide =
                new java.util.concurrent.atomic.AtomicReference<>(List.of());
        java.util.concurrent.atomic.AtomicReference<LandmarkGuideDetail> detail =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> failure =
                new java.util.concurrent.atomic.AtomicReference<>();
        BrowseLandmarksOutputBoundary output = new BrowseLandmarksOutputBoundary() {
            @Override public void presentGuide(String id, String name, List<LandmarkGuideEntry> entries) {
                guide.set(entries);
            }
            @Override public void presentLandmark(LandmarkGuideDetail value) { detail.set(value); }
            @Override public void presentFailure(String message) { failure.set(message); }
        };
        BrowseLandmarksInteractor interactor = new BrowseLandmarksInteractor(catalogOf(map), title -> {
            summaries.add(title);
            return Optional.of(new ExploreResponse.LandmarkSummary(title, "A checked summary.", null, null));
        }, output);

        interactor.guide(map.id());
        assertEquals(List.of("Library", "Residence"),
                guide.get().stream().map(LandmarkGuideEntry::category).toList());
        assertEquals(List.of("Target Hall", "Far Hall"),
                guide.get().stream().map(LandmarkGuideEntry::name).toList());
        interactor.landmark(map.id(), 1);
        assertNotNull(detail.get());
        assertEquals(List.of(), detail.get().facts());
        assertEquals("Target Hall", detail.get().summary().title());
        assertEquals(List.of("Target Hall"), summaries);

        interactor.landmark(map.id(), 999);
        assertEquals("That landmark isn't in the campus guide.", failure.get());
    }

    @Test void anUnknownCampusIsReportedForTheGuideAndForALandmark() {
        List<String> failures = new java.util.ArrayList<>();
        List<Object> presented = new java.util.ArrayList<>();
        BrowseLandmarksOutputBoundary output = new BrowseLandmarksOutputBoundary() {
            @Override public void presentGuide(String id, String name, List<LandmarkGuideEntry> entries) {
                presented.add(entries);
            }
            @Override public void presentLandmark(LandmarkGuideDetail value) { presented.add(value); }
            @Override public void presentFailure(String message) { failures.add(message); }
        };
        BrowseLandmarksInteractor interactor = new BrowseLandmarksInteractor(catalogOf(TestCampus.map()),
                title -> Optional.empty(), output);

        interactor.guide("no-such-campus");
        interactor.landmark("no-such-campus", 1);

        assertEquals(List.of("Unknown campus.", "Unknown campus."), failures);
        assertTrue(presented.isEmpty());
    }

    private static CampusCatalog catalogOf(CampusMap map) {
        return new CampusCatalog() {
            @Override public List<String> campusIds() { return List.of(map.id()); }
            @Override public Optional<CampusMap> campus(String id) {
                return map.id().equals(id) ? Optional.of(map) : Optional.empty();
            }
        };
    }
}
