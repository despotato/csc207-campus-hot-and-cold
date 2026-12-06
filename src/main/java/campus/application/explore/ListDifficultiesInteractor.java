package campus.application.explore;

import campus.domain.explore.Difficulty;

import java.util.Objects;

/** Supplies the supported difficulty presets without exposing mutable domain state. */
public final class ListDifficultiesInteractor implements ListDifficultiesInputBoundary {
    private final ListDifficultiesOutputBoundary output;

    public ListDifficultiesInteractor(ListDifficultiesOutputBoundary output) {
        this.output = Objects.requireNonNull(output);
    }

    @Override
    public void execute() {
        output.present(Difficulty.presets());
    }
}
