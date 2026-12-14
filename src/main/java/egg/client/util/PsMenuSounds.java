package egg.client.util;

import egg.client.module.misc.ClientSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PsMenuSounds {
    private static final Logger LOGGER = LoggerFactory.getLogger("PsMenuSounds");
    private static final ExecutorService ASYNC = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "PsMenuSound-Worker");
        t.setDaemon(true);
        return t;
    });

    private static final String BASE = "/assets/egg/sounds/ps/";
    private static final SoundPool NAV = new SoundPool(BASE + "ps_scroll.wav", 4, 0.61f, 78L);
    private static final SoundPool SELECT = new SoundPool(BASE + "ps_press.wav", 3, 0.56f, 85L);
    private static final SoundPool CONFIRM = SELECT;
    private static final SoundPool BACK = new SoundPool(BASE + "ps_return.wav", 2, 0.62f, 90L);
    private static final SoundPool TAB = new SoundPool(BASE + "ps_switch.wav", 2, 0.53f, 120L);
    private static final String AMBIENT_PATH = BASE + "ps_ambient.wav";

    private static volatile long ambientAliveUntil;
    private static volatile boolean ambientDucked;
    private static volatile boolean ambientThreadStarted;
    private static Clip ambientClip;
    private static float ambientGain;

    private static boolean preloaded;

    private PsMenuSounds() {
    }

    public static void preloadAsync() {
        if (preloaded) return;
        preloaded = true;
        ASYNC.submit(() -> {
            NAV.preload();
            SELECT.preload();
            BACK.preload();
            TAB.preload();
        });
    }

    public static void playNav() {
        NAV.play();
    }

    public static void playSelect() {
        SELECT.play();
    }

    public static void playConfirm() {
        CONFIRM.play();
    }

    public static void playBack() {
        BACK.play();
    }

    public static void playTab() {
        TAB.play();
    }

    public static void keepAmbientAlive(boolean duckForMusic) {
        ambientAliveUntil = System.currentTimeMillis() + 300L;
        ambientDucked = duckForMusic;
        if (!ambientThreadStarted) {
            synchronized (PsMenuSounds.class) {
                if (!ambientThreadStarted) {
                    ambientThreadStarted = true;
                    Thread t = new Thread(PsMenuSounds::ambientLoop, "PsMenuAmbient-Loop");
                    t.setDaemon(true);
                    t.start();
                }
            }
        }
    }

    public static void stopAmbient() {
        ambientAliveUntil = 0L;
    }

    private static void ambientLoop() {
        while (true) {
            try {
                Thread.sleep(45L);
                long now = System.currentTimeMillis();
                float menuVol = ClientSettings.getOpenSoundVolume();
                boolean want = now < ambientAliveUntil && !ambientDucked && menuVol > 0.001f;
                float target = want ? (0.24f * Math.max(0.45f, Math.min(1.0f, menuVol))) : 0.0f;

                if (want && ambientClip == null) {
                    byte[] bytes = readBytes(AMBIENT_PATH);
                    ambientClip = createClip(bytes);
                    if (ambientClip != null) {
                        ambientGain = 0.0005f;
                        applyVolume(ambientClip, ambientGain);
                        ambientClip.loop(Clip.LOOP_CONTINUOUSLY);
                    }
                }
                if (ambientClip != null) {
                    float speed = target > ambientGain ? 0.045f : 0.14f;
                    ambientGain += (target - ambientGain) * speed;
                    if (target <= 0.0001f && ambientGain < 0.0015f) {
                        ambientGain = 0.0f;
                        if (ambientClip.isRunning()) ambientClip.stop();
                    } else {
                        if (!ambientClip.isRunning() && want) {
                            ambientClip.loop(Clip.LOOP_CONTINUOUSLY);
                        }
                        applyVolume(ambientClip, ambientGain);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static byte[] readBytes(String path) {
        try (InputStream in = PsMenuSounds.class.getResourceAsStream(path)) {
            return in == null ? null : in.readAllBytes();
        } catch (Throwable t) {
            LOGGER.warn("Failed reading PS sound {}: {}", path, t.getMessage());
            return null;
        }
    }

    private static Clip createClip(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            AudioInputStream ais = AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes));
            Clip clip = AudioSystem.getClip();
            clip.open(ais);
            return clip;
        } catch (Throwable t) {
            LOGGER.warn("Failed opening PS sound clip: {}", t.getMessage());
            return null;
        }
    }

    private static void applyVolume(Clip clip, float volume) {
        if (clip == null) return;
        try {
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                float clamped = Math.max(0.0001f, Math.min(1.0f, volume));
                float dB = (float) (Math.log10(clamped) * 20.0);
                gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB)));
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class SoundPool {
        private final String path;
        private final Clip[] clips;
        private final float gainScale;
        private final long cooldownMs;
        private byte[] bytes;
        private int cursor;
        private long lastPlay;

        SoundPool(String path, int size, float gainScale, long cooldownMs) {
            this.path = path;
            this.clips = new Clip[size];
            this.gainScale = gainScale;
            this.cooldownMs = cooldownMs;
        }

        synchronized void preload() {
            if (bytes == null) bytes = readBytes(path);
            if (bytes == null) return;
            for (int i = 0; i < clips.length; i++) {
                if (clips[i] == null) clips[i] = createClip(bytes);
            }
        }

        void play() {
            float vol = ClientSettings.getOpenSoundVolume() * gainScale;
            if (vol <= 0.001f) return;
            long now = System.currentTimeMillis();
            if (cooldownMs > 0L && now - lastPlay < cooldownMs) return;
            lastPlay = now;

            ASYNC.submit(() -> {
                try {
                    Clip clip;
                    synchronized (this) {
                        int idx = cursor;
                        cursor = (cursor + 1) % clips.length;
                        clip = clips[idx];
                        if (clip == null) {
                            if (bytes == null) bytes = readBytes(path);
                            clip = createClip(bytes);
                            clips[idx] = clip;
                        }
                    }
                    if (clip != null) {
                        applyVolume(clip, vol);
                        if (clip.isRunning()) clip.stop();
                        clip.setFramePosition(0);
                        clip.start();
                    }
                } catch (Throwable ignored) {
                }
            });
        }
    }
}
