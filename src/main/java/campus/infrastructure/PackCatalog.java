package campus.infrastructure;

import campus.adapters.explore.CluePhotoViews;
import campus.application.explore.CampusCatalog;
import campus.domain.explore.CampusMap;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Campuses listed in {@code /campus/packs/index.json}; each pack is loaded the first time it is played.
 * To add a university, build its pack with tools/build_pack.py and add an entry to the index.
 */
public final class PackCatalog implements CampusCatalog, CluePhotoViews {
    public static final String INDEX = "/campus/packs/index.json";

    private final Map<String, String> files = new LinkedHashMap<>();
    private final Map<String, CampusMap> loaded = new ConcurrentHashMap<>();
    private final Map<String, String> served = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, Map<String, Object>>> clueViews = new ConcurrentHashMap<>();

    public PackCatalog() throws IOException {
        Map<String, Object> index = Json.object(Json.parse(CampusPackLoader.raw(INDEX)));
        for (Object item : Json.array(index.get("campuses"))) {
            Map<String, Object> campus = Json.object(item);
            String file = (String) campus.get("file");
            if (file == null || !file.matches("[a-z0-9-]+\\.json")) {
                throw new IOException("Invalid campus pack file name: " + file);
            }
            files.put((String) campus.get("id"), file);
        }
        if (files.isEmpty()) {
            throw new IOException("No campuses in " + INDEX);
        }
    }

    @Override
    public List<String> campusIds() {
        return List.copyOf(files.keySet());
    }

    @Override
    public Optional<CampusMap> campus(String id) {
        String file = files.get(id);
        if (file == null) {
            return Optional.empty();
        }
        return Optional.of(loaded.computeIfAbsent(id, key -> {
            try {
                return CampusPackLoader.load("/campus/packs/" + file);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }));
    }

    /**
     * A listed pack file as served to the browser, or empty if it isn't in the index. The daily schedule is removed
     * (it names every day's target; Java alone decides today's daily) and so is the clue photo list (it says which
     * building each photo shows, which would place the zone; rounds send the photo itself, see {@link #view}).
     */
    public Optional<String> rawPack(String file) throws IOException {
        if (!files.containsValue(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(served.computeIfAbsent(file, name -> {
                try {
                    Map<String, Object> pack = new LinkedHashMap<>(
                            Json.object(Json.parse(CampusPackLoader.raw("/campus/packs/" + name))));
                    pack.remove("daily");
                    pack.remove("dailyCodes");   // encoded, but still the answers: Java decides the daily
                    pack.remove("cluePhotos");
                    return Json.write(pack);
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            }));
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    /** Street View settings without the camera's location, or a stored photo inlined as image data, plus its credit. */
    @Override
    public Optional<Map<String, Object>> view(String campusId, int buildingId) {
        String file = campusId == null ? null : files.get(campusId);
        if (file == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(clueViews.computeIfAbsent(campusId, id -> {
            try {
                return clueViews(file);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }).get(buildingId));
    }

    private static Map<Integer, Map<String, Object>> clueViews(String file) throws IOException {
        Map<String, Object> pack = Json.object(Json.parse(CampusPackLoader.raw("/campus/packs/" + file)));
        Map<Integer, Map<String, Object>> views = new java.util.HashMap<>();
        if (!(pack.get("cluePhotos") instanceof List<?> photos)) {
            return views;
        }
        for (Object item : photos) {
            Map<String, Object> photo = Json.object(item);
            Map<String, Object> view = new LinkedHashMap<>();
            if (photo.get("pano") instanceof String pano) {
                view.put("pano", pano);
                for (String key : List.of("heading", "pitch", "fov", "taken")) {
                    if (photo.get(key) != null) {
                        view.put(key, photo.get(key));
                    }
                }
            } else if (photo.get("file") instanceof String image && image.matches("clues/[a-z0-9-]+/\\d+\\.jpg")) {
                try (var in = PackCatalog.class.getResourceAsStream("/campus/packs/" + image)) {
                    if (in == null) {
                        continue;
                    }
                    view.put("src", "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(
                            in.readAllBytes()));
                }
                view.put("credit", photo.get("credit"));
            } else {
                continue;
            }
            views.put((int) Json.number(photo.get("building")), view);
        }
        return views;
    }

    public String rawIndex() throws IOException {
        return CampusPackLoader.raw(INDEX);
    }
}
