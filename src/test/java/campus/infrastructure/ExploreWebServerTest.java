package campus.infrastructure;

import campus.adapters.explore.ExploreController;
import campus.adapters.explore.ExplorePresenter;
import campus.application.explore.CheckTemperatureInteractor;
import campus.application.explore.ChooseHintInteractor;
import campus.application.explore.ExpeditionSession;
import campus.application.explore.GuessBuildingInteractor;
import campus.application.explore.ExpeditionResultRepository;
import campus.application.explore.LandmarkInfoGateway;
import campus.application.explore.RoundFinisher;
import campus.application.explore.MoveInteractor;
import campus.application.explore.StartExpeditionInteractor;
import campus.application.explore.TravelInteractor;
import campus.domain.explore.TestCampus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ExploreWebServerTest {
    private ExploreWebServer server;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach void start() throws Exception {
        var session = new ExpeditionSession();
        var presenter = new ExplorePresenter();
        var clock = Clock.systemUTC();
        var finisher = new RoundFinisher(LandmarkInfoGateway.NONE, ExpeditionResultRepository.DISABLED, clock);
        var controller = new ExploreController(
                new StartExpeditionInteractor(new campus.application.explore.CampusCatalog() {
                    @Override public java.util.List<String> campusIds() { return java.util.List.of("test"); }
                    @Override public java.util.Optional<campus.domain.explore.CampusMap> campus(String id) {
                        return java.util.Optional.of(TestCampus.map());
                    }
                }, (campus, date) -> true, new Random(1), clock, session, presenter),
                new MoveInteractor(clock, session, presenter), new TravelInteractor(clock, session, presenter), new CheckTemperatureInteractor(clock, session, finisher, presenter),
                new ChooseHintInteractor(session, presenter), new GuessBuildingInteractor(session, finisher, presenter),
                presenter);
        server = new ExploreWebServer(controller, new PackCatalog(), 0, null);
    }

    @AfterEach void stop() {
        server.close();
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder post(String action, String body) {
        return HttpRequest.newBuilder(server.address().resolve("/api/" + action))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
    }

    @Test void servesThePageAndPackOnLoopback() throws Exception {
        assertEquals("127.0.0.1", server.address().getHost());
        var page = send(HttpRequest.newBuilder(server.address()));
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("Campus Hot"));
        var index = send(HttpRequest.newBuilder(server.address().resolve("/packs/index.json")));
        assertTrue(index.body().contains("\"st-george.json\""));
        assertTrue(index.body().contains("\"uwaterloo.json\""));
        var pack = send(HttpRequest.newBuilder(server.address().resolve("/packs/st-george.json")));
        assertEquals(200, pack.statusCode());
        assertTrue(pack.body().contains("\"landmarks\""));
        assertFalse(pack.body().contains("\"daily\""), "the daily schedule (every day's target) stays in Java");
        assertFalse(pack.body().contains("\"cluePhotos\""), "which building each photo shows stays in Java");
        assertFalse(pack.body().contains("\"dailyCodes\""), "nor the encoded schedule");
        var waterloo = send(HttpRequest.newBuilder(server.address().resolve("/packs/uwaterloo.json")));
        assertEquals(200, waterloo.statusCode());
        assertTrue(waterloo.body().contains("\"Dana Porter Library\""));
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/packs/secret.json"))).statusCode(),
                "only packs listed in the index are served");
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/secret"))).statusCode());
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/packs/clues/st-george/1.jpg")))
                .statusCode(), "a photo that isn't stored");
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/packs/clues/../index.html")))
                .statusCode(), "only clue photo paths");
        var sound = send(HttpRequest.newBuilder(server.address().resolve("/sounds/test-slot.mp3")));
        assertEquals(200, sound.statusCode(), "a sound slot with a file is served");
        assertEquals("audio/mpeg", sound.headers().firstValue("Content-Type").orElseThrow());
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/sounds/zone-found.mp3"))).statusCode(),
                "a slot without its file yet is simply missing (the page stays silent)");
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/sounds/../index.html"))).statusCode());
        assertEquals(404, send(HttpRequest.newBuilder(server.address().resolve("/sounds/Zone.wav"))).statusCode(),
                "only lower-case .mp3 slot names");
        var debug = send(HttpRequest.newBuilder(server.address().resolve("/api/debug")));
        assertNotEquals(200, debug.statusCode(), "debug info is off unless explicitly enabled");
        assertFalse(debug.body().contains("zone"));
    }

    @Test void playsThroughTheJsonApi() throws Exception {
        var started = send(post("start", "{}"));
        assertEquals(200, started.statusCode());
        assertEquals("started", Json.object(Json.parse(started.body())).get("type"));
        String round = (String) Json.object(Json.parse(started.body())).get("roundId");
        var checked = send(post("check", "{\"round\":\"" + round + "\"}"));
        assertEquals("checked", Json.object(Json.parse(checked.body())).get("type"));
    }

    @Test void rejectsCrossSiteAndMalformedRequests() throws Exception {
        assertEquals(403, send(post("start", "{}").header("Origin", "https://evil.example")).statusCode());
        assertEquals(403, send(HttpRequest.newBuilder(server.address().resolve("/api/start"))
                .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString("{}"))).statusCode(),
                "simple cross-site form posts can't reach the API");
        assertEquals(405, send(HttpRequest.newBuilder(server.address().resolve("/api/start"))).statusCode());
        assertEquals(400, send(post("start", "{not json")).statusCode());
        assertEquals(400, send(post("start", "[".repeat(8000) + "]".repeat(8000))).statusCode(),
                "deep nesting is refused instead of overflowing the stack");
        assertEquals(413, send(post("start", "{\"x\":\"" + "a".repeat(20_000) + "\"}")).statusCode());
        var raw = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.address().getPort() + "/"));
        assertEquals(200, send(raw).statusCode());
    }

    @Test void packsAreGzippedAndRevalidatedNotDownloadedAgain() throws Exception {
        var pack = server.address().resolve("/packs/st-george.json");
        var zipped = HttpClient.newHttpClient().send(HttpRequest.newBuilder(pack).header("Accept-Encoding", "gzip").build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, zipped.statusCode());
        assertEquals("gzip", zipped.headers().firstValue("Content-Encoding").orElseThrow());
        String json = new String(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(zipped.body()))
                .readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(json.startsWith("{") && json.contains("\"landmarks\""));
        assertTrue(zipped.body().length * 3 < json.length(), "compressed to under a third");
        String etag = zipped.headers().firstValue("ETag").orElseThrow();
        var again = send(HttpRequest.newBuilder(pack).header("If-None-Match", etag));
        assertEquals(304, again.statusCode(), "the browser's copy is current: no body");
        assertEquals(200, send(HttpRequest.newBuilder(pack)).statusCode(), "without gzip or a tag: the plain pack");
    }

    @Test void rejectsForeignHostHeaders() throws Exception {
        // DNS rebinding sends a foreign Host header to the local port.
        try (var socket = new java.net.Socket("127.0.0.1", server.address().getPort())) {
            socket.getOutputStream().write(("GET / HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n")
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            String status = new String(socket.getInputStream().readNBytes(12), java.nio.charset.StandardCharsets.US_ASCII);
            assertEquals("HTTP/1.1 403", status);
        }
    }

}
