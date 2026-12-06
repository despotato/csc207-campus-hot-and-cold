package campus.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Constructor defaults and validation of the classic-mode round. */
class RoundEdgeCaseTest {
    private static final Landmark ROBARTS = new Landmark(1, "Robarts Library", 43.6645, -79.3996);
    private static final Landmark HART_HOUSE = new Landmark(2, "Hart House", 43.6640, -79.3946);

    @Test void aRoundNeedsACampusName() {
        assertThrows(IllegalArgumentException.class,
                () -> new Round(new Campus(" ", List.of()), List.of(ROBARTS, HART_HOUSE), ROBARTS));
    }

    @Test void aLandmarkShowsAsItsName() {
        assertEquals("Robarts Library", ROBARTS.toString());
    }
}
