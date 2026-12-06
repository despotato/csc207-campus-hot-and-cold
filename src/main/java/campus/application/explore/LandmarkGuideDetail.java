package campus.application.explore;

import java.util.List;

/** Reviewed campus facts and a best-effort public summary for one guide entry. */
public record LandmarkGuideDetail(LandmarkGuideEntry landmark, List<String> facts,
                                  ExploreResponse.LandmarkSummary summary) {
    public LandmarkGuideDetail {
        facts = List.copyOf(facts);
    }
}
