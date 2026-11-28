package campus.application.explore;

import campus.domain.explore.GeoPoint;

/**
 * Use case: the start-of-round clue for a practice round the page runs on its own copy of the rules. The page no
 * longer receives which building each clue photo shows, so it asks for the clue of its own practice zone and target.
 */
public interface PracticeClueInputBoundary {
    void clue(String campusId, GeoPoint zoneCentre, int targetBuildingId);
}
