package campus.application.explore;

import campus.domain.explore.CampusMap;
import campus.domain.explore.Expedition;

import java.time.Clock;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** Chooses a practice round (see {@link PracticeInputBoundary}). Practice is never scored or saved. */
public final class PracticeInteractor implements PracticeInputBoundary {
    private final CampusCatalog campuses;
    private final RandomGenerator random;
    private final Clock clock;
    private final ExploreOutputBoundary output;

    public PracticeInteractor(CampusCatalog campuses, RandomGenerator random, Clock clock,
                              ExploreOutputBoundary output) {
        this.campuses = Objects.requireNonNull(campuses);
        this.random = Objects.requireNonNull(random);
        this.clock = Objects.requireNonNull(clock);
        this.output = Objects.requireNonNull(output);
    }

    @Override
    public void practice(String campusId) {
        CampusMap map = campusId == null ? null : campuses.campus(campusId).orElse(null);
        if (map == null) {
            output.present(new ExploreResponse.Failed("Unknown campus."));
            return;
        }
        Expedition.Practice round;
        try {
            round = Expedition.practice(map, random, clock.instant());
        } catch (IllegalStateException exception) {
            output.present(new ExploreResponse.Failed("Could not set up a practice round. Please retry."));
            return;
        }
        output.present(new ExploreResponse.PracticeRound(map.id(), round.target().id(), round.zone().centre(),
                round.zone().radiusMetres(), round.start(), round.clue().building().orElse(null),
                round.clue().text().orElse(null)));
    }
}
