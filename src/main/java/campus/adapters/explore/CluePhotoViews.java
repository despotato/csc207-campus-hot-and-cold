package campus.adapters.explore;

import java.util.Map;
import java.util.Optional;

/**
 * What the page needs to show a building's clue photo, without saying which building it is: Street View camera settings
 * (no location), or a stored photo's image data and credit. The page never learns which building a photo shows, so it
 * can't look the zone up from the photo.
 */
public interface CluePhotoViews {
    CluePhotoViews NONE = (campusId, buildingId) -> Optional.empty();

    Optional<Map<String, Object>> view(String campusId, int buildingId);
}
