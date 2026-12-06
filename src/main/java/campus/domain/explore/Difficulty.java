package campus.domain.explore;

/**
 * Round settings chosen before an expedition starts.
 *
 * <p>Presets are shared by the Java app and the static web build. Daily rounds always use NORMAL.
 */
public record Difficulty(String name, int checks, double zoneRadius, double minStartDistance,
                         double maxStartDistance) {
    public static final Difficulty NORMAL = new Difficulty("normal", 6, 90, 450, 900);
    public static final Difficulty EASY = new Difficulty("easy", 8, 130, 250, 600);
    public static final Difficulty HARD = new Difficulty("hard", 4, 75, 475, 800);
    private static final java.util.List<Difficulty> PRESETS = java.util.List.of(EASY, NORMAL, HARD);

    /** All selectable presets in title-screen order. */
    public static java.util.List<Difficulty> presets() {
        return PRESETS;
    }

    public Difficulty {
        if (name == null || name.isBlank() || checks < 0 || !(zoneRadius > 0)
                || !(minStartDistance > zoneRadius) || !(maxStartDistance >= minStartDistance)) {
            throw new IllegalArgumentException("Invalid difficulty settings.");
        }
    }

    /**
     * These settings with the zone grown by {@code extra} metres (where a zone of the normal size offers no real
     * choice). The starts move out by as much, so the walk to the zone's edge stays the same.
     */
    public Difficulty grownBy(double extra) {
        return extra == 0 ? this
                : new Difficulty(name, checks, zoneRadius + extra, minStartDistance + extra, maxStartDistance + extra);
    }

    /** Looks up a preset by name; unknown names are rejected so the browser can't invent settings. */
    public static Difficulty named(String name) {
        if (name != null) {
            for (Difficulty preset : PRESETS) {
                if (preset.name().equalsIgnoreCase(name)) {
                    return preset;
                }
            }
        }
        throw new IllegalArgumentException("Unknown difficulty: " + name);
    }
}
