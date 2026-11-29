package campus.adapters.explore;

import java.util.Map;

/** JSON-ready campus-guide response. */
public record CampusGuideViewModel(int status, Map<String, Object> body) {
    public CampusGuideViewModel {
        body = Map.copyOf(body);
    }
}
