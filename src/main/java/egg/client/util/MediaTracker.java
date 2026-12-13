package egg.client.util;

import dev.redstones.mediaplayerinfo.IMediaSession;
import dev.redstones.mediaplayerinfo.MediaInfo;
import dev.redstones.mediaplayerinfo.MediaPlayerInfo;
import java.util.List;
import net.minecraft.resources.Identifier;

public final class MediaTracker {
    private static final MediaTracker INSTANCE = new MediaTracker();
    public static MediaTracker getInstance() {
        return INSTANCE;
    }

    private static final Identifier DEFAULT_COVER = Identifier.fromNamespaceAndPath("egg", "textures/avatar.png");

    private volatile boolean playing = false;
    private volatile String trackTitle = "";
    private volatile String trackArtist = "";
    private volatile Identifier coverTexture = DEFAULT_COVER;
    private volatile long trackDurationSec = 0L;
    private volatile long trackPositionSec = 0L;
    private volatile long lastPositionUpdate = System.currentTimeMillis();
    private volatile long manualOffsetMs = 0L;

    private MediaTracker() {
        Thread thread = new Thread(this::pollLoop, "Egg-MediaTracker");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    public boolean isPlaying() {
        return playing;
    }

    public String getTrackTitle() {
        return trackTitle;
    }

    public String getTrackArtist() {
        return trackArtist;
    }

    public Identifier getCoverTexture() {
        return coverTexture != null ? coverTexture : DEFAULT_COVER;
    }

    public long getTrackDurationSec() {
        return trackDurationSec;
    }

    public long getTrackElapsedMs() {
        long now = System.currentTimeMillis();
        long delta = playing ? (now - lastPositionUpdate) : 0L;
        if (trackPositionSec > 0L) {
            long posMs = trackPositionSec * 1000L + delta + manualOffsetMs;
            if (trackDurationSec > 0L) {
                posMs = Math.min(posMs, trackDurationSec * 1000L);
            }
            return Math.max(0L, posMs);
        }
        if (trackTitle.isEmpty()) return manualOffsetMs;
        return Math.max(0L, (playing ? delta : 0L) + manualOffsetMs);
    }

    public void setTrackElapsedMs(long ms) {
        this.manualOffsetMs = ms;
        this.lastPositionUpdate = System.currentTimeMillis();
    }

    public void setSimulatedTrack(boolean active, String title, String artist) {
        if (active) {
            this.playing = true;
            this.trackTitle = title != null ? title : "whats wrong im sick";
            this.trackArtist = artist != null ? artist : "Demo";
            this.lastPositionUpdate = System.currentTimeMillis();
            this.manualOffsetMs = 0L;
        } else {
            this.playing = false;
        }
    }

    private static String[] splitArtistAndTitle(String text) {
        if (text == null || text.isBlank()) return new String[]{"", ""};
        String trimmed = text.trim();
        for (String sep : new String[]{" - ", " — ", " – ", " / ", " | "}) {
            int idx = trimmed.indexOf(sep);
            if (idx > 0 && idx + sep.length() < trimmed.length()) {
                String a = trimmed.substring(0, idx).trim();
                String t = trimmed.substring(idx + sep.length()).trim();
                return new String[]{a, t};
            }
        }
        return new String[]{"", trimmed};
    }

    private void pollLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                boolean foundMedia = false;

                try {
                    List<IMediaSession> sessions = MediaPlayerInfo.INSTANCE.getMediaSessions();
                    if (sessions != null && !sessions.isEmpty()) {
                        IMediaSession bestSession = null;

                        for (IMediaSession s : sessions) {
                            if (s == null) continue;
                            MediaInfo m = s.getMedia();
                            if (m == null || m.getTitle().isBlank()) continue;
                            String owner = s.getOwner() != null ? s.getOwner().toLowerCase(java.util.Locale.ROOT) : "";
                            boolean isMusicApp = owner.contains("spotify") || owner.contains("yandex") || owner.contains("aimp") || owner.contains("apple") || owner.contains("music") || owner.contains("foobar");
                            if (isMusicApp && m.isPlaying()) {
                                bestSession = s;
                                break;
                            }
                        }

                        if (bestSession == null) {
                            for (IMediaSession s : sessions) {
                                if (s == null) continue;
                                MediaInfo m = s.getMedia();
                                if (m == null || m.getTitle().isBlank()) continue;
                                String owner = s.getOwner() != null ? s.getOwner().toLowerCase(java.util.Locale.ROOT) : "";
                                boolean isMusicApp = owner.contains("spotify") || owner.contains("yandex") || owner.contains("aimp") || owner.contains("apple") || owner.contains("music") || owner.contains("foobar");
                                if (isMusicApp) {
                                    bestSession = s;
                                    break;
                                }
                            }
                        }

                        if (bestSession == null) {
                            for (IMediaSession s : sessions) {
                                if (s == null) continue;
                                MediaInfo m = s.getMedia();
                                if (m == null || m.getTitle().isBlank()) continue;
                                if (m.isPlaying()) {
                                    bestSession = s;
                                    break;
                                }
                            }
                        }

                        if (bestSession == null) {
                            for (IMediaSession s : sessions) {
                                if (s == null) continue;
                                MediaInfo m = s.getMedia();
                                if (m != null && !m.getTitle().isBlank()) {
                                    bestSession = s;
                                    break;
                                }
                            }
                        }

                        if (bestSession != null) {
                            MediaInfo media = bestSession.getMedia();
                            String t = media.getTitle().trim();
                            String a = media.getArtist().trim();

                            if (a.isEmpty() && (t.contains(" - ") || t.contains(" — ") || t.contains(" – "))) {
                                String[] split = splitArtistAndTitle(t);
                                a = split[0];
                                t = split[1];
                            }

                            if (!t.isEmpty()) {
                                boolean wasPlaying = this.playing;
                                boolean nowPlaying = media.isPlaying();

                                if (!this.trackTitle.equals(t) || !this.trackArtist.equals(a)) {
                                    this.trackTitle = t;
                                    this.trackArtist = a;
                                    this.trackPositionSec = media.getPosition();
                                    this.lastPositionUpdate = System.currentTimeMillis();
                                    this.manualOffsetMs = 0L;
                                }

                                if (wasPlaying && !nowPlaying) {

                                    long current = getTrackElapsedMs();
                                    this.trackPositionSec = current / 1000L;
                                    this.manualOffsetMs = current % 1000L;
                                    this.lastPositionUpdate = System.currentTimeMillis();
                                } else if (!wasPlaying && nowPlaying) {

                                    this.lastPositionUpdate = System.currentTimeMillis();
                                }

                                this.playing = nowPlaying;
                                this.trackDurationSec = media.getDuration();
                                long pos = media.getPosition();
                                if (pos != this.trackPositionSec) {
                                    this.trackPositionSec = pos;
                                    this.lastPositionUpdate = System.currentTimeMillis();
                                }
                                foundMedia = true;
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                if (!foundMedia) {
                    if (this.playing) {
                        this.playing = false;
                    }
                    this.trackTitle = "";
                    this.trackArtist = "";
                    this.trackDurationSec = 0L;
                    this.trackPositionSec = 0L;
                }

                Thread.sleep(foundMedia ? 250 : 800);
            } catch (InterruptedException e) {
                break;
            } catch (Throwable ignored) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }
}
