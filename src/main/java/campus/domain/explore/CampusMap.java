package campus.domain.explore;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A playable campus: its buildings, the landmarks that can be targets, and the open ground to walk on. */
public final class CampusMap {
    /** The largest campus zone radius allowed: a zone much bigger than this is no longer a short search. */
    public static final double MAX_ZONE_RADIUS = 150;

    private final String id;
    private final String name;
    private final java.time.ZoneId timezone;
    private final Map<java.time.LocalDate, DailyPuzzle> daily;
    private final Map<Integer, Building> buildings;
    private final List<CampusLandmark> landmarks;
    private final Set<Integer> cluePhotos;
    private final OpenSpace openSpace;
    private final Set<Integer> landmarkBuildings;
    private final double zoneRadius;
    private volatile StartGround startGround;

    /**
     * Open ground every third grid cell, where random rounds may start, with each spot's distance from campus
     * ({@link #metresFromCampus}). Computing those distances is the slow part of setting up a round, so it's done once.
     */
    public record StartGround(List<GeoPoint> points, double[] metresFromCampus) { }

    /**
     * A building as players see it. {@code material} is its facade (brick, stone, glass or concrete); the
     * history fields come from OpenStreetMap and may be null.
     */
    public record Building(int id, String name, GeoPoint centre, double height, String material, boolean courtyard,
                           Integer built, String architect, String formerName) {
        public Building {
            Objects.requireNonNull(centre);
            if (id <= 0) {
                throw new IllegalArgumentException("Building IDs must be positive.");
            }
            material = material == null ? "brick" : material;
        }

        public Building(int id, String name, GeoPoint centre, double height) {
            this(id, name, centre, height, "brick", false, null, null, null);
        }
    }

    /**
     * A building that can be the hidden target. {@code facts} are reviewed facts about it (name blanked), best known
     * first then historical, stored in the campus pack so every player sees the same hints.
     */
    /**
     * A possible target. {@code facts}: reviewed hint facts, best known first. {@code services}: what students go
     * there for, from the services mapped inside it (e.g. "coffee", "the bookstore"), never naming them.
     */
    public record CampusLandmark(int id, int buildingId, String name, String category, String wikipediaTitle,
                                 List<String> facts, List<String> services) {
        public CampusLandmark {
            if (id <= 0 || name == null || name.isBlank() || category == null || category.isBlank()) {
                throw new IllegalArgumentException("A landmark needs an ID, name, and category.");
            }
            facts = facts == null ? List.of() : List.copyOf(facts);
            services = services == null ? List.of() : List.copyOf(services);
        }

        public CampusLandmark(int id, int buildingId, String name, String category, String wikipediaTitle,
                              List<String> facts) {
            this(id, buildingId, name, category, wikipediaTitle, facts, List.of());
        }

        public CampusLandmark(int id, int buildingId, String name, String category, String wikipediaTitle) {
            this(id, buildingId, name, category, wikipediaTitle, List.of());
        }
    }

    /**
     * Landmarks that make good targets: ones with a real fact or recorded history for the hard hint. If a campus
     * has none (e.g. in tests), every landmark qualifies.
     */
    public List<CampusLandmark> targets() {
        List<CampusLandmark> good = landmarks.stream().filter(landmark -> !landmark.facts().isEmpty()
                || hasHistory(buildingOf(landmark))).toList();
        return good.isEmpty() ? landmarks : good;
    }

    private static boolean hasHistory(Building building) {
        return building.formerName() != null || building.built() != null || building.architect() != null;
    }

    /** Today's shared puzzle: everyone playing the daily on this date gets the same target, zone and start. */
    public record DailyPuzzle(int landmarkId, GeoPoint zoneCentre, GeoPoint start) {
        public DailyPuzzle {
            Objects.requireNonNull(zoneCentre);
            Objects.requireNonNull(start);
        }
    }

    public CampusMap(String name, List<Building> buildings, List<CampusLandmark> landmarks, OpenSpace openSpace) {
        this("campus", name, java.time.ZoneOffset.UTC, Map.of(), buildings, landmarks, openSpace);
    }

    public CampusMap(String id, String name, java.time.ZoneId timezone, Map<java.time.LocalDate, DailyPuzzle> daily,
                     List<Building> buildings, List<CampusLandmark> landmarks, OpenSpace openSpace) {
        this(id, name, timezone, daily, buildings, landmarks, openSpace, Set.of());
    }

    /** {@code cluePhotos}: buildings with a stored street photo, shown as the start-of-round clue. */
    public CampusMap(String id, String name, java.time.ZoneId timezone, Map<java.time.LocalDate, DailyPuzzle> daily,
                     List<Building> buildings, List<CampusLandmark> landmarks, OpenSpace openSpace,
                     Set<Integer> cluePhotos) {
        this(id, name, timezone, daily, buildings, landmarks, openSpace, cluePhotos, Difficulty.NORMAL.zoneRadius());
    }

    /**
     * {@code zoneRadius}: this campus's normal zone radius. Spread-out campuses (big buildings far apart) need a bigger
     * zone than {@link Difficulty#NORMAL}'s to hold a real choice of buildings; see {@link Difficulty#on(CampusMap)}.
     */
    public CampusMap(String id, String name, java.time.ZoneId timezone, Map<java.time.LocalDate, DailyPuzzle> daily,
                     List<Building> buildings, List<CampusLandmark> landmarks, OpenSpace openSpace,
                     Set<Integer> cluePhotos, double zoneRadius) {
        if (id == null || id.isBlank() || name == null || name.isBlank() || landmarks.isEmpty()) {
            throw new IllegalArgumentException("A campus needs an ID, a name and landmarks.");
        }
        if (!(zoneRadius >= Difficulty.NORMAL.zoneRadius() && zoneRadius <= MAX_ZONE_RADIUS)) {
            throw new IllegalArgumentException("A campus zone radius must be between "
                    + (int) Difficulty.NORMAL.zoneRadius() + " and " + (int) MAX_ZONE_RADIUS + " metres.");
        }
        this.zoneRadius = zoneRadius;
        this.id = id;
        this.timezone = Objects.requireNonNull(timezone);
        this.daily = Map.copyOf(daily);
        this.name = name;
        this.buildings = buildings.stream().collect(Collectors.toUnmodifiableMap(Building::id, Function.identity()));
        this.landmarks = List.copyOf(landmarks);
        this.openSpace = Objects.requireNonNull(openSpace);
        this.cluePhotos = Set.copyOf(cluePhotos);
        this.landmarkBuildings = landmarks.stream().map(CampusLandmark::buildingId)
                .collect(Collectors.toUnmodifiableSet());
        for (CampusLandmark landmark : landmarks) {
            if (!this.buildings.containsKey(landmark.buildingId())) {
                throw new IllegalArgumentException("Landmark " + landmark.name() + " has no building.");
            }
        }
    }

    public String id() {
        return id;
    }

    /** This campus's normal zone radius in metres (90 unless its buildings are too spread out for that). */
    public double zoneRadius() {
        return zoneRadius;
    }

    public String name() {
        return name;
    }

    /** The campus's local time zone, which decides when the daily puzzle changes. */
    public java.time.ZoneId timezone() {
        return timezone;
    }

    public Optional<DailyPuzzle> dailyPuzzle(java.time.LocalDate date) {
        return Optional.ofNullable(daily.get(date));
    }

    public Optional<CampusLandmark> landmark(int id) {
        return landmarks.stream().filter(landmark -> landmark.id() == id).findFirst();
    }

    public List<CampusLandmark> landmarks() {
        return landmarks;
    }

    /** Where players can walk: everywhere on campus outside buildings. */
    public OpenSpace openSpace() {
        return openSpace;
    }

    public Optional<Building> building(int id) {
        return Optional.ofNullable(buildings.get(id));
    }

    public Building buildingOf(CampusLandmark landmark) {
        return buildings.get(landmark.buildingId());
    }

    /**
     * How far {@code point} is from the nearest campus landmark building, in metres. The pack's bounds also take in
     * the surrounding city, so this is how rounds tell campus ground from a street several blocks away.
     */
    public double metresFromCampus(GeoPoint point) {
        return landmarks.stream().mapToDouble(landmark -> buildingOf(landmark).centre().distanceTo(point))
                .min().orElse(Double.POSITIVE_INFINITY);
    }

    /** Whether the building has a stored street photo for the start-of-round clue. */
    public boolean hasCluePhoto(int buildingId) {
        return cluePhotos.contains(buildingId);
    }

    /** Whether the building is a landmark's (a possible target). */
    public boolean isLandmark(int buildingId) {
        return landmarkBuildings.contains(buildingId);
    }

    /** See {@link StartGround}; computed on first use. */
    public StartGround startGround() {
        StartGround ground = startGround;
        if (ground == null) {
            List<GeoPoint> points = openSpace.openCells(3);
            ground = new StartGround(points, points.stream().mapToDouble(this::metresFromCampus).toArray());
            startGround = ground;
        }
        return ground;
    }

    /** Buildings whose centre lies inside the zone: the choices for stage two. */
    public List<Building> buildingsIn(Zone zone) {
        return buildings.values().stream().filter(building -> zone.contains(building.centre()))
                .sorted((a, b) -> Integer.compare(a.id(), b.id())).toList();
    }
}
