package egg.client.ui.screen;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Streams live looping MP4/MOV/WMV video frames via Windows' built-in WPF MediaPlayer
 * (zero external dependencies like FFmpeg required).
 */
public final class PsVideoWallpaper {
    private static final int MAX_W = 960;
    private static final int MAX_H = 540;
    private static final int TARGET_FPS = 24;

    private static final String HELPER_SCRIPT = """
            $ErrorActionPreference = 'Stop'
            $path = $env:EGG_VIDEO_PATH
            $maxW = [int]$env:EGG_VIDEO_MAXW
            $maxH = [int]$env:EGG_VIDEO_MAXH
            $fps = [int]$env:EGG_VIDEO_FPS
            $code = @'
            using System;
            using System.Diagnostics;
            using System.IO;
            using System.Threading;
            using System.Windows;
            using System.Windows.Media;
            using System.Windows.Media.Imaging;
            using System.Windows.Threading;

            public class EggVideoStreamer {
                public static void Run(string path, int maxW, int maxH, int fps) {
                    var mp = new MediaPlayer();
                    mp.IsMuted = true;
                    mp.ScrubbingEnabled = true;
                    mp.MediaEnded += (s, e) => { mp.Position = TimeSpan.Zero; mp.Play(); };
                    mp.Open(new Uri(path));

                    int waited = 0;
                    while ((mp.NaturalVideoWidth == 0 || !mp.NaturalDuration.HasTimeSpan) && waited < 6000) {
                        Dispatcher.CurrentDispatcher.Invoke(DispatcherPriority.Background, new Action(() => {}));
                        Thread.Sleep(25);
                        waited += 25;
                    }
                    int nw = mp.NaturalVideoWidth;
                    int nh = mp.NaturalVideoHeight;
                    if (nw <= 0 || nh <= 0) { mp.Close(); return; }

                    double scale = Math.Min(1.0, Math.Min((double)maxW / nw, (double)maxH / nh));
                    int w = Math.Max(2, ((int)Math.Round(nw * scale)) & ~1);
                    int h = Math.Max(2, ((int)Math.Round(nh * scale)) & ~1);

                    Stream stdout = Console.OpenStandardOutput();
                    byte[] hdr = new byte[8];
                    Buffer.BlockCopy(BitConverter.GetBytes(w), 0, hdr, 0, 4);
                    Buffer.BlockCopy(BitConverter.GetBytes(h), 0, hdr, 4, 4);
                    stdout.Write(hdr, 0, 8);
                    stdout.Flush();

                    var dv = new DrawingVisual();
                    using (var dc = dv.RenderOpen()) { dc.DrawVideo(mp, new Rect(0, 0, w, h)); }
                    var rtb = new RenderTargetBitmap(w, h, 96, 96, PixelFormats.Pbgra32);
                    byte[] frameBuf = new byte[w * h * 4];
                    int stride = w * 4;
                    long frameMs = Math.Max(20, 1000 / Math.Max(1, fps));

                    mp.Play();
                    var sw = Stopwatch.StartNew();
                    try {
                        while (true) {
                            long t0 = sw.ElapsedMilliseconds;
                            Dispatcher.CurrentDispatcher.Invoke(DispatcherPriority.Background, new Action(() => {}));
                            if (mp.NaturalDuration.HasTimeSpan && mp.Position >= mp.NaturalDuration.TimeSpan - TimeSpan.FromMilliseconds(60)) {
                                mp.Position = TimeSpan.Zero;
                                mp.Play();
                            }
                            rtb.Render(dv);
                            rtb.CopyPixels(frameBuf, stride, 0);
                            stdout.Write(frameBuf, 0, frameBuf.Length);
                            stdout.Flush();
                            long elapsed = sw.ElapsedMilliseconds - t0;
                            int sleep = (int)(frameMs - elapsed);
                            if (sleep > 1) Thread.Sleep(sleep);
                        }
                    } catch {
                    } finally {
                        mp.Close();
                    }
                }
            }
            '@
            Add-Type -TypeDefinition $code -ReferencedAssemblies PresentationCore, PresentationFramework, WindowsBase
            [EggVideoStreamer]::Run($path, $maxW, $maxH, $fps)
            """;

    private static final AtomicInteger GEN = new AtomicInteger();
    private static volatile Process activeProcess;
    private static volatile int videoWidth;
    private static volatile int videoHeight;
    private static volatile int[] latestFrameRgba;
    private static volatile boolean frameDirty;
    private static volatile boolean running;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(PsVideoWallpaper::stop, "Egg-PsVideoShutdown"));
    }

    private PsVideoWallpaper() {}

    public static boolean isVideoFile(String fileName) {
        if (fileName == null) return false;
        String l = fileName.toLowerCase(Locale.ROOT);
        return l.endsWith(".mp4") || l.endsWith(".mov") || l.endsWith(".wmv") || l.endsWith(".avi") || l.endsWith(".m4v");
    }

    public static boolean isRunning() {
        return running;
    }

    public static int width() {
        return videoWidth;
    }

    public static int height() {
        return videoHeight;
    }

    public static int[] pollFrame() {
        if (!frameDirty) return null;
        frameDirty = false;
        return latestFrameRgba;
    }

    public static void start(Path videoPath) {
        stop();
        if (videoPath == null || !Files.isRegularFile(videoPath)) return;
        int myGen = GEN.incrementAndGet();
        running = true;

        Thread t = new Thread(() -> runLoop(videoPath, myGen), "Egg-PsVideoReader-" + myGen);
        t.setDaemon(true);
        t.start();
    }

    public static void stop() {
        GEN.incrementAndGet();
        running = false;
        frameDirty = false;
        latestFrameRgba = null;
        videoWidth = 0;
        videoHeight = 0;
        Process p = activeProcess;
        activeProcess = null;
        if (p != null) {
            try { p.destroyForcibly(); } catch (Throwable ignored) {}
        }
    }

    private static void runLoop(Path videoPath, int myGen) {
        Process proc = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command", HELPER_SCRIPT);
            pb.environment().put("EGG_VIDEO_PATH", videoPath.toAbsolutePath().toString());
            pb.environment().put("EGG_VIDEO_MAXW", Integer.toString(MAX_W));
            pb.environment().put("EGG_VIDEO_MAXH", Integer.toString(MAX_H));
            pb.environment().put("EGG_VIDEO_FPS", Integer.toString(TARGET_FPS));
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            proc = pb.start();
            if (myGen != GEN.get()) {
                proc.destroyForcibly();
                return;
            }
            activeProcess = proc;

            try (InputStream rawIn = new BufferedInputStream(proc.getInputStream(), 256 * 1024);
                 DataInputStream in = new DataInputStream(rawIn)) {
                int w = Integer.reverseBytes(in.readInt());
                int h = Integer.reverseBytes(in.readInt());
                if (w <= 0 || h <= 0 || w > 1920 || h > 1080 || myGen != GEN.get()) return;

                videoWidth = w;
                videoHeight = h;
                int pixelCount = w * h;
                byte[] bgra = new byte[pixelCount * 4];
                int[] bufA = new int[pixelCount];
                int[] bufB = new int[pixelCount];
                boolean toggle = false;

                while (myGen == GEN.get() && proc.isAlive()) {
                    readFully(in, bgra);
                    int[] dst = toggle ? bufA : bufB;
                    toggle = !toggle;
                    // Pbgra32 (B, G, R, A) -> NativeImage BIG_ENDIAN RGBA (R<<24 | G<<16 | B<<8 | 0xFF)
                    for (int i = 0, p = 0; i < pixelCount; i++, p += 4) {
                        int b = bgra[p] & 0xFF;
                        int g = bgra[p + 1] & 0xFF;
                        int r = bgra[p + 2] & 0xFF;
                        dst[i] = (r << 24) | (g << 16) | (b << 8) | 0xFF;
                    }
                    latestFrameRgba = dst;
                    frameDirty = true;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (proc != null) {
                try { proc.destroyForcibly(); } catch (Throwable ignored) {}
            }
            if (myGen == GEN.get()) {
                running = false;
                activeProcess = null;
            }
        }
    }

    private static void readFully(DataInputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int r = in.read(buf, off, buf.length - off);
            if (r < 0) throw new EOFException();
            off += r;
        }
    }
}
