package campus.application.explore;

/** Browse the guide list or request one landmark's reviewed information. */
public interface BrowseLandmarksInputBoundary {
    void guide(String campusId);

    void landmark(String campusId, int landmarkId);
}
