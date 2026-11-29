package campus.application.explore;

import campus.domain.explore.GeoPoint;

/** A guide-list item that is safe to show before a round starts. */
public record LandmarkGuideEntry(int landmarkId, String name, String category, int buildingId, GeoPoint centre) { }
