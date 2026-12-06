package campus.application.explore;

import campus.domain.explore.Difficulty;

import java.util.List;

/** Presents the selectable round presets. */
@FunctionalInterface
public interface ListDifficultiesOutputBoundary {
    void present(List<Difficulty> difficulties);
}
