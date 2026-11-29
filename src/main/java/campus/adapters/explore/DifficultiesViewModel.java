package campus.adapters.explore;

import java.util.Map;

/** HTTP-ready list of difficulty presets. */
public record DifficultiesViewModel(int status, Map<String, Object> body) {
    public DifficultiesViewModel {
        body = Map.copyOf(body);
    }
}
