package egg.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class DynamicGuiTextures {
    private DynamicGuiTextures() {}

    private static int lastGuiScale = -1;
    private static final java.util.Set<Identifier> REGISTERED_IDS = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Identifier> RECT_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> OUTLINE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CIRCLE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> SHADOW_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> SPEEDOMETER_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CLOCK_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> EGG_3D_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> EGG_MARK_CACHE = new ConcurrentHashMap<>();
    private static Identifier smoothHeart;
    private static final Map<Integer, Identifier> FOLDER_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> REFRESH_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> TPS_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> PING_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> MUSIC_NOTE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> UPGRADE_GAUGE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> UPGRADE_NEEDLE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Identifier> CASE_TEXTURE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CARD_ARC_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> SECTOR_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> WHEEL_BASE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> WHEEL_LINES_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CAPSULE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CAPSULE_OUTLINE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CHECKMARK_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CIRCLE_OUTLINE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CIRCLE_GLOW_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> CORNER_BRACKET_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> VR_BACK_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> VR_KEYBOARD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> VR_SWAP_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> VR_GLOBE_CACHE = new ConcurrentHashMap<>();

    public static int getScale() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            int s = (int) Math.round(mc.getWindow().getGuiScale());
            if (s != lastGuiScale) {
                lastGuiScale = s;
                clearCache();
            }
            return Math.max(1, s);
        }
        return 2;
    }

    public static Identifier getRoundedRect(int radius) {
        int scale = getScale();
        int key = (scale << 16) | (radius & 0xFFFF);
        return RECT_CACHE.computeIfAbsent(key, k -> createRoundedRect(radius, scale));
    }

    public static Identifier getRoundedOutline(int radius) {
        int scale = getScale();
        int key = (scale << 16) | (radius & 0xFFFF);
        return OUTLINE_CACHE.computeIfAbsent(key, k -> createRoundedOutline(radius, scale));
    }

    public static Identifier getCircle(int radius) {
        int scale = getScale();
        int key = (scale << 16) | (radius & 0xFFFF);
        return CIRCLE_CACHE.computeIfAbsent(key, k -> createCircle(radius, scale));
    }

    public static Identifier getCapsule(int width, int height) {
        int scale = getScale();
        int key = (scale << 20) | ((width & 0x3FF) << 10) | (height & 0x3FF);
        return CAPSULE_CACHE.computeIfAbsent(key, k -> createCapsule(width, height, scale));
    }

    public static Identifier getCapsuleOutline(int width, int height) {
        int scale = getScale();
        int key = (scale << 20) | ((width & 0x3FF) << 10) | (height & 0x3FF);
        return CAPSULE_OUTLINE_CACHE.computeIfAbsent(key, k -> createCapsuleOutline(width, height, scale));
    }

    public static Identifier getRoundedShadow(int radius, int spread) {
        int scale = getScale();
        int key = (scale << 20) | ((radius & 0x3FF) << 10) | (spread & 0x3FF);
        return SHADOW_CACHE.computeIfAbsent(key, k -> createShadow(radius, spread, scale));
    }

    public static Identifier getSpeedometerIcon() {
        int scale = getScale();
        return SPEEDOMETER_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createSpeedometer);
    }

    public static Identifier getClockIcon() {
        int scale = getScale();
        return CLOCK_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createClock);
    }

    public static Identifier getEggLogo3D() {
        int scale = getScale();
        return EGG_3D_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createEggLogo3D);
    }

    public static Identifier getSmoothHeart() {
        if (smoothHeart != null) return smoothHeart;
        // Mirror two cubic curves. Keep the transition wide enough to survive HUD minification.
        int size = 48;
        NativeImage image = new NativeImage(size, size, true);
        float[] xs = new float[49], ys = new float[49];
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f, u = 1f - t;
            xs[i] = 3*u*u*t*1.35f + 3*u*t*t*3.44f + t*t*t*3.44f;
            ys[i] = u*u*u*2.35f + 3*u*u*t*0.52f + 3*u*t*t*1.33f + t*t*t*3.25f;
            xs[i+24] = u*u*u*3.44f + 3*u*u*t*3.44f + 3*u*t*t*1.15f;
            ys[i+24] = u*u*u*3.25f + 3*u*u*t*5.15f + 3*u*t*t*6.8f + t*t*t*7.65f;
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float px = Math.abs((x + 0.5f) * 9f / size - 4.5f);
                float py = (y + 0.5f) * 9f / size;
                float d = Float.MAX_VALUE;
                for (int i = 1; i < xs.length; i++) {
                    d = Math.min(d, distToSegment(px, py, xs[i-1], ys[i-1], xs[i], ys[i]));
                }
                float a = clamp01((0.94f - d) / 0.79f);
                image.setPixel(x, y, (Math.round(255f * a * a * (3f - 2f*a)) << 24) | 0xFFFFFF);
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/smooth_heart");
        register(id, image);
        smoothHeart = id;
        return id;
    }

    public static Identifier getEggMark() {
        return EGG_MARK_CACHE.computeIfAbsent(getScale(), DynamicGuiTextures::createEggMark);
    }

    private static Identifier createEggMark(int scale) {
        int size = 20 * Math.max(2, scale);
        NativeImage image = new NativeImage(size, size, true);
        // A tilted shell with a transparent zigzag cut, in a 20-unit square.
        float units = 20f / size;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5f) * units - 10f;
                float dy = (y + 0.5f) * units - 10f;
                float u = 0.94f * dx + 0.342f * dy;
                float v = -0.342f * dx + 0.94f * dy;
                float width = 6.85f + 0.125f * v;
                float shell = (1f - (float) Math.hypot(u / width, v / 9.35f)) * width;
                float cut = Math.min(distToSegment(u, v, -8, -1, -2, -3),
                        Math.min(distToSegment(u, v, -2, -3, 0, -0.3f),
                        Math.min(distToSegment(u, v, 0, -0.3f, 2.4f, -3.4f),
                                distToSegment(u, v, 2.4f, -3.4f, 8, -2))));
                float coverage = clamp01(0.5f + Math.min(shell, cut - 0.86f) / units);
                image.setPixel(x, y, (Math.round(coverage * 255f) << 24) | 0xFFFFFF);
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/egg_mark_" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getFolderIcon() {
        int scale = getScale();
        return FOLDER_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createFolder);
    }

    public static Identifier getRefreshIcon() {
        int scale = getScale();
        return REFRESH_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createRefresh);
    }

    public static Identifier getVrBackIcon() {
        int scale = getScale();
        return VR_BACK_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createVrBack);
    }

    public static Identifier getVrKeyboardIcon() {
        int scale = getScale();
        return VR_KEYBOARD_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createVrKeyboard);
    }

    public static Identifier getVrSwapIcon() {
        int scale = getScale();
        return VR_SWAP_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createVrSwap);
    }

    public static Identifier getVrGlobeIcon() {
        int scale = getScale();
        return VR_GLOBE_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createVrGlobe);
    }

    public static Identifier getTpsIcon() {
        int scale = getScale();
        return TPS_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createTps);
    }

    public static Identifier getPingIcon() {
        int scale = getScale();
        return PING_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createPing);
    }

    public static Identifier getMusicNoteIcon() {
        int scale = getScale();
        return MUSIC_NOTE_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createMusicNote);
    }

    public static Identifier getCheckmark(int size) {
        int scale = getScale();
        int key = (scale << 16) | (size & 0xFFFF);
        return CHECKMARK_CACHE.computeIfAbsent(key, k -> createCheckmark(size, scale));
    }

    private static Identifier createCheckmark(int size, int scale) {
        int s = Math.max(1, size);
        int imgSize = s * scale;
        NativeImage image = new NativeImage(imgSize, imgSize, false);

        float norm = (float) s / 14.0f;
        float bx = 5.7f * norm * scale;
        float by = 9.7f * norm * scale;
        float ax = 3.4f * norm * scale;
        float ay = 7.4f * norm * scale;
        float cx = 10.5f * norm * scale;
        float cy = 4.9f * norm * scale;

        float abx = bx - ax;
        float aby = by - ay;
        float abLenSq = abx * abx + aby * aby;

        float bcx = cx - bx;
        float bcy = cy - by;
        float bcLenSq = bcx * bcx + bcy * bcy;

        float halfThick = 0.82f * norm * scale;

        for (int y = 0; y < imgSize; y++) {
            float py = y + 0.5f;
            for (int x = 0; x < imgSize; x++) {
                float px = x + 0.5f;

                float t1 = Math.clamp(((px - ax) * abx + (py - ay) * aby) / abLenSq, 0.0f, 1.0f);
                float q1x = ax + t1 * abx;
                float q1y = ay + t1 * aby;
                float d1 = (float) Math.hypot(px - q1x, py - q1y);

                float t2 = Math.clamp(((px - bx) * bcx + (py - by) * bcy) / bcLenSq, 0.0f, 1.0f);
                float q2x = bx + t2 * bcx;
                float q2y = by + t2 * bcy;
                float d2 = (float) Math.hypot(px - q2x, py - q2y);

                float dist = Math.min(d1, d2);
                float alpha = clamp01(halfThick - dist + 0.5f);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/checkmark_" + size + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getCircleOutline(int radius) {
        int scale = getScale();
        int key = (scale << 16) | (radius & 0xFFFF);
        return CIRCLE_OUTLINE_CACHE.computeIfAbsent(key, k -> createCircleOutline(radius, scale));
    }

    private static Identifier createCircleOutline(int radius, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);

        float center = r - 0.5f;
        float stroke = Math.max(1.0f, 1.0f * scale);
        for (int y = 0; y < size; y++) {
            float dy = y - center;
            for (int x = 0; x < size; x++) {
                float dx = x - center;
                float dist = (float) Math.hypot(dx, dy);
                float outerAlpha = clamp01(r - dist + 0.5f);
                float innerAlpha = clamp01((r - stroke) - dist + 0.5f);
                float alpha = Math.max(0.0f, outerAlpha - innerAlpha);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/circle_outline_" + radius + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getCircleGlow(int radius, int spread) {
        int scale = getScale();
        int key = (scale << 20) | ((radius & 0x3FF) << 10) | (spread & 0x3FF);
        return CIRCLE_GLOW_CACHE.computeIfAbsent(key, k -> createCircleGlow(radius, spread, scale));
    }

    private static Identifier createCircleGlow(int radius, int spread, int scale) {
        int r = Math.max(1, radius) * scale;
        int sp = Math.max(1, spread) * scale;
        int totalR = r + sp;
        int size = totalR * 2;
        NativeImage image = new NativeImage(size, size, false);

        float center = totalR - 0.5f;
        float denom = Math.max(1.0f, sp - 0.5f);
        for (int y = 0; y < size; y++) {
            float dy = y - center;
            for (int x = 0; x < size; x++) {
                float dx = x - center;
                float dist = (float) Math.hypot(dx, dy);
                float factor;
                if (dist <= r) {
                    factor = 1.0f;
                } else if (dist >= r + denom) {
                    factor = 0.0f;
                } else {
                    float t = (dist - r) / denom;
                    float inv = 1.0f - t;
                    factor = (float) Math.exp(-3.0f * t * t) * inv * inv;
                }
                int a = Math.round(clamp01(factor) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/circle_glow_" + radius + "_" + spread + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createRoundedRect(int radius, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x < r) ? (r - 0.5f - x) : (x >= size - r ? (x - (size - r - 0.5f)) : 0.0f);
                float dy = (y < r) ? (r - 0.5f - y) : (y >= size - r ? (y - (size - r - 0.5f)) : 0.0f);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float alpha = clamp01(r - dist + 0.5f);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/rrect_" + radius + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createRoundedOutline(int radius, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        float stroke = Math.max(1.0f, 1.0f * scale);
        NativeImage image = new NativeImage(size, size, false);

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x < r) ? (r - 0.5f - x) : (x >= size - r ? (x - (size - r - 0.5f)) : 0.0f);
                float dy = (y < r) ? (r - 0.5f - y) : (y >= size - r ? (y - (size - r - 0.5f)) : 0.0f);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float outerAlpha = clamp01(r - dist + 0.5f);
                float innerAlpha = clamp01((r - stroke) - dist + 0.5f);
                float alpha = Math.max(0.0f, outerAlpha - innerAlpha);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/routline_" + radius + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createCircle(int radius, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);

        float center = r - 0.5f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - center;
                float dy = y - center;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float alpha = clamp01(r - dist + 0.5f);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/circle_" + radius + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createShadow(int radius, int spread, int scale) {
        int r = Math.max(1, radius) * scale;
        int sp = Math.max(1, spread) * scale;
        int corner = r + sp;
        int mid = scale;
        int size = corner * 2 + mid;
        NativeImage image = new NativeImage(size, size, false);

        float denom = Math.max(1.0f, sp - 0.5f);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x < corner) ? (corner - 0.5f - x) : (x >= size - corner ? (x - (size - corner - 0.5f)) : 0.0f);
                float dy = (y < corner) ? (corner - 0.5f - y) : (y >= size - corner ? (y - (size - corner - 0.5f)) : 0.0f);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float factor;
                if (dist <= r) {
                    factor = 1.0f;
                } else if (dist >= r + denom) {
                    factor = 0.0f;
                } else {
                    float t = (dist - r) / denom;
                    float inv = 1.0f - t;
                    factor = (float) Math.exp(-3.0f * t * t) * inv * inv;
                }
                int a = Math.round(clamp01(factor) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/shadow_" + radius + "_" + spread + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createSpeedometer(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float cx = size / 2.0f - 0.5f;
        float cy = size / 2.0f - 0.5f;
        float outerR = 8.5f * scale;
        float innerR = 7.1f * scale;
        float pivotR = 1.6f * scale;

        float ndx = 5.2f * scale;
        float ndy = -4.2f * scale;
        float nlen = (float) Math.hypot(ndx, ndy);
        float nnx = ndx / nlen;
        float nny = ndy / nlen;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float angle = (float) Math.toDegrees(Math.atan2(dy, dx));

                float arcAlpha = 0.0f;
                boolean inArcRange = !(angle > 50.0f && angle < 130.0f);
                if (inArcRange) {
                    float ringDist = Math.abs(dist - (outerR + innerR) / 2.0f);
                    float halfThick = (outerR - innerR) / 2.0f;
                    arcAlpha = clamp01(halfThick - ringDist + 0.5f);

                    if (angle >= 40.0f && angle <= 50.0f) {
                        arcAlpha *= (50.0f - angle) / 10.0f;
                    } else if (angle >= 130.0f && angle <= 140.0f) {
                        arcAlpha *= (angle - 130.0f) / 10.0f;
                    }
                }

                float pivotAlpha = clamp01(pivotR - dist + 0.5f);

                float needleAlpha = 0.0f;
                float proj = dx * nnx + dy * nny;
                if (proj >= 0.0f && proj <= nlen) {
                    float perp = (float) Math.abs(dx * (-nny) + dy * nnx);
                    needleAlpha = clamp01((0.9f * scale) - perp + 0.5f);
                }

                float totalAlpha = Math.max(arcAlpha, Math.max(pivotAlpha, needleAlpha));
                int a = Math.round(clamp01(totalAlpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_speedometer_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createClock(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float cx = size / 2.0f - 0.5f;
        float cy = size / 2.0f - 0.5f;
        float outerR = 8.5f * scale;
        float innerR = 7.1f * scale;
        float pivotR = 1.3f * scale;

        float hx = -2.8f * scale;
        float hy = -2.8f * scale;
        float hlen = (float) Math.hypot(hx, hy);
        float hnx = hx / hlen;
        float hny = hy / hlen;

        float mx = 4.2f * scale;
        float my = -2.2f * scale;
        float mlen = (float) Math.hypot(mx, my);
        float mnx = mx / mlen;
        float mny = my / mlen;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);

                float ringDist = Math.abs(dist - (outerR + innerR) / 2.0f);
                float ringAlpha = clamp01(((outerR - innerR) / 2.0f) - ringDist + 0.5f);

                float pivotAlpha = clamp01(pivotR - dist + 0.5f);

                float hourAlpha = 0.0f;
                float hproj = dx * hnx + dy * hny;
                if (hproj >= 0.0f && hproj <= hlen) {
                    float hperp = (float) Math.abs(dx * (-hny) + dy * hnx);
                    hourAlpha = clamp01((0.85f * scale) - hperp + 0.5f);
                }

                float minAlpha = 0.0f;
                float mproj = dx * mnx + dy * mny;
                if (mproj >= 0.0f && mproj <= mlen) {
                    float mperp = (float) Math.abs(dx * (-mny) + dy * mnx);
                    minAlpha = clamp01((0.75f * scale) - mperp + 0.5f);
                }

                float totalAlpha = Math.max(ringAlpha, Math.max(pivotAlpha, Math.max(hourAlpha, minAlpha)));
                int a = Math.round(clamp01(totalAlpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_clock_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createEggLogo3D(int scale) {
        int size = 32 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float cx = size / 2.0f - 0.5f;
        float cy = size / 2.0f - 0.5f;
        float rx = 7.8f * scale;
        float ryTop = 10.5f * scale;
        float ryBot = 8.8f * scale;

        float lx = -0.55f;
        float ly = -0.65f;
        float lz = 0.75f;
        float llen = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        lx /= llen; ly /= llen; lz /= llen;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float ry = dy < 0.0f ? ryTop : ryBot;

                float nx = dx / rx;
                float ny = dy / ry;
                float dist = (float) Math.sqrt(nx * nx + ny * ny);

                if (dist <= 1.05f) {
                    float edgeAlpha = clamp01((1.0f - dist) * scale * 2.0f + 0.5f);
                    if (edgeAlpha <= 0.0f) continue;

                    float nz = (float) Math.sqrt(Math.max(0.0f, 1.0f - Math.min(1.0f, nx * nx + ny * ny)));
                    float dot = nx * lx + ny * ly + nz * lz;
                    float diffuse = Math.max(0.0f, dot);

                    float spec = (float) Math.pow(Math.max(0.0f, dot), 8.0) * 0.45f;
                    float ambient = 0.65f;
                    float brightness = clamp01(ambient + diffuse * 0.35f + spec);

                    int r = Math.round(brightness * 255.0f);
                    int g = Math.round(brightness * 255.0f);
                    int b = Math.round(Math.min(255.0f, brightness * 255.0f + 10.0f));
                    int a = Math.round(edgeAlpha * 255.0f);

                    image.setPixel(x, y, (a << 24) | (r << 16) | (g << 8) | b);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/egg_3d_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createFolder(int scale) {
        int size = 20 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float s = scale;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float fx = x / s;
                float fy = y / s;

                float alpha = 0.0f;

                boolean inBody = (fx >= 2.5f && fx <= 17.5f && fy >= 5.5f && fy <= 16.5f);

                boolean inTab = (fx >= 2.5f && fx <= 8.5f && fy >= 3.5f && fy <= 6.0f);

                if (inBody || inTab) {
                    boolean border = (fx <= 3.5f || fx >= 16.5f || fy >= 15.5f || (inTab && fy <= 4.5f) || (fx >= 8.5f && fy <= 6.5f));

                    boolean plusH = (fx >= 7.0f && fx <= 13.0f && fy >= 10.3f && fy <= 11.7f);
                    boolean plusV = (fx >= 9.3f && fx <= 10.7f && fy >= 8.0f && fy <= 14.0f);
                    if (border || plusH || plusV) {
                        alpha = 1.0f;
                    }
                }

                int a = Math.round(clamp01(alpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_folder_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createRefresh(int scale) {
        int size = 20 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float cx = size / 2.0f - 0.5f;
        float cy = size / 2.0f - 0.5f;
        float r = 5.8f * scale;
        float stroke = 1.25f * scale;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float angle = (float) Math.atan2(dy, dx);

                float alpha = 0.0f;
                float ringDist = Math.abs(dist - r);
                float ringAlpha = clamp01(stroke - ringDist + 0.5f);

                if (angle > 0.35f && angle < 1.35f) {
                    ringAlpha = 0.0f;
                }
                alpha = Math.max(alpha, ringAlpha);

                float arrowTipX = cx + (float) Math.cos(0.35) * r;
                float arrowTipY = cy + (float) Math.sin(0.35) * r;
                float adx = (x - arrowTipX) / scale;
                float ady = (y - arrowTipY) / scale;
                if (adx >= -2.5f && adx <= 2.5f && ady >= -2.5f && ady <= 2.5f) {
                    float tri = Math.abs(adx + ady);
                    if (tri <= 2.2f && (adx * 0.7f - ady * 0.7f) >= -0.6f) {
                        alpha = Math.max(alpha, 1.0f);
                    }
                }

                int a = Math.round(clamp01(alpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_refresh_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createTps(int scale) {
        int size = 20 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float cx = size / 2.0f - 0.5f;
        float cy = size / 2.0f - 0.5f;
        float r = 6.2f * scale;
        float stroke = 1.25f * scale;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float angle = (float) Math.atan2(dy, dx);

                float alpha = 0.0f;

                float ringDist = Math.abs(dist - r);
                float ringAlpha = clamp01(stroke - ringDist + 0.5f);

                if (angle < -0.9f * Math.PI || angle > 0.65f * Math.PI) {
                    ringAlpha = 0.0f;
                }
                alpha = Math.max(alpha, ringAlpha);

                float ahX = cx + r * (float) Math.cos(0.65 * Math.PI);
                float ahY = cy + r * (float) Math.sin(0.65 * Math.PI);
                float adx = (x - ahX) / scale;
                float ady = (y - ahY) / scale;
                if (adx >= -2.5f && adx <= 2.5f && ady >= -2.5f && ady <= 2.5f) {
                    if (Math.abs(adx + ady) <= 2.2f && adx <= 1.0f) {
                        alpha = 1.0f;
                    }
                }

                int a = Math.round(clamp01(alpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_tps_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createPing(int scale) {
        int size = 20 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float s = scale;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float fx = x / s;
                float fy = y / s;

                float alpha = 0.0f;

                if (fx >= 3.0f && fx <= 5.0f && fy >= 13.0f && fy <= 16.0f) alpha = 1.0f;

                if (fx >= 7.0f && fx <= 9.0f && fy >= 10.0f && fy <= 16.0f) alpha = 1.0f;

                if (fx >= 11.0f && fx <= 13.0f && fy >= 7.0f && fy <= 16.0f) alpha = 1.0f;

                if (fx >= 15.0f && fx <= 17.0f && fy >= 4.0f && fy <= 16.0f) alpha = 1.0f;

                int a = Math.round(clamp01(alpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_ping_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createMusicNote(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, false);
        float s = scale;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float fx = x / s;
                float fy = y / s;

                float alpha = 0.0f;

                float dx1 = fx - 7.0f;
                float dy1 = (fy - 16.0f) * 1.3f;
                if (dx1 * dx1 + dy1 * dy1 <= 4.0f) alpha = 1.0f;

                if (fx >= 7.8f && fx <= 9.2f && fy >= 6.0f && fy <= 16.0f) alpha = 1.0f;

                float dx2 = fx - 15.0f;
                float dy2 = (fy - 14.0f) * 1.3f;
                if (dx2 * dx2 + dy2 * dy2 <= 4.0f) alpha = 1.0f;

                if (fx >= 15.8f && fx <= 17.2f && fy >= 4.0f && fy <= 14.0f) alpha = 1.0f;

                float beamY = 6.0f - (fx - 8.0f) * 0.22f;
                if (fx >= 8.0f && fx <= 17.0f && fy >= beamY - 1.2f && fy <= beamY + 1.2f) alpha = 1.0f;

                int a = Math.round(clamp01(alpha) * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_music_note_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getUpgradeGauge(float chancePercent) {
        int scale = getScale();
        int step = Math.round(Math.clamp(chancePercent, 0.0f, 100.0f) * 10.0f);
        int key = (scale << 16) | (step & 0xFFFF);
        return UPGRADE_GAUGE_CACHE.computeIfAbsent(key, k -> createUpgradeGauge(step / 10.0f, scale));
    }

    private static Identifier createUpgradeGauge(float chancePercent, int scale) {
        int size = 128 * scale;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        float cx = size / 2.0f;
        float cy = size / 2.0f;
        float outerR = 48.0f * scale;
        float innerR = 36.0f * scale;
        float midR = (outerR + innerR) / 2.0f;
        float halfThick = (outerR - innerR) / 2.0f;
        float capR = halfThick;

        float winSweep = Math.clamp(chancePercent / 100.0f, 0.0f, 1.0f) * 360.0f;
        float startAngle = -90.0f;

        float startCapX = cx;
        float startCapY = cy - midR;

        float endRad = (float) Math.toRadians(startAngle + winSweep);
        float endCapX = cx + (float) Math.cos(endRad) * midR;
        float endCapY = cy + (float) Math.sin(endRad) * midR;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5f) - cx;
                float dy = (y + 0.5f) - cy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);

                float ringDist = Math.abs(dist - midR);
                float ringAlpha = clamp01(halfThick - ringDist + 0.5f);

                if (ringAlpha <= 0.001f) {
                    continue;
                }

                float angle = (float) Math.toDegrees(Math.atan2(dy, dx)) + 90.0f;
                if (angle < 0.0f) angle += 360.0f;

                boolean inWinArc = (winSweep > 0.5f) && (angle <= winSweep);

                if (!inWinArc && winSweep > 0.5f) {
                    float dStart = (float) Math.hypot((x + 0.5f) - startCapX, (y + 0.5f) - startCapY);
                    if (dStart <= capR) inWinArc = true;
                    float dEnd = (float) Math.hypot((x + 0.5f) - endCapX, (y + 0.5f) - endCapY);
                    if (dEnd <= capR) inWinArc = true;
                }

                int a = Math.round(ringAlpha * 255.0f);
                if (inWinArc) {

                    int rgb = (ringDist < halfThick * 0.4f) ? 0x004ADE80 : 0x0022C55E;
                    image.setPixel(x, y, (a << 24) | rgb);
                } else {

                    int rgb = (ringDist > halfThick * 0.7f) ? 0x003A455E : 0x00242B3C;
                    image.setPixel(x, y, (a << 24) | rgb);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/upg_gauge_" + Math.round(chancePercent * 10) + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getUpgraderNeedle() {
        int scale = getScale();
        return UPGRADE_NEEDLE_CACHE.computeIfAbsent(scale, DynamicGuiTextures::createUpgraderNeedle);
    }

    private static Identifier createUpgraderNeedle(int scale) {
        int size = 128 * scale;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        float cx = size / 2.0f;
        float cy = size / 2.0f;

        float tipY = cy - 53.0f * scale;
        float wingY = cy - 43.0f * scale;
        float baseY = cy - 24.0f * scale;
        float wingW = 7.0f * scale;
        float shaftW = 2.0f * scale;

        for (int y = 0; y < size; y++) {
            float py = y + 0.5f;
            if (py < tipY - 1.0f || py > baseY + 1.0f) continue;

            for (int x = 0; x < size; x++) {
                float px = x + 0.5f;
                float dx = Math.abs(px - cx);

                float allowedHalfW;
                if (py <= wingY) {
                    float t = (py - tipY) / Math.max(1.0f, wingY - tipY);
                    allowedHalfW = t * wingW;
                } else {
                    allowedHalfW = shaftW;
                }

                float alpha = clamp01(allowedHalfW - dx + 0.5f);
                if (alpha > 0.001f) {
                    int a = Math.round(alpha * 255.0f);
                    int rgb = (py <= wingY) ? 0x00FFFFFF : 0x00E2E8F0;
                    image.setPixel(x, y, (a << 24) | rgb);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/upg_needle_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getCaseTexture(String key) {
        if (key == null) return null;
        return CASE_TEXTURE_CACHE.computeIfAbsent(key, k -> {
            try {
                java.io.InputStream rawIn = DynamicGuiTextures.class.getResourceAsStream("/assets/egg/textures/cases/case_" + k + ".png");
                if (rawIn == null) {
                    rawIn = DynamicGuiTextures.class.getClassLoader().getResourceAsStream("assets/egg/textures/cases/case_" + k + ".png");
                }
                if (rawIn != null) {
                    try (java.io.InputStream in = rawIn) {
                        NativeImage img = NativeImage.read(in);
                        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/case_" + k);
                        register(id, img);
                        return id;
                    }
                }
            } catch (Throwable t) {

            }
            return createProceduralCase(k);
        });
    }

    private static Identifier createProceduralCase(String k) {
        int s = getScale();
        int size = 128 * s;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        int acc;
        int accSec;
        if ("gradient".equalsIgnoreCase(k)) {
            acc = 0xEC4899;
            accSec = 0x3B82F6;
        } else if ("pearl".equalsIgnoreCase(k)) {
            acc = 0x22D3EE;
            accSec = 0x93C5FD;
        } else if ("blood".equalsIgnoreCase(k)) {
            acc = 0xEF4444;
            accSec = 0xB91C1C;
        } else {
            acc = 0xA855F7;
            accSec = 0xF59E0B;
        }

        float bx0 = 20.0f * s, by0 = 42.0f * s, bx1 = 108.0f * s, by1 = 102.0f * s;
        for (int y = (int) by0; y <= (int) by1 && y < size; y++) {
            for (int x = (int) bx0; x <= (int) bx1 && x < size; x++) {
                int body = 0xFF1C202C;
                if (x <= bx0 + 3 * s || x >= bx1 - 3 * s || y <= by0 + 3 * s || y >= by1 - 3 * s) {
                    body = 0xFF2E364A;
                }
                image.setPixel(x, y, body);
            }
        }

        float ly0 = 34.0f * s, ly1 = 44.0f * s;
        for (int y = (int) ly0; y <= (int) ly1 && y < size; y++) {
            for (int x = (int) (bx0 - 3 * s); x <= (int) (bx1 + 3 * s) && x < size; x++) {
                image.setPixel(x, y, 0xFF000000 | acc);
            }
        }

        float emCX = 64.0f * s, emCY = 72.0f * s, emR = 12.0f * s;
        for (int y = (int) (emCY - emR); y <= (int) (emCY + emR) && y < size; y++) {
            for (int x = (int) (emCX - emR); x <= (int) (emCX + emR) && x < size; x++) {
                float dist = (float) Math.hypot(x - emCX, y - emCY);
                if (dist <= emR) {
                    image.setPixel(x, y, 0xFF000000 | accSec);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/case_proc_" + k + "_s" + s);
        register(id, image);
        return id;
    }

    public static Identifier getCardArc(int width, int height) {
        int scale = getScale();
        int key = (scale << 20) | ((width & 0x3FF) << 10) | (height & 0x3FF);
        return CARD_ARC_CACHE.computeIfAbsent(key, k -> createCardArc(width, height, scale));
    }

    private static Identifier createCardArc(int w, int h, int scale) {
        int sw = w * scale;
        int sh = h * scale;
        NativeImage image = new NativeImage(sw, sh, false);
        image.fillRect(0, 0, sw, sh, 0);

        float cx = sw / 2.0f;
        float d = (sw - 36.0f * scale) / 2.0f;
        float s = sh - 20.0f * scale;
        float R = (d * d + s * s) / (2.0f * s);
        float cy = 20.0f * scale + R;
        float halfThick = 2.4f * scale;
        float glowR = 14.0f * scale;

        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.hypot(dx, dy);
                float diff = dist - R;
                if (Math.abs(diff) < glowR && y < cy && Math.abs(dx) <= d + 4.0f * scale) {
                    float glowAlpha = (float) Math.exp(-Math.abs(diff) / (6.0f * scale)) * 0.45f;
                    float coreDist = Math.abs(diff);
                    float coreAlpha = clamp01(halfThick - coreDist + 0.5f);
                    float totalA = Math.min(1.0f, glowAlpha + coreAlpha);
                    if (totalA > 0.01f) {
                        int a = Math.round(totalA * 255.0f);
                        image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
                    }
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/card_arc_" + w + "_" + h + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getWheelSector(int radius, int sectorIndex) {
        int scale = getScale();
        int key = (scale << 20) | ((radius & 0x7FFF) << 2) | (sectorIndex & 0x3);
        return SECTOR_CACHE.computeIfAbsent(key, k -> createWheelSector(radius, sectorIndex, scale));
    }

    private static Identifier createWheelSector(int radius, int sectorIndex, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        float cx = r - 0.5f;
        float cy = r - 0.5f;
        float R = (float) r;
        float sqrt3_2 = 0.8660254f;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.hypot(dx, dy);
                if (dist > R + 1.0f) continue;

                float edgeAlpha = clamp01(R - dist + 0.5f);
                if (edgeAlpha <= 0.0f) continue;

                float distBoundary;
                if (sectorIndex == 0) {

                    float dA = dx * 0.5f - dy * sqrt3_2;
                    float dB = -dx * 0.5f - dy * sqrt3_2;
                    distBoundary = Math.min(dA, dB);
                } else if (sectorIndex == 1) {

                    float dA = -dx;
                    float dB = -dx * 0.5f + dy * sqrt3_2;
                    distBoundary = Math.min(dA, dB);
                } else {

                    float dA = dx * 0.5f + dy * sqrt3_2;
                    float dB = dx;
                    distBoundary = Math.min(dA, dB);
                }

                float angleAlpha = clamp01(distBoundary + 0.5f);
                float alpha = edgeAlpha * angleAlpha;
                if (alpha > 0.001f) {
                    int a = Math.round(alpha * 255.0f);
                    image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/wheel_sec_" + radius + "_" + sectorIndex + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getWheelBase(int radius, int themeColor) {
        int scale = getScale();
        int key = (scale << 24) | ((themeColor & 0xFFFFFF) ^ ((radius & 0x7F) << 16));
        return WHEEL_BASE_CACHE.computeIfAbsent(key, k -> createWheelBase(radius, themeColor, scale));
    }

    private static Identifier createWheelBase(int radius, int themeColor, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        float cx = r - 0.5f;
        float cy = r - 0.5f;
        float R = (float) r;

        float tR = (float) ((themeColor >> 16) & 0xFF);
        float tG = (float) ((themeColor >> 8) & 0xFF);
        float tB = (float) (themeColor & 0xFF);

        float baseR = 18.0f;
        float baseG = 22.0f;
        float baseB = 32.0f;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.hypot(dx, dy);
                if (dist > R + 1.0f) continue;

                float edgeAlpha = clamp01(R - dist + 0.5f);
                if (edgeAlpha <= 0.0f) continue;

                float t = clamp01((dist - 0.55f * R) / (0.45f * R));
                float glow = t * t;
                float rimWeight = glow * 0.60f;

                int cr = Math.round(baseR * (1.0f - rimWeight) + tR * rimWeight);
                int cg = Math.round(baseG * (1.0f - rimWeight) + tG * rimWeight);
                int cb = Math.round(baseB * (1.0f - rimWeight) + tB * rimWeight);
                int ca = Math.round(edgeAlpha * (225.0f + glow * 25.0f));

                image.setPixel(x, y, (ca << 24) | (cr << 16) | (cg << 8) | cb);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/wheel_base_" + radius + "_" + Integer.toHexString(themeColor & 0xFFFFFF) + "_s" + scale);
        register(id, image);
        return id;
    }

    public static Identifier getWheelLines(int radius) {
        int scale = getScale();
        int key = (scale << 16) | (radius & 0xFFFF);
        return WHEEL_LINES_CACHE.computeIfAbsent(key, k -> createWheelLines(radius, scale));
    }

    private static Identifier createWheelLines(int radius, int scale) {
        int r = Math.max(1, radius) * scale;
        int size = r * 2;
        NativeImage image = new NativeImage(size, size, false);
        image.fillRect(0, 0, size, size, 0);

        float cx = r - 0.5f;
        float cy = r - 0.5f;
        float R = (float) r;
        float sqrt3_2 = 0.8660254f;

        float hw = Math.max(1.0f, 1.0f * scale);
        float hubR = 3.5f * scale;
        float stroke = Math.max(1.5f, 1.5f * scale);

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float dist = (float) Math.hypot(dx, dy);
                if (dist > R + 1.0f) continue;

                float circleMask = clamp01(R - dist + 0.5f);
                if (circleMask <= 0.0f) continue;

                float d1 = (dy >= -hw) ? Math.abs(dx) : 1000.0f;

                float proj2 = -dx * sqrt3_2 - dy * 0.5f;
                float d2 = (proj2 >= -hw) ? Math.abs(-0.5f * dx + sqrt3_2 * dy) : 1000.0f;

                float proj3 = dx * sqrt3_2 - dy * 0.5f;
                float d3 = (proj3 >= -hw) ? Math.abs(-0.5f * dx - sqrt3_2 * dy) : 1000.0f;

                float minDist = Math.min(d1, Math.min(d2, d3));
                float lineAlpha = clamp01(hw - minDist + 0.5f);

                float hubAlpha = clamp01(hubR - dist + 0.5f);

                float ringDist = Math.abs(dist - (R - stroke * 0.5f));
                float ringAlpha = clamp01(stroke * 0.5f - ringDist + 0.5f);

                float totalAlpha = circleMask * Math.max(lineAlpha * 0.90f, Math.max(hubAlpha, ringAlpha * 0.95f));
                if (totalAlpha > 0.001f) {
                    int a = Math.round(clamp01(totalAlpha) * 255.0f);
                    image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/wheel_lines_" + radius + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createCapsule(int w, int h, int scale) {
        int sw = w * scale;
        int sh = h * scale;
        NativeImage image = new NativeImage(sw, sh, false);
        image.fillRect(0, 0, sw, sh, 0);

        float cy = (sh - 1.0f) / 2.0f;
        float r = cy;
        float cx1 = r;
        float cx2 = Math.max(cx1, sw - 1.0f - r);

        for (int y = 0; y < sh; y++) {
            float dy = y - cy;
            for (int x = 0; x < sw; x++) {
                float dist;
                if (x < cx1) {
                    dist = (float) Math.hypot(x - cx1, dy);
                } else if (x > cx2) {
                    dist = (float) Math.hypot(x - cx2, dy);
                } else {
                    dist = Math.abs(dy);
                }
                float alpha = clamp01(r - dist + 0.5f);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/capsule_" + w + "_" + h + "_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createCapsuleOutline(int w, int h, int scale) {
        int sw = w * scale;
        int sh = h * scale;
        NativeImage image = new NativeImage(sw, sh, false);
        image.fillRect(0, 0, sw, sh, 0);

        float cy = (sh - 1.0f) / 2.0f;
        float r = cy;
        float cx1 = r;
        float cx2 = Math.max(cx1, sw - 1.0f - r);
        float stroke = Math.max(1.0f, 1.0f * scale);

        for (int y = 0; y < sh; y++) {
            float dy = y - cy;
            for (int x = 0; x < sw; x++) {
                float dist;
                if (x < cx1) {
                    dist = (float) Math.hypot(x - cx1, dy);
                } else if (x > cx2) {
                    dist = (float) Math.hypot(x - cx2, dy);
                } else {
                    dist = Math.abs(dy);
                }
                float outerAlpha = clamp01(r - dist + 0.5f);
                float innerAlpha = clamp01((r - stroke) - dist + 0.5f);
                float alpha = Math.max(0.0f, outerAlpha - innerAlpha);
                int a = Math.round(alpha * 255.0f);
                image.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/capsule_outline_" + w + "_" + h + "_s" + scale);
        register(id, image);
        return id;
    }

    private static float clamp01(float v) {
        return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
    }

    public static void clearCache() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (Identifier oldId : REGISTERED_IDS) {
                mc.getTextureManager().release(oldId);
            }
        }
        REGISTERED_IDS.clear();
        RECT_CACHE.clear();
        OUTLINE_CACHE.clear();
        CIRCLE_CACHE.clear();
        SHADOW_CACHE.clear();
        SPEEDOMETER_CACHE.clear();
        CLOCK_CACHE.clear();
        EGG_3D_CACHE.clear();
        EGG_MARK_CACHE.clear();
        smoothHeart = null;
        FOLDER_CACHE.clear();
        REFRESH_CACHE.clear();
        TPS_CACHE.clear();
        PING_CACHE.clear();
        MUSIC_NOTE_CACHE.clear();
        UPGRADE_GAUGE_CACHE.clear();
        UPGRADE_NEEDLE_CACHE.clear();
        CARD_ARC_CACHE.clear();
        SECTOR_CACHE.clear();
        WHEEL_BASE_CACHE.clear();
        WHEEL_LINES_CACHE.clear();
        CAPSULE_CACHE.clear();
        CAPSULE_OUTLINE_CACHE.clear();
        CHECKMARK_CACHE.clear();
        CIRCLE_OUTLINE_CACHE.clear();
        CIRCLE_GLOW_CACHE.clear();
        CORNER_BRACKET_CACHE.clear();
        VR_BACK_CACHE.clear();
        VR_KEYBOARD_CACHE.clear();
        VR_SWAP_CACHE.clear();
        VR_GLOBE_CACHE.clear();
    }

    public static Identifier getCornerBracket(int width, int height, float radius, float thickness) {
        int scale = getScale();
        int rKey = Math.round(radius * 10.0f) & 0x3F;
        int tKey = Math.round(thickness * 10.0f) & 0x3F;
        int key = (scale << 24) | ((width & 0x3F) << 18) | ((height & 0x3F) << 12) | (rKey << 6) | tKey;
        return CORNER_BRACKET_CACHE.computeIfAbsent(key, k -> createCornerBracket(width, height, radius, thickness, scale));
    }

    private static Identifier createCornerBracket(int w, int h, float radius, float thickness, int scale) {
        int oversample = Math.max(2, scale * 2);
        int sw = Math.max(4, w * oversample);
        int sh = Math.max(4, h * oversample);
        NativeImage image = new NativeImage(sw, sh, false);
        image.fillRect(0, 0, sw, sh, 0);

        float halfT = thickness * 0.5f;
        float rMid = Math.max(0.5f, radius - halfT);
        float armEndX = Math.max(radius, w - halfT - 0.35f);
        float armEndY = Math.max(radius, h - halfT - 0.35f);

        for (int py = 0; py < sh; py++) {
            float y = (py + 0.5f) / oversample;
            for (int px = 0; px < sw; px++) {
                float x = (px + 0.5f) / oversample;
                float dTop = distToSegment(x, y, radius, halfT, armEndX, halfT);
                float dLeft = distToSegment(x, y, halfT, radius, halfT, armEndY);
                float dArc = (x <= radius && y <= radius)
                        ? Math.abs((float) Math.hypot(x - radius, y - radius) - rMid)
                        : 1e6f;
                float d = Math.min(dArc, Math.min(dTop, dLeft));
                float alpha = clamp01((halfT - d) * oversample * 0.85f + 0.5f);
                if (alpha > 0.005f) {
                    int a = Math.round(alpha * 255.0f);
                    image.setPixel(px, py, (a << 24) | 0x00FFFFFF);
                }
            }
        }

        Identifier id = Identifier.fromNamespaceAndPath("egg",
                "dynamic/corner_bracket_" + w + "x" + h + "_r" + Math.round(radius * 10f) + "_t" + Math.round(thickness * 10f) + "_s" + scale);
        register(id, image);
        return id;
    }

    private static float distToSegment(float px, float py, float x1, float y1, float x2, float y2) {
        float vx = x2 - x1;
        float vy = y2 - y1;
        float lenSq = vx * vx + vy * vy;
        if (lenSq <= 1e-6f) return (float) Math.hypot(px - x1, py - y1);
        float t = Math.max(0.0f, Math.min(1.0f, ((px - x1) * vx + (py - y1) * vy) / lenSq));
        float projX = x1 + t * vx;
        float projY = y1 + t * vy;
        return (float) Math.hypot(px - projX, py - projY);
    }

    private static Identifier createVrBack(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, true);
        float halfT = 1.05f * scale;

        float xTip = 5.5f * scale, yMid = 12.0f * scale;
        float xEnd = 18.5f * scale;
        float xWing = 11.2f * scale;
        float yTop = 6.6f * scale, yBot = 17.4f * scale;

        for (int y = 0; y < size; y++) {
            float py = y + 0.5f;
            for (int x = 0; x < size; x++) {
                float px = x + 0.5f;
                float dShaft = distToSegment(px, py, xTip, yMid, xEnd, yMid);
                float dTop = distToSegment(px, py, xTip, yMid, xWing, yTop);
                float dBot = distToSegment(px, py, xTip, yMid, xWing, yBot);
                float d = Math.min(dShaft, Math.min(dTop, dBot));
                float a = clamp01(halfT - d + 0.5f);
                if (a > 0.005f) {
                    image.setPixel(x, y, (Math.round(a * 255.0f) << 24) | 0x00FFFFFF);
                }
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_vr_back_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createVrKeyboard(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, true);
        float s = scale;

        for (int y = 0; y < size; y++) {
            float fy = (y + 0.5f) / s;
            for (int x = 0; x < size; x++) {
                float fx = (x + 0.5f) / s;
                float dx = Math.abs(fx - 12.0f) - 8.0f;
                float dy = Math.abs(fy - 12.0f) - 5.4f;
                float boxD = (float) Math.hypot(Math.max(dx, 0.0f), Math.max(dy, 0.0f))
                        + Math.min(Math.max(dx, dy), 0.0f) - 1.5f;
                float borderAlpha = clamp01((0.9f - Math.abs(boxD)) * s + 0.5f);

                float keysAlpha = 0.0f;
                if (boxD < -0.6f) {
                    boolean row1 = fy >= 8.1f && fy <= 9.7f && fx >= 5.5f && fx <= 18.5f && ((int) Math.floor((fx - 5.5f) * 0.92f) % 2 == 0 || ((fx - 5.5f) % 2.6f) < 1.6f);
                    boolean row2 = fy >= 11.1f && fy <= 12.7f && fx >= 6.1f && fx <= 17.9f && (((fx - 6.1f) % 2.6f) < 1.6f);
                    boolean space = fy >= 14.2f && fy <= 15.7f && fx >= 7.8f && fx <= 16.2f;
                    if (row1 || row2 || space) {
                        keysAlpha = 0.92f;
                    }
                }
                float alpha = Math.max(borderAlpha, keysAlpha);
                if (alpha > 0.005f) {
                    image.setPixel(x, y, (Math.round(clamp01(alpha) * 255.0f) << 24) | 0x00FFFFFF);
                }
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_vr_keyboard_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createVrSwap(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, true);
        float halfT = 0.95f * scale;

        float topY = 8.4f * scale;
        float botY = 15.6f * scale;
        float leftX = 5.8f * scale;
        float rightX = 18.2f * scale;

        for (int y = 0; y < size; y++) {
            float py = y + 0.5f;
            for (int x = 0; x < size; x++) {
                float px = x + 0.5f;
                float d1 = distToSegment(px, py, leftX, topY, rightX, topY);
                float d1a = distToSegment(px, py, rightX, topY, rightX - 3.6f * scale, topY - 3.0f * scale);
                float d1b = distToSegment(px, py, rightX, topY, rightX - 3.6f * scale, topY + 3.0f * scale);

                float d2 = distToSegment(px, py, leftX, botY, rightX, botY);
                float d2a = distToSegment(px, py, leftX, botY, leftX + 3.6f * scale, botY - 3.0f * scale);
                float d2b = distToSegment(px, py, leftX, botY, leftX + 3.6f * scale, botY + 3.0f * scale);

                float d = Math.min(Math.min(d1, Math.min(d1a, d1b)), Math.min(d2, Math.min(d2a, d2b)));
                float a = clamp01(halfT - d + 0.5f);
                if (a > 0.005f) {
                    image.setPixel(x, y, (Math.round(a * 255.0f) << 24) | 0x00FFFFFF);
                }
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_vr_swap_s" + scale);
        register(id, image);
        return id;
    }

    private static Identifier createVrGlobe(int scale) {
        int size = 24 * scale;
        NativeImage image = new NativeImage(size, size, true);
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float r = 7.4f * scale;
        float stroke = 0.95f * scale;

        for (int y = 0; y < size; y++) {
            float py = y + 0.5f;
            for (int x = 0; x < size; x++) {
                float px = x + 0.5f;
                float dx = px - cx;
                float dy = py - cy;
                float dist = (float) Math.hypot(dx, dy);

                float ring = clamp01(stroke - Math.abs(dist - r) + 0.5f);
                float interior = clamp01(r - dist + 0.5f);
                float lines = 0.0f;
                if (interior > 0.01f) {
                    float eq = clamp01(0.8f * scale - Math.abs(dy) + 0.5f);
                    float ax = clamp01(0.8f * scale - Math.abs(dx) + 0.5f);
                    float ellDist = Math.abs((float) Math.hypot(dx / 0.52f, dy) - r) * 0.58f;
                    float mer = clamp01(0.85f * scale - ellDist + 0.5f);
                    lines = Math.max(eq, Math.max(ax, mer)) * interior;
                }
                float alpha = Math.max(ring, lines);
                if (alpha > 0.005f) {
                    image.setPixel(x, y, (Math.round(clamp01(alpha) * 255.0f) << 24) | 0x00FFFFFF);
                }
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("egg", "dynamic/icon_vr_globe_s" + scale);
        register(id, image);
        return id;
    }

    private static void register(Identifier id, NativeImage image) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            DynamicTexture texture = new DynamicTexture(() -> id.toString(), image);
            texture.upload();
            mc.getTextureManager().register(id, texture);
            REGISTERED_IDS.add(id);
        }
    }
}
