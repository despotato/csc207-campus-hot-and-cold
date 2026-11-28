package campus.application.explore;

import campus.domain.explore.CampusMap;
import campus.domain.explore.Difficulty;
import campus.domain.explore.Expedition;
import campus.domain.explore.GeoPoint;
import campus.domain.explore.Zone;

import java.util.Objects;

/**
 * The clue for a practice zone. It reveals nothing about a real round: the caller must already know the zone and its
 * target (a landmark inside it), which is exactly what a real round keeps hidden.
 */
public final class PracticeClueInteractor implements PracticeClueInputBoundary {
    private final CampusCatalog campuses;
    private final ExploreOutputBoundary output;

    public PracticeClueInteractor(CampusCatalog campuses, ExploreOutputBoundary output) {
        this.campuses = Objects.requireNonNull(campuses);
        this.output = Objects.requireNonNull(output);
    }

    @Override
    public void clue(String campusId, GeoPoint zoneCentre, int targetBuildingId) {
        CampusMap map = campusId == null ? null : campuses.campus(campusId).orElse(null);
        if (map == null || zoneCentre == null) {
            output.present(new ExploreResponse.Failed("Unknown campus."));
            return;
        }
        Zone zone = new Zone(zoneCentre, Difficulty.NORMAL.zoneRadius());
        boolean validTarget = map.isLandmark(targetBuildingId) && map.building(targetBuildingId)
                .map(building -> zone.contains(building.centre())).orElse(false);
        if (!validTarget) {
            output.present(new ExploreResponse.Failed("The practice target must be a landmark inside the zone."));
            return;
        }
        Expedition.ClueFor clue = Expedition.clueFor(map, zone, targetBuildingId);
        output.present(new ExploreResponse.PracticeClue(map.id(), clue.building().orElse(null),
                clue.text().orElse(null)));
    }
}
