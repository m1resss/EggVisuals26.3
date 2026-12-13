package egg.client.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public final class MusicCoverLookup {
    private static final String DEEZER = "https://api.deezer.com/search?limit=15&q=";
    private static final String YANDEX = "https://api.music.yandex.net/search?type=track&page=0&text=";
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final int MAX_RESPONSE_SIZE = 1024 * 1024;
    private static final int CACHE_SIZE = 24;
    private static final Map<String, byte[]> CACHE = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> entry) {
            return size() > CACHE_SIZE;
        }
    };
    private static final Executor EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Egg-Music-Cover");
        thread.setDaemon(true);
        return thread;
    });

    private MusicCoverLookup() {
    }

    public static CompletableFuture<byte[]> find(String artist, String title, long durationMs) {
        if (title.isBlank() || artist.isBlank()) return CompletableFuture.completedFuture(null);
        String key = key(artist) + "|" + key(title) + "|" + durationMs / 1000L;
        synchronized (CACHE) {
            byte[] cached = CACHE.get(key);
            if (cached != null) return CompletableFuture.completedFuture(cached);
        }
        return CompletableFuture.supplyAsync(() -> {
            byte[] artwork = lookup(artist, title, durationMs);
            if (artwork != null) {
                synchronized (CACHE) {
                    CACHE.put(key, artwork);
                }
            }
            return artwork;
        }, EXECUTOR);
    }

    private static byte[] lookup(String artist, String title, long durationMs) {
        String query = URLEncoder.encode(artist + " " + title, StandardCharsets.UTF_8);
        String artistKey = key(artist);
        String titleKey = key(title);
        byte[] deezer = lookupDeezer(query, artistKey, titleKey, durationMs);
        return deezer != null ? deezer : lookupYandex(query, artistKey, titleKey, durationMs);
    }

    private static byte[] lookupDeezer(String query, String artistKey, String titleKey, long durationMs) {
        try {
            JsonObject result = getJson(DEEZER + query);
            if (result == null || !(result.get("data") instanceof JsonArray hits)) return null;
            URI selected = null;
            long closest = Long.MAX_VALUE;
            for (JsonElement value : hits) {
                if (!(value instanceof JsonObject track)) continue;
                if (!(track.get("artist") instanceof JsonObject performer)
                        || !(track.get("album") instanceof JsonObject album)) continue;
                if (!artistKey.equals(key(string(performer, "name"))) || !titleKey.equals(key(string(track, "title")))) continue;
                long runtime = track.has("duration") ? track.get("duration").getAsLong() * 1000L : 0L;
                long difference = durationMs > 0L && runtime > 0L ? Math.abs(durationMs - runtime) : 0L;
                String cover = string(album, "cover_medium");
                if (cover.isBlank() || difference >= closest || difference > 15_000L) continue;
                URI uri = URI.create(cover);
                String host = uri.getHost();
                if (!"https".equals(uri.getScheme()) || host == null || !host.endsWith(".dzcdn.net")) continue;
                closest = difference;
                selected = uri;
            }
            return selected == null ? null : download(selected);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static byte[] lookupYandex(String query, String artistKey, String titleKey, long durationMs) {
        try {
            JsonObject root = getJson(YANDEX + query);
            if (root == null || !(root.get("result") instanceof JsonObject result)
                    || !(result.get("tracks") instanceof JsonObject tracks)
                    || !(tracks.get("results") instanceof JsonArray hits)) return null;
            URI selected = null;
            long closest = Long.MAX_VALUE;
            for (JsonElement value : hits) {
                if (!(value instanceof JsonObject track) || !titleKey.equals(key(string(track, "title")))
                        || !(track.get("artists") instanceof JsonArray artists)) continue;
                boolean matched = false;
                for (JsonElement entry : artists) {
                    if (entry instanceof JsonObject performer && artistKey.equals(key(string(performer, "name")))) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) continue;
                long runtime = track.has("durationMs") ? track.get("durationMs").getAsLong() : 0L;
                long difference = durationMs > 0L && runtime > 0L ? Math.abs(durationMs - runtime) : 0L;
                String cover = string(track, "coverUri");
                if (difference >= closest || difference > 15_000L || !cover.startsWith("avatars.yandex.net/")) continue;
                closest = difference;
                selected = URI.create("https://" + cover.replace("%%", "300x300"));
            }
            return selected == null ? null : download(selected);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static JsonObject getJson(String url) throws IOException {
        byte[] response = download(URI.create(url));
        return response == null ? null : JsonParser.parseString(new String(response, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] download(URI uri) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(3500);
        connection.setReadTimeout(3500);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "EggVisuals/1.0");
        try {
            if (connection.getResponseCode() != 200) return null;
            try (var stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(MAX_RESPONSE_SIZE + 1);
                return bytes.length <= MAX_RESPONSE_SIZE ? bytes : null;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String string(JsonObject value, String key) {
        JsonElement element = value.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static String key(String text) {
        return SEPARATORS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)).replaceAll("");
    }
}
