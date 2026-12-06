package campus.adapters.explore;

import campus.application.explore.BrowseLandmarksOutputBoundary;
import campus.application.explore.LandmarkGuideDetail;
import campus.application.explore.LandmarkGuideEntry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Presents guide entries without exposing a round's target or answer state. */
public final class CampusGuidePresenter implements BrowseLandmarksOutputBoundary {
    private CampusGuideViewModel viewModel = new CampusGuideViewModel(400, Map.of("error", "No guide request yet."));

    @Override
    public void presentGuide(String campusId, String campusName, List<LandmarkGuideEntry> landmarks) {
        List<Map<String, Object>> items = landmarks.stream().map(CampusGuidePresenter::entry).toList();
        viewModel = new CampusGuideViewModel(200,
                Map.of("type", "guide", "campusId", campusId, "campus", campusName, "landmarks", items));
    }

    @Override
    public void presentLandmark(LandmarkGuideDetail detail) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "landmark");
        body.put("landmark", entry(detail.landmark()));
        body.put("facts", detail.facts());
        if (detail.summary() != null) {
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("title", detail.summary().title());
            summary.put("extract", detail.summary().extract());
            summary.put("imageUrl", detail.summary().imageUrl());
            summary.put("pageUrl", detail.summary().pageUrl());
            body.put("summary", summary);
        }
        viewModel = new CampusGuideViewModel(200, body);
    }

    @Override
    public void presentFailure(String message) {
        viewModel = new CampusGuideViewModel(400, Map.of("type", "error", "error", message));
    }

    public CampusGuideViewModel viewModel() {
        return viewModel;
    }

    private static Map<String, Object> entry(LandmarkGuideEntry entry) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("landmarkId", entry.landmarkId());
        item.put("name", entry.name());
        item.put("category", entry.category());
        item.put("buildingId", entry.buildingId());
        item.put("centre", List.of(entry.centre().longitude(), entry.centre().latitude()));
        return Map.copyOf(item);
    }
}
