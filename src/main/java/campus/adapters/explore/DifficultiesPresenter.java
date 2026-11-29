package campus.adapters.explore;

import campus.application.explore.ListDifficultiesOutputBoundary;
import campus.domain.explore.Difficulty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts domain presets into the small JSON view model needed by the browser. */
public final class DifficultiesPresenter implements ListDifficultiesOutputBoundary {
    private DifficultiesViewModel viewModel = new DifficultiesViewModel(200,
            Map.of("type", "difficulties", "difficulties", List.of()));

    @Override
    public void present(List<Difficulty> difficulties) {
        List<Map<String, Object>> options = difficulties.stream().map(difficulty -> {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("name", difficulty.name());
            option.put("checks", difficulty.checks());
            option.put("zoneRadius", difficulty.zoneRadius());
            option.put("minStartDistance", difficulty.minStartDistance());
            option.put("maxStartDistance", difficulty.maxStartDistance());
            return Map.copyOf(option);
        }).toList();
        viewModel = new DifficultiesViewModel(200, Map.of("type", "difficulties", "difficulties", options));
    }

    public DifficultiesViewModel viewModel() {
        return viewModel;
    }
}
