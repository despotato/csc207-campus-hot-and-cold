package campus.application.explore;

import campus.adapters.explore.DifficultiesPresenter;
import campus.domain.explore.Difficulty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ListDifficultiesInteractorTest {
    @Test void listsEveryPresetAndItsSettingsForTheBrowser() {
        DifficultiesPresenter presenter = new DifficultiesPresenter();
        new ListDifficultiesInteractor(presenter).execute();

        assertEquals(200, presenter.viewModel().status());
        assertEquals("difficulties", presenter.viewModel().body().get("type"));
        var choices = (java.util.List<?>) presenter.viewModel().body().get("difficulties");
        assertEquals(Difficulty.presets().size(), choices.size());
        assertEquals("easy", ((java.util.Map<?, ?>) choices.getFirst()).get("name"));
        assertEquals(8, ((java.util.Map<?, ?>) choices.getFirst()).get("checks"));
        assertEquals("normal", ((java.util.Map<?, ?>) choices.get(1)).get("name"));
        assertEquals("hard", ((java.util.Map<?, ?>) choices.get(2)).get("name"));
    }
}
