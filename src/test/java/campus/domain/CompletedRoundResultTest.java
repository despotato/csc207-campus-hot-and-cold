package campus.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CompletedRoundResultTest {

    @Test
    void rejectsNegativeDistance() {
        Landmark landmark = new Landmark(1, "Library", 43.66, -79.39);

        assertThrows(IllegalArgumentException.class,
                () -> new CompletedRoundResult.Attempt(landmark, -1));
    }

    @Test
    void rejectsBlankCampus() {
        Landmark answer = new Landmark(1, "Library", 43.66, -79.39);

        assertThrows(IllegalArgumentException.class,
                () -> new CompletedRoundResult(
                        UUID.randomUUID(), "", Instant.now(), answer,
                        List.of(new CompletedRoundResult.Attempt(answer, 0)),
                        true, Round.GUESS_LIMIT));
    }

    @Test
    void rejectsIncorrectScore() {
        Landmark answer = new Landmark(1, "Library", 43.66, -79.39);

        assertThrows(IllegalArgumentException.class,
                () -> new CompletedRoundResult(
                        UUID.randomUUID(), "Test campus", Instant.now(), answer,
                        List.of(new CompletedRoundResult.Attempt(answer, 0)),
                        true, 0));
    }
}