package campus.application.explore;

import campus.domain.explore.CampusMap;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Reads only guide-eligible landmarks and never returns a daily-answer field. */
public final class BrowseLandmarksInteractor implements BrowseLandmarksInputBoundary {
    private final CampusCatalog campuses;
    private final LandmarkInfoGateway landmarkInfo;
    private final BrowseLandmarksOutputBoundary output;

    public BrowseLandmarksInteractor(CampusCatalog campuses, LandmarkInfoGateway landmarkInfo,
                                     BrowseLandmarksOutputBoundary output) {
        this.campuses = Objects.requireNonNull(campuses);
        this.landmarkInfo = Objects.requireNonNull(landmarkInfo);
        this.output = Objects.requireNonNull(output);
    }

    @Override
    public void guide(String campusId) {
        CampusMap map = campus(campusId);
        if (map == null) {
            return;
        }
        List<LandmarkGuideEntry> entries = map.targets().stream()
                .map(landmark -> new LandmarkGuideEntry(landmark.id(), landmark.name(), landmark.category(),
                        landmark.buildingId(), map.buildingOf(landmark).centre()))
                .sorted(Comparator.comparing(LandmarkGuideEntry::category, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(LandmarkGuideEntry::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        output.presentGuide(map.id(), map.name(), entries);
    }

    @Override
    public void landmark(String campusId, int landmarkId) {
        CampusMap map = campus(campusId);
        if (map == null) {
            return;
        }
        CampusMap.CampusLandmark landmark = map.targets().stream()
                .filter(item -> item.id() == landmarkId).findFirst().orElse(null);
        if (landmark == null) {
            output.presentFailure("That landmark isn't in the campus guide.");
            return;
        }
        LandmarkGuideEntry entry = new LandmarkGuideEntry(landmark.id(), landmark.name(), landmark.category(),
                landmark.buildingId(), map.buildingOf(landmark).centre());
        String title = landmark.wikipediaTitle() == null || landmark.wikipediaTitle().isBlank()
                ? landmark.name() : landmark.wikipediaTitle();
        ExploreResponse.LandmarkSummary summary = landmarkInfo.summary(title).orElse(null);
        output.presentLandmark(new LandmarkGuideDetail(entry, landmark.facts(), summary));
    }

    private CampusMap campus(String campusId) {
        String id = campusId == null ? campuses.defaultCampusId() : campusId;
        CampusMap map = campuses.campus(id).orElse(null);
        if (map == null) {
            output.presentFailure("Unknown campus.");
        }
        return map;
    }
}
