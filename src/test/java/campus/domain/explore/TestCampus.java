package campus.domain.explore;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/** Shared synthetic campus for tests outside this package. */
public final class TestCampus {
    public static final LocalDate DAILY_DATE = LocalDate.of(2026, 11, 25);

    private TestCampus() { }

    public static CampusMap map() {
        return ExpeditionTest.campus();
    }

    /** The same campus with one daily puzzle (Target Hall, zone at (1000, 75), start at the west end). */
    public static CampusMap withDaily() {
        CampusMap base = ExpeditionTest.campus();
        List<CampusMap.Building> buildings = new java.util.ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            buildings.add(base.building(id).orElseThrow());
        }
        return new CampusMap("test", "Test campus", ZoneOffset.UTC,
                Map.of(DAILY_DATE, new CampusMap.DailyPuzzle(1, ExpeditionTest.at(1000, 75), ExpeditionTest.START)),
                buildings, base.landmarks(), base.openSpace());
    }

    /** 100 m x 80 m: five tall buildings close together, so zones fit but no start is far enough away. */
    public static CampusMap tiny() {
        double[][] spots = {{30, 40}, {50, 40}, {70, 40}, {50, 15}, {50, 65}};
        String[] names = {"A Hall", "B Hall", "C Hall", null, null};
        List<CampusMap.Building> buildings = new java.util.ArrayList<>();
        List<List<List<GeoPoint>>> outlines = new java.util.ArrayList<>();
        for (int i = 0; i < spots.length; i++) {
            buildings.add(new CampusMap.Building(i + 1, names[i], at(spots[i][0], spots[i][1]), 11));
            outlines.add(ExpeditionTest.square(spots[i][0], spots[i][1], 4));
        }
        OpenSpace ground = new OpenSpace(at(0, 0), at(100, 80), 1.5, outlines);
        return new CampusMap("tiny", "Tiny campus", ZoneOffset.UTC, Map.of(), buildings,
                List.of(new CampusMap.CampusLandmark(1, 1, "A Hall", "Teaching", null)), ground);
    }

    /** A point {@code east} and {@code north} metres from the test campus origin. */
    public static GeoPoint at(double east, double north) {
        return ExpeditionTest.at(east, north);
    }
}
