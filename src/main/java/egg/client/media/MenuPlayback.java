package egg.client.media;

import dev.redstones.mediaplayerinfo.IMediaSession;
import dev.redstones.mediaplayerinfo.MediaInfo;
import dev.redstones.mediaplayerinfo.MediaPlayerInfo;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class MenuPlayback {
    private static final long POLL_INTERVAL = TimeUnit.MILLISECONDS.toNanos(300);
    private static final int MAX_ARTWORK_BYTES = 8 * 1024 * 1024;
    private static final Snapshot EMPTY = new Snapshot("", "", "", false, 0L, 0L, 0L, null, false, null);
    private static final MenuPlayback INSTANCE = new MenuPlayback();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Egg-Menu-Media");
        thread.setDaemon(true);
        return thread;
    });

    private volatile Snapshot snapshot = EMPTY;
    private volatile boolean polling;
    private long lastPollNanos;

    private MenuPlayback() {
    }

    public static MenuPlayback getInstance() {
        return INSTANCE;
    }

    public Snapshot poll() {
        long now = System.nanoTime();
        if (!polling && (lastPollNanos == 0L || now - lastPollNanos >= POLL_INTERVAL)) {
            lastPollNanos = now;
            polling = true;
            WORKER.execute(() -> {
                try {
                    refresh();
                } finally {
                    polling = false;
                }
            });
        }
        return snapshot;
    }

    public void control(Snapshot track, Action action, long seekPosition) {
        if (!track.available() || (action == Action.SEEK && !track.canSeek())) return;
        WORKER.execute(() -> {
            Snapshot current = snapshot;
            if (!track.sameTrack(current) || track.nativeControls != current.nativeControls) return;
            try {
                if (current.nativeControls) {
                    var controls = OptMedia.INSTANCE;
                    switch (action) {
                        case PREVIOUS -> controls.SkipPrevious();
                        case TOGGLE -> controls.TogglePlayPause();
                        case NEXT -> controls.SkipNext();
                        case SEEK -> controls.SeekToMs(Math.clamp(seekPosition, 0L, current.durationMs));
                    }
                } else if (current.session != null) {
                    switch (action) {
                        case PREVIOUS -> current.session.previous();
                        case TOGGLE -> current.session.playPause();
                        case NEXT -> current.session.next();
                        case SEEK -> { }
                    }
                }
                refresh();
            } catch (RuntimeException | LinkageError ignored) {
            }
        });
    }

    private void refresh() {
        Snapshot current = readNative();
        if (current == null) {
            current = readFallback(null);
        } else if (current.artwork == null || current.artwork.length == 0) {
            Snapshot fallback = readFallback(current);
            if (fallback != null && fallback.artwork != null) {
                current = new Snapshot(current.title, current.artist, current.source, current.playing, current.positionMs,
                        current.durationMs, current.sampleNanos, fallback.artwork, current.nativeControls, current.session);
            }
        }
        if (current == null) current = EMPTY;
        Snapshot previous = snapshot;
        if (current.available()) {
            long sampledAt = current.sameTrack(previous) && current.playing && previous.playing
                    && current.positionMs == previous.positionMs ? previous.sampleNanos : current.sampleNanos;
            byte[] artwork = Arrays.equals(previous.artwork, current.artwork) ? previous.artwork : current.artwork;
            current = new Snapshot(current.title, current.artist, current.source, current.playing, current.positionMs,
                    current.durationMs, sampledAt, artwork, current.nativeControls, current.session);
        }
        snapshot = current;
    }

    private static Snapshot readNative() {
        try {
            if (!OptMedia.init() || OptMedia.INSTANCE == null) return null;
            Artist info = new Artist();
            boolean populated = false;
            try {
                populated = OptMedia.INSTANCE.GetCurrentMediaInfo(info);
                if (!populated) return null;
                String title = info.getTitle().strip();
                if (title.isEmpty()) return null;
                byte[] artwork = info.albumArtSize <= MAX_ARTWORK_BYTES ? info.getAlbumArt() : null;
                return new Snapshot(title, info.getArtist().strip(), info.getSource(), info.isPlaying(),
                        Math.max(0L, info.positionMs), Math.max(0L, info.durationMs), System.nanoTime(), artwork, true, null);
            } finally {
                if (populated || info.albumArtPng != null) OptMedia.INSTANCE.FreeMediaInfo(info);
            }
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static Snapshot readFallback(Snapshot artworkFor) {
        try {
            IMediaSession selected = null;
            MediaInfo info = null;
            for (IMediaSession session : MediaPlayerInfo.INSTANCE.getMediaSessions()) {
                if (session == null) continue;
                MediaInfo media = session.getMedia();
                if (media == null || media.getTitle() == null || media.getTitle().isBlank()) continue;
                if (artworkFor != null && (media.getArtist() == null || !artworkFor.artist.equalsIgnoreCase(media.getArtist().strip())
                        || !artworkFor.title.equalsIgnoreCase(media.getTitle().strip())
                        || media.getArtworkPng() == null || media.getArtworkPng().length == 0)) continue;
                if (selected == null || media.isPlaying()) {
                    selected = session;
                    info = media;
                }
                if (media.isPlaying()) break;
            }
            if (selected == null) return null;
            String artist = info.getArtist() == null ? "" : info.getArtist().strip();
            String source = selected.getOwner() == null ? "" : selected.getOwner();
            byte[] artwork = info.getArtworkPng();
            if (artwork != null && artwork.length > MAX_ARTWORK_BYTES) artwork = null;
            return new Snapshot(info.getTitle().strip(), artist, source, info.isPlaying(),
                    TimeUnit.SECONDS.toMillis(Math.max(0L, info.getPosition())),
                    TimeUnit.SECONDS.toMillis(Math.max(0L, info.getDuration())), System.nanoTime(), artwork, false, selected);
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    public enum Action {
        PREVIOUS, TOGGLE, NEXT, SEEK
    }

    public record Snapshot(String title, String artist, String source, boolean playing, long positionMs, long durationMs,
                           long sampleNanos, byte[] artwork, boolean nativeControls, IMediaSession session) {
        public boolean available() {
            return !title.isEmpty();
        }

        public boolean sameTrack(Snapshot other) {
            return other != null && title.equals(other.title) && artist.equals(other.artist) && source.equals(other.source);
        }

        public boolean canSeek() {
            return nativeControls && durationMs > 0L;
        }

        public long elapsedMs() {
            long elapsed = positionMs + (playing ? TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - sampleNanos) : 0L);
            return durationMs > 0L ? Math.clamp(elapsed, 0L, durationMs) : Math.max(0L, elapsed);
        }
    }
}
