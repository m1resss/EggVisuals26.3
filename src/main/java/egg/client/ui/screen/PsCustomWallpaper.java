package egg.client.ui.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.util.ColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads and renders custom image, animated GIF, and Steam Wallpaper Engine workshop wallpapers
 * for the PlayStation-style server/world screen.
 */
public final class PsCustomWallpaper {
    public record WorkshopEntry(String id, String title, String type, Path mediaPath, Path folder, boolean animated) {}

    private record DecodedMedia(int width, int height, List<int[]> framesAbgr, int[] delaysMs, String title, Path sourcePath) {}

    private static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath("egg", "ps_custom_wallpaper");
    private static final int MAX_STATIC_W = 1920;
    private static final int MAX_STATIC_H = 1080;
    private static final int MAX_GIF_W = 960;
    private static final int MAX_GIF_H = 540;
    private static final int MAX_GIF_FRAMES = 96;

    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Egg-PsCustomWallpaper");
        t.setDaemon(true);
        return t;
    });

    private static final AtomicInteger LOAD_GEN = new AtomicInteger();
    private static final AtomicBoolean DIALOG_OPEN = new AtomicBoolean();
    private static volatile DecodedMedia pendingMedia;
    private static volatile List<WorkshopEntry> workshopEntries = List.of();
    private static volatile boolean workshopScanned;
    private static volatile boolean loading;

    private static DynamicTexture texture;
    private static int texWidth;
    private static int texHeight;
    private static List<int[]> activeFrames = List.of();
    private static int[] activeDelays = new int[0];
    private static int currentFrame;
    private static long lastFrameSwitchNanos;
    private static String activeTitle = "";
    private static Path activePath;

    private PsCustomWallpaper() {}

    public static boolean hasTexture() {
        return texture != null && texWidth > 0 && texHeight > 0;
    }

    public static boolean isLoading() {
        return loading;
    }

    public static Identifier textureId() {
        return TEXTURE_ID;
    }

    public static String activeTitle() {
        return activeTitle;
    }

    public static Path activePath() {
        return activePath;
    }

    public static List<WorkshopEntry> workshopEntries() {
        return workshopEntries;
    }

    public static void scanWorkshopAsync() {
        if (workshopScanned) return;
        workshopScanned = true;
        LOADER.submit(() -> {
            List<WorkshopEntry> found = discoverWorkshopWallpapers();
            workshopEntries = found;
        });
    }

    public static void rescanWorkshopAsync() {
        workshopScanned = false;
        scanWorkshopAsync();
    }

    public static void loadAsync(Path rawPath, String preferredTitle) {
        if (rawPath == null) return;
        Path resolved = resolveMediaPath(rawPath);
        if (resolved == null || !Files.isRegularFile(resolved)) return;
        String resolvedTitle = (preferredTitle != null && !preferredTitle.isBlank())
                ? preferredTitle
                : extractTitleFromPath(rawPath, resolved);
        int gen = LOAD_GEN.incrementAndGet();
        activeTitle = resolvedTitle;
        activePath = rawPath;

        if (PsVideoWallpaper.isVideoFile(resolved.getFileName().toString())) {
            pendingMedia = null;
            activeFrames = List.of();
            activeDelays = new int[0];
            loading = true;
            PsVideoWallpaper.start(resolved);
            return;
        }

        PsVideoWallpaper.stop();
        loading = true;
        LOADER.submit(() -> {
            try {
                DecodedMedia decoded = decode(resolved, resolvedTitle, rawPath);
                if (decoded != null && gen == LOAD_GEN.get()) {
                    pendingMedia = decoded;
                }
            } catch (Throwable ignored) {
            } finally {
                if (gen == LOAD_GEN.get()) {
                    loading = false;
                }
            }
        });
    }

    public static void onScreenOpened() {
        Path p = activePath;
        if (p == null) return;
        Path resolved = resolveMediaPath(p);
        if (resolved != null && PsVideoWallpaper.isVideoFile(resolved.getFileName().toString()) && !PsVideoWallpaper.isRunning()) {
            PsVideoWallpaper.start(resolved);
        }
    }

    public static void onScreenClosed() {
        PsVideoWallpaper.stop();
    }

    public static void openFilePickerAsync(java.util.function.BiConsumer<Path, String> onPicked) {
        if (!DIALOG_OPEN.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                String ps = "Add-Type -AssemblyName System.Windows.Forms; "
                        + "$d = New-Object System.Windows.Forms.OpenFileDialog; "
                        + "$d.Title = 'Выбрать обои (MP4 / PNG / JPG / GIF / Wallpaper Engine .pkg / project.json)'; "
                        + "$d.Filter = 'Обои (*.mp4;*.mov;*.wmv;*.png;*.jpg;*.jpeg;*.gif;*.pkg;project.json)|*.mp4;*.mov;*.wmv;*.png;*.jpg;*.jpeg;*.gif;*.pkg;project.json|Все файлы (*.*)|*.*'; "
                        + "if ($d.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK) { [Console]::Out.Write($d.FileName) }";
                Process proc = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command", ps)
                        .redirectErrorStream(false)
                        .start();
                String result = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                proc.waitFor();
                if (!result.isEmpty()) {
                    Path picked = Path.of(result);
                    if (Files.isRegularFile(picked)) {
                        String title = extractTitleFromPath(picked, resolveMediaPath(picked));
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null) {
                            mc.execute(() -> onPicked.accept(picked, title));
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                DIALOG_OPEN.set(false);
            }
        }, "Egg-WallpaperFileDialog");
        t.setDaemon(true);
        t.start();
    }

    public static boolean render(Minecraft mc, float sw, float sh, float tiltX, float tiltY, float alpha) {
        if (mc == null || alpha <= 0.002f) return false;
        uploadPendingIfReady(mc);
        uploadVideoFrameIfReady(mc);
        if (!hasTexture()) return false;
        advanceGifFrame();

        float overscan = 1.03f;
        float imgAspect = (float) texWidth / Math.max(1.0f, (float) texHeight);
        float screenAspect = sw / Math.max(1.0f, sh);
        float drawW, drawH;
        if (screenAspect > imgAspect) {
            drawW = sw * overscan;
            drawH = drawW / imgAspect;
        } else {
            drawH = sh * overscan;
            drawW = drawH * imgAspect;
        }
        float maxShiftX = Math.min(sw * 0.012f, Math.max(0.0f, (drawW - sw) * 0.45f));
        float maxShiftY = Math.min(sh * 0.012f, Math.max(0.0f, (drawH - sh) * 0.45f));
        float drawX = (sw - drawW) * 0.5f - Mth.clamp(tiltX, -1f, 1f) * maxShiftX;
        float drawY = (sh - drawH) * 0.5f - Mth.clamp(tiltY, -1f, 1f) * maxShiftY;

        Draw2DProcessor.INSTANCE.a(null, TEXTURE_ID, drawX, drawY, drawW, drawH, 0.0f,
                ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha));
        return true;
    }

    private static void uploadPendingIfReady(Minecraft mc) {
        DecodedMedia media = pendingMedia;
        if (media == null) return;
        pendingMedia = null;
        if (media.framesAbgr.isEmpty() || media.width <= 0 || media.height <= 0) return;

        try {
            if (texture != null) {
                mc.getTextureManager().release(TEXTURE_ID);
                texture = null;
            }
            NativeImage img = new NativeImage(media.width, media.height, false);
            writePixels(img, media.framesAbgr.get(0));
            texture = new DynamicTexture(() -> TEXTURE_ID.toString(), img);
            mc.getTextureManager().register(TEXTURE_ID, texture);
            texWidth = media.width;
            texHeight = media.height;
            activeFrames = media.framesAbgr;
            activeDelays = media.delaysMs;
            currentFrame = 0;
            lastFrameSwitchNanos = System.nanoTime();
            activeTitle = media.title;
            activePath = media.sourcePath;
        } catch (Throwable ignored) {
        }
    }

    private static void uploadVideoFrameIfReady(Minecraft mc) {
        int[] frame = PsVideoWallpaper.pollFrame();
        if (frame == null) return;
        int vw = PsVideoWallpaper.width();
        int vh = PsVideoWallpaper.height();
        if (vw <= 0 || vh <= 0 || frame.length < vw * vh) return;
        loading = false;
        try {
            if (texture == null || texWidth != vw || texHeight != vh) {
                if (texture != null) {
                    mc.getTextureManager().release(TEXTURE_ID);
                    texture = null;
                }
                NativeImage img = new NativeImage(vw, vh, false);
                writePixels(img, frame);
                texture = new DynamicTexture(() -> TEXTURE_ID.toString(), img);
                mc.getTextureManager().register(TEXTURE_ID, texture);
                texWidth = vw;
                texHeight = vh;
            } else {
                NativeImage pixels = texture.getPixels();
                if (pixels != null) {
                    writePixels(pixels, frame);
                    texture.upload();
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void advanceGifFrame() {
        if (texture == null || activeFrames.size() <= 1) return;
        long now = System.nanoTime();
        int delayMs = (currentFrame < activeDelays.length && activeDelays[currentFrame] > 15)
                ? activeDelays[currentFrame] : 50;
        if ((now - lastFrameSwitchNanos) >= delayMs * 1_000_000L) {
            lastFrameSwitchNanos = now;
            currentFrame = (currentFrame + 1) % activeFrames.size();
            NativeImage pixels = texture.getPixels();
            if (pixels != null) {
                writePixels(pixels, activeFrames.get(currentFrame));
                texture.upload();
            }
        }
    }

    private static void writePixels(NativeImage target, int[] rgbaBigEndian) {
        IntBuffer buf = target.getPixelBytes().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
        buf.clear();
        buf.put(rgbaBigEndian, 0, Math.min(buf.remaining(), rgbaBigEndian.length));
    }

    private static Path resolveMediaPath(Path path) {
        if (path == null) return null;
        if (Files.isDirectory(path)) {
            Path pj = path.resolve("project.json");
            if (Files.isRegularFile(pj)) path = pj;
        }
        String lower = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pkg") || PsVideoWallpaper.isVideoFile(lower)) {
            return path;
        }
        if (lower.equals("project.json")) {
            Path dir = path.getParent();
            if (dir == null) return null;
            try {
                JsonObject obj = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                // 1. Prefer live MP4/video wallpaper if referenced in project.json!
                if (obj.has("file") && !obj.get("file").isJsonNull()) {
                    String f = obj.get("file").getAsString();
                    Path candidate = dir.resolve(f);
                    if (Files.isRegularFile(candidate) && PsVideoWallpaper.isVideoFile(f)) {
                        return candidate;
                    }
                }
                // 2. Prefer scene.pkg for true full-HD/4K Wallpaper Engine scene backgrounds!
                Path scenePkg = dir.resolve("scene.pkg");
                if (Files.isRegularFile(scenePkg)) {
                    return scenePkg;
                }
                // 3. Full-res image/gif file
                if (obj.has("file") && !obj.get("file").isJsonNull()) {
                    String f = obj.get("file").getAsString();
                    Path candidate = dir.resolve(f);
                    if (Files.isRegularFile(candidate) && isSupportedImageOrGif(f)) {
                        return candidate;
                    }
                }
                if (obj.has("preview") && !obj.get("preview").isJsonNull()) {
                    String p = obj.get("preview").getAsString();
                    Path candidate = dir.resolve(p);
                    if (Files.isRegularFile(candidate) && isSupportedImageOrGif(p)) {
                        return candidate;
                    }
                }
            } catch (Throwable ignored) {}
            Path scenePkg = dir.resolve("scene.pkg");
            if (Files.isRegularFile(scenePkg)) return scenePkg;
            for (String fallback : new String[]{"preview.gif", "preview.jpg", "preview.png"}) {
                Path c = dir.resolve(fallback);
                if (Files.isRegularFile(c)) return c;
            }
            return null;
        }
        return isSupportedImageOrGif(lower) ? path : null;
    }

    private static boolean isSupportedImageOrGif(String name) {
        String l = name.toLowerCase(Locale.ROOT);
        return l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".gif") || l.endsWith(".bmp");
    }

    private static String extractTitleFromPath(Path original, Path resolved) {
        if (original != null) {
            Path pj = Files.isDirectory(original)
                    ? original.resolve("project.json")
                    : original.getFileName().toString().equalsIgnoreCase("project.json")
                            ? original
                            : (original.getParent() != null && Files.isRegularFile(original.getParent().resolve("project.json"))
                                    ? original.getParent().resolve("project.json") : null);
            if (pj != null && Files.isRegularFile(pj)) {
                try {
                    JsonObject obj = JsonParser.parseString(Files.readString(pj, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (obj.has("title") && !obj.get("title").isJsonNull()) {
                        String t = obj.get("title").getAsString().trim();
                        if (!t.isEmpty()) return t;
                    }
                } catch (Throwable ignored) {}
            }
        }
        Path target = resolved != null ? resolved : original;
        if (target == null) return "Свои обои";
        String fn = target.getFileName().toString();
        int dot = fn.lastIndexOf('.');
        return dot > 0 ? fn.substring(0, dot) : fn;
    }

    private static DecodedMedia decode(Path file, String title, Path sourcePath) throws Exception {
        String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pkg")) {
            BufferedImage pkgImg = WallpaperEnginePkg.extractBestBackground(file);
            if (pkgImg != null) {
                BufferedImage scaled = scaleToFit(pkgImg, MAX_STATIC_W, MAX_STATIC_H);
                int[] pixels = toRgbaBigEndian(scaled);
                return new DecodedMedia(scaled.getWidth(), scaled.getHeight(), List.of(pixels), new int[]{100}, title, sourcePath);
            }
            // Fallback to preview image in the same folder if pkg had only video/unsupported textures
            Path dir = file.getParent();
            if (dir != null) {
                for (String fb : new String[]{"preview.jpg", "preview.png", "preview.gif"}) {
                    Path c = dir.resolve(fb);
                    if (Files.isRegularFile(c)) {
                        return decode(c, title, sourcePath);
                    }
                }
            }
            return null;
        }
        if (lower.endsWith(".gif")) {
            DecodedMedia gif = decodeGif(file, title, sourcePath);
            if (gif != null) return gif;
        }
        BufferedImage img = ImageIO.read(file.toFile());
        if (img == null) return null;
        BufferedImage scaled = scaleToFit(img, MAX_STATIC_W, MAX_STATIC_H);
        int[] pixels = toRgbaBigEndian(scaled);
        return new DecodedMedia(scaled.getWidth(), scaled.getHeight(), List.of(pixels), new int[]{100}, title, sourcePath);
    }

    private static DecodedMedia decodeGif(Path file, String title, Path sourcePath) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
        if (!readers.hasNext()) return null;
        ImageReader reader = readers.next();
        try (ImageInputStream stream = ImageIO.createImageInputStream(file.toFile())) {
            reader.setInput(stream, false);
            int count = Math.min(reader.getNumImages(true), MAX_GIF_FRAMES);
            if (count <= 0) return null;

            int canvasW = reader.getWidth(0);
            int canvasH = reader.getHeight(0);
            if (canvasW <= 0 || canvasH <= 0) return null;

            float scale;
            if (canvasW > MAX_GIF_W || canvasH > MAX_GIF_H) {
                scale = Math.min((float) MAX_GIF_W / canvasW, (float) MAX_GIF_H / canvasH);
            } else if (Math.max(canvasW, canvasH) < 512) {
                scale = 512.0f / Math.max(canvasW, canvasH);
            } else {
                scale = 1.0f;
            }
            int outW = Math.max(1, Math.round(canvasW * scale));
            int outH = Math.max(1, Math.round(canvasH * scale));

            BufferedImage master = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D mg = master.createGraphics();
            mg.setBackground(new Color(0, 0, 0, 0));
            mg.clearRect(0, 0, canvasW, canvasH);

            List<int[]> frames = new ArrayList<>(count);
            int[] delays = new int[count];

            for (int i = 0; i < count; i++) {
                BufferedImage frame = reader.read(i);
                int fx = 0, fy = 0, delayCs = 5;
                String disposal = "none";
                try {
                    IIOMetadata meta = reader.getImageMetadata(i);
                    Node root = meta.getAsTree("javax_imageio_gif_image_1.0");
                    for (Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
                        if ("ImageDescriptor".equals(child.getNodeName())) {
                            NamedNodeMap attrs = child.getAttributes();
                            fx = parseAttr(attrs, "imageLeftPosition", 0);
                            fy = parseAttr(attrs, "imageTopPosition", 0);
                        } else if ("GraphicControlExtension".equals(child.getNodeName())) {
                            NamedNodeMap attrs = child.getAttributes();
                            delayCs = parseAttr(attrs, "delayTime", 5);
                            Node dispNode = attrs.getNamedItem("disposalMethod");
                            if (dispNode != null) disposal = dispNode.getNodeValue();
                        }
                    }
                } catch (Throwable ignored) {}

                BufferedImage backup = null;
                if ("restoreToPrevious".equals(disposal)) {
                    backup = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D bg = backup.createGraphics();
                    bg.drawImage(master, 0, 0, null);
                    bg.dispose();
                }

                mg.setComposite(AlphaComposite.SrcOver);
                mg.drawImage(frame, fx, fy, null);

                BufferedImage outImg = (outW == canvasW && outH == canvasH)
                        ? master
                        : scaleExact(master, outW, outH);
                frames.add(toRgbaBigEndian(outImg));
                delays[i] = Math.max(30, delayCs * 10);

                if ("restoreToBackgroundColor".equals(disposal)) {
                    mg.setComposite(AlphaComposite.Clear);
                    mg.fillRect(fx, fy, frame.getWidth(), frame.getHeight());
                } else if ("restoreToPrevious".equals(disposal) && backup != null) {
                    mg.setComposite(AlphaComposite.Src);
                    mg.drawImage(backup, 0, 0, null);
                }
            }
            mg.dispose();
            return new DecodedMedia(outW, outH, frames, delays, title, sourcePath);
        } catch (Throwable ignored) {
            return null;
        } finally {
            reader.dispose();
        }
    }

    private static int parseAttr(NamedNodeMap attrs, String name, int fallback) {
        Node n = attrs.getNamedItem(name);
        if (n == null) return fallback;
        try { return Integer.parseInt(n.getNodeValue()); } catch (NumberFormatException e) { return fallback; }
    }

    private static BufferedImage scaleToFit(BufferedImage src, int maxW, int maxH) {
        int w = src.getWidth(), h = src.getHeight();
        float scale;
        if (w > maxW || h > maxH) {
            scale = Math.min((float) maxW / w, (float) maxH / h);
        } else if (Math.max(w, h) < 720) {
            scale = 720.0f / Math.max(w, h);
        } else {
            scale = 1.0f;
        }
        int outW = Math.max(1, Math.round(w * scale));
        int outH = Math.max(1, Math.round(h * scale));
        if (outW == w && outH == h && src.getType() == BufferedImage.TYPE_INT_ARGB) return src;
        return scaleExact(src, outW, outH);
    }

    private static BufferedImage scaleExact(BufferedImage src, int outW, int outH) {
        BufferedImage dst = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, outW, outH, null);
        g.dispose();
        return dst;
    }

    private static int[] toRgbaBigEndian(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        int[] rgba = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            rgba[i] = Integer.rotateLeft(argb[i], 8);
        }
        return rgba;
    }

    private static List<WorkshopEntry> discoverWorkshopWallpapers() {
        Set<Path> workshopRoots = new LinkedHashSet<>();
        Path defaultSteam = Path.of("C:\\Program Files (x86)\\Steam");
        collectSteamLibraries(defaultSteam, workshopRoots);
        for (String drive : new String[]{"C:", "D:", "E:", "F:"}) {
            workshopRoots.add(Path.of(drive, "SteamLibrary", "steamapps", "workshop", "content", "431960"));
            workshopRoots.add(Path.of(drive, "Steam", "steamapps", "workshop", "content", "431960"));
            workshopRoots.add(Path.of(drive, "Program Files (x86)", "Steam", "steamapps", "workshop", "content", "431960"));
        }

        List<WorkshopEntry> entries = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        for (Path root : workshopRoots) {
            if (!Files.isDirectory(root)) continue;
            File[] dirs = root.toFile().listFiles(File::isDirectory);
            if (dirs == null) continue;
            for (File dir : dirs) {
                if (!seenIds.add(dir.getName())) continue;
                Path pj = dir.toPath().resolve("project.json");
                if (!Files.isRegularFile(pj)) continue;
                try {
                    JsonObject obj = JsonParser.parseString(Files.readString(pj, StandardCharsets.UTF_8)).getAsJsonObject();
                    String title = obj.has("title") && !obj.get("title").isJsonNull()
                            ? obj.get("title").getAsString().trim() : dir.getName();
                    if (title.isEmpty()) title = dir.getName();
                    String type = obj.has("type") && !obj.get("type").isJsonNull()
                            ? obj.get("type").getAsString().trim().toLowerCase(Locale.ROOT) : "scene";
                    Path media = resolveMediaPath(pj);
                    if (media == null) continue;
                    boolean animated = media.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif");
                    entries.add(new WorkshopEntry(dir.getName(), title, type, media, dir.toPath(), animated));
                } catch (Throwable ignored) {}
            }
        }
        entries.sort(Comparator.comparing(e -> e.title().toLowerCase(Locale.ROOT)));
        return entries;
    }

    private static void collectSteamLibraries(Path steamRoot, Set<Path> out) {
        out.add(steamRoot.resolve("steamapps").resolve("workshop").resolve("content").resolve("431960"));
        Path vdf = steamRoot.resolve("steamapps").resolve("libraryfolders.vdf");
        if (!Files.isRegularFile(vdf)) return;
        try {
            String text = Files.readString(vdf, StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"path\"\\s+\"([^\"]+)\"").matcher(text);
            while (m.find()) {
                String raw = m.group(1).replace("\\\\", "\\");
                out.add(Path.of(raw, "steamapps", "workshop", "content", "431960"));
            }
        } catch (Throwable ignored) {}
    }
}
