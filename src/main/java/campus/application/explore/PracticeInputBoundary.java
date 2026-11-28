package campus.application.explore;

/**
 * Use case: a guided practice round, chosen by the rules here and played by the page on its own copy of them. The page
 * never learns which building a clue photo shows, so it can't make its own practice clue; and it can't ask for the
 * clue of a zone it picked, which would let a script match a real round's photo to its zone.
 */
public interface PracticeInputBoundary {
    void practice(String campusId);
}
