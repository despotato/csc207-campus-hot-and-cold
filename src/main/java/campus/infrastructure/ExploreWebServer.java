package campus.infrastructure;

import campus.adapters.explore.ExploreController;
import campus.adapters.explore.ExploreViewModel;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Serves the 3D explore page, the campus pack, and a JSON API to the explore controller.
 * Listens on 127.0.0.1 only, and accepts game actions only as same-origin JSON POSTs.
 */
public final class ExploreWebServer implements AutoCloseable {
    static final String PAGE = "/campus/explore/index.html";
    private static final int MAX_BODY = 16 * 1024;
    private static final String JSON_TYPE = "application/json; charset=utf-8";
    /** Start-of-round clue photos stored with the packs: /packs/clues/<campus>/<building>.jpg, nothing else. */
    private static final java.util.regex.Pattern CLUE_PHOTO =
            java.util.regex.Pattern.compile("/packs/clues/[a-z0-9-]{1,40}/\\d{1,12}\\.jpg");

    /** Sound effects shipped with the page: /sounds/<slot>.mp3 (docs/SOUND_EFFECTS.md), nothing else. */
    private static final java.util.regex.Pattern SOUND =
            java.util.regex.Pattern.compile("/sounds/[a-z0-9-]{1,40}\\.mp3");

    private final HttpServer server;
    private final ExecutorService executor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "explore-web");
        thread.setDaemon(true);
        return thread;
    });
    private final ExploreController controller;
    private final PackCatalog packs;
    private final Supplier<Map<String, Object>> debug;
    /** Packs as sent: they never change while the app runs, so each is compressed and tagged once. */
    private final Map<String, Encoded> encodedPacks = new java.util.concurrent.ConcurrentHashMap<>();

    /** A response body with its gzip form and an ETag, so reloads revalidate instead of downloading it again. */
    private record Encoded(byte[] plain, byte[] gzip, String etag) {
        static Encoded of(byte[] plain) {
            try {
                var out = new java.io.ByteArrayOutputStream(plain.length / 4);
                try (var zip = new java.util.zip.GZIPOutputStream(out)) {
                    zip.write(plain);
                }
                byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(plain);
                return new Encoded(plain, out.toByteArray(),
                        "W/\"" + java.util.HexFormat.of().formatHex(digest, 0, 12) + "\"");   // weak: same for gzip
            } catch (IOException | java.security.NoSuchAlgorithmException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    /**
     * @param debug optional supplier of round internals for automated visual tests; pass null in play.
     */
    public ExploreWebServer(ExploreController controller, PackCatalog packs, int port,
                            Supplier<Map<String, Object>> debug) throws IOException {
        this.controller = Objects.requireNonNull(controller);
        this.packs = Objects.requireNonNull(packs);
        this.debug = debug;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.setExecutor(executor);
        server.createContext("/", this::route);
        server.start();
    }

    public URI address() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    private void route(HttpExchange exchange) throws IOException {
        try (exchange) {
            String host = exchange.getRequestHeaders().getFirst("Host");
            String expectedHost = "127.0.0.1:" + server.getAddress().getPort();
            String localhost = "localhost:" + server.getAddress().getPort();
            if (!expectedHost.equals(host) && !localhost.equals(host)) {
                send(exchange, 403, "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8));
                return;
            }
            try {
                dispatch(exchange, host);
            } catch (RuntimeException unexpected) {
                // A bug must still answer (the page shows the error) rather than drop the connection.
                json(exchange, 500, Map.of("type", "error", "error", "Something went wrong. Please retry."));
            }
        }
    }

    private void dispatch(HttpExchange exchange, String host) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
            sendEncoded(exchange, "text/html; charset=utf-8", Encoded.of(page()), false);
        } else if ("GET".equals(method) && path.startsWith("/packs/")) {
            packFile(exchange, path);
        } else if ("GET".equals(method) && SOUND.matcher(path).matches()) {
            soundFile(exchange, path);
        } else if ("GET".equals(method) && "/api/debug".equals(path) && debug != null) {
            json(exchange, 200, debug.get());
        } else if (path.startsWith("/api/")) {
            api(exchange, path.substring("/api/".length()), "http://" + host);
        } else {
            send(exchange, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A sound effect file, if that slot has one yet (the page stays silent for missing ones). */
    private void soundFile(HttpExchange exchange, String path) throws IOException {
        try (InputStream sound = ExploreWebServer.class.getResourceAsStream("/campus/explore" + path)) {
            if (sound == null) {
                send(exchange, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
            } else {
                send(exchange, 200, "audio/mpeg", sound.readAllBytes());
            }
        }
    }

    /** The pack index, a listed pack, or a stored clue photo; anything else under /packs/ is not found. */
    private void packFile(HttpExchange exchange, String path) throws IOException {
        if ("/packs/index.json".equals(path)) {
            sendEncoded(exchange, JSON_TYPE, Encoded.of(packs.rawIndex().getBytes(StandardCharsets.UTF_8)), true);
            return;
        }
        if (CLUE_PHOTO.matcher(path).matches()) {
            try (InputStream photo = ExploreWebServer.class.getResourceAsStream("/campus" + path)) {
                if (photo != null) {
                    send(exchange, 200, "image/jpeg", photo.readAllBytes());
                    return;
                }
            }
        }
        String file = path.substring("/packs/".length());
        var pack = packs.rawPack(file);
        if (pack.isPresent()) {
            Encoded encoded = encodedPacks.computeIfAbsent(file,
                    ignored -> Encoded.of(pack.get().getBytes(StandardCharsets.UTF_8)));
            sendEncoded(exchange, JSON_TYPE, encoded, true);
        } else {
            send(exchange, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
        }
    }

    private void api(HttpExchange exchange, String action, String ownOrigin) throws IOException {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (!"POST".equals(exchange.getRequestMethod())) {
            json(exchange, 405, Map.of("type", "error", "error", "Use POST."));
            return;
        }
        if ((origin != null && !origin.equals(ownOrigin))
                || type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
            json(exchange, 403, Map.of("type", "error", "error", "Forbidden."));
            return;
        }
        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            json(exchange, 413, Map.of("type", "error", "error", "Request too large."));
            return;
        }
        Map<String, Object> fields;
        try {
            String text = new String(body, StandardCharsets.UTF_8).strip();
            fields = text.isEmpty() ? Map.of() : Json.object(Json.parse(text));
        } catch (IllegalArgumentException exception) {
            json(exchange, 400, Map.of("type", "error", "error", "Invalid JSON."));
            return;
        }
        ExploreViewModel model = controller.handle(action, fields);
        json(exchange, model.status(), model.body());
    }

    private static byte[] page() throws IOException {
        // Development only: -Dcampus.explore.pageFile=src/main/resources/campus/explore/index.html serves edits live.
        String file = System.getProperty("campus.explore.pageFile");
        if (file != null) {
            return java.nio.file.Files.readAllBytes(java.nio.file.Path.of(file));
        }
        try (InputStream in = ExploreWebServer.class.getResourceAsStream(PAGE)) {
            if (in == null) {
                throw new IOException("Explore page missing from the build.");
            }
            return in.readAllBytes();
        }
    }

    private static void json(HttpExchange exchange, int status, Map<String, Object> body) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Sends a text body gzipped when the browser accepts it. {@code revalidate}: the browser may keep it but must ask
     * first, and gets 304 Not Modified (no body) when its copy is current; otherwise it is never stored.
     */
    private static void sendEncoded(HttpExchange exchange, String type, Encoded body, boolean revalidate)
            throws IOException {
        var headers = exchange.getResponseHeaders();
        String accept = exchange.getRequestHeaders().getFirst("Accept-Encoding");
        boolean gzip = accept != null && accept.toLowerCase(java.util.Locale.ROOT).contains("gzip");
        if (revalidate && body.etag().equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
            headers.set("ETag", body.etag());
            headers.set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(304, -1);
            return;
        }
        headers.set("Content-Type", type);
        headers.set("Cache-Control", revalidate ? "no-cache" : "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Vary", "Accept-Encoding");
        if (revalidate) {
            headers.set("ETag", body.etag());
        }
        byte[] bytes = gzip ? body.gzip() : body.plain();
        if (gzip) {
            headers.set("Content-Encoding", "gzip");
        }
        exchange.sendResponseHeaders(200, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
