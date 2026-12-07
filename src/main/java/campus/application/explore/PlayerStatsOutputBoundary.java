package campus.application.explore;

public interface PlayerStatsOutputBoundary {
    void presentStats(PlayerRecord record);

    void presentFailure(String message);
}
