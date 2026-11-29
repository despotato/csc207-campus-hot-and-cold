package campus.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads a pack's encoded daily schedule ({@code dailyCodes}; tools/daily_codes.py writes it, the page's packDaily
 * reads it too). Each date's puzzle is JSON XOR-ed with a keystream from the campus and date, under a hashed key, so
 * the answers can't be read in the repository, the jar or the browser. Obfuscation, not secrecy: the app runs on the
 * player's own machine.
 */
final class DailyCodes {
    /** The dates a schedule may cover (tools/daily_codes.py FIRST..LAST). */
    static final LocalDate FIRST = LocalDate.of(2026, 1, 1);
    static final LocalDate LAST = LocalDate.of(2031, 12, 31);

    private DailyCodes() { }

    /** The plain schedule (date to puzzle JSON object). Every code must decode to a date in range. */
    static Map<LocalDate, Object> decode(String campusId, Map<String, Object> codes) {
        Map<LocalDate, Object> daily = new LinkedHashMap<>();
        for (LocalDate date = FIRST; !date.isAfter(LAST); date = date.plusDays(1)) {
            if (codes.get(key(campusId, date)) instanceof String code) {
                byte[] data = xor(campusId, date, Base64.getDecoder().decode(code));
                daily.put(date, Json.parse(new String(data, StandardCharsets.US_ASCII)));
            }
        }
        if (daily.size() != codes.size()) {
            throw new IllegalArgumentException(campusId + ": daily codes outside " + FIRST + ".." + LAST);
        }
        return daily;
    }

    static String key(String campusId, LocalDate date) {
        return String.format("%08x", fnv(campusId + "|" + date + "|day"));
    }

    private static byte[] xor(String campusId, LocalDate date, byte[] data) {
        long x = fnv(campusId + "|" + date + "|key");
        if (x == 0) {
            x = 1;
        }
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            x = (x ^ (x << 13)) & 0xFFFFFFFFL;
            x ^= x >>> 17;
            x = (x ^ (x << 5)) & 0xFFFFFFFFL;
            out[i] = (byte) (data[i] ^ (x & 255));
        }
        return out;
    }

    /** 32-bit FNV-1a over the UTF-8 bytes. */
    private static long fnv(String text) {
        long h = 0x811C9DC5L;
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xFF;
            h = (h * 0x01000193L) & 0xFFFFFFFFL;
        }
        return h;
    }
}
