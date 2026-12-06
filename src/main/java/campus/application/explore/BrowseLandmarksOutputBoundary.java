package campus.application.explore;

import java.util.List;

/** Presents the guide list, one landmark, or a safe error. */
public interface BrowseLandmarksOutputBoundary {
    void presentGuide(String campusId, String campusName, List<LandmarkGuideEntry> landmarks);

    void presentLandmark(LandmarkGuideDetail detail);

    void presentFailure(String message);
}
