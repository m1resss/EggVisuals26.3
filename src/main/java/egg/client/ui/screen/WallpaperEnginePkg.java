package egg.client.ui.screen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java reader for Wallpaper Engine {@code scene.pkg} (PKGV) archives and {@code .tex} (TEXV/TEXI/TEXB)
 * textures — extracts full-resolution (1080p/4K) background images instead of low-res 200x200 previews.
 * Supports embedded JPEG/PNG/BMP/GIF payloads as well as raw/LZ4-compressed RGBA8888, DXT1, and DXT5 textures.
 */
public final class WallpaperEnginePkg {
    private record PkgEntry(String name, int offset, int length) {}

    private WallpaperEnginePkg() {}

    public static BufferedImage extractBestBackground(Path pkgPath) throws IOException {
        byte[] all = Files.readAllBytes(pkgPath);
        ByteBuffer buf = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);

        int magicLen = buf.getInt();
        if (magicLen <= 0 || magicLen > 32 || buf.remaining() < magicLen + 4) return null;
        byte[] magicBytes = new byte[magicLen];
        buf.get(magicBytes);
        String magic = new String(magicBytes, StandardCharsets.US_ASCII);
        if (!magic.startsWith("PKGV")) return null;

        int entryCount = buf.getInt();
        if (entryCount <= 0 || entryCount > 50_000) return null;

        List<PkgEntry> texEntries = new ArrayList<>();
        for (int i = 0; i < entryCount; i++) {
            if (buf.remaining() < 4) break;
            int nameLen = buf.getInt();
            if (nameLen < 0 || nameLen > 4096 || buf.remaining() < nameLen + 8) break;
            byte[] nameBytes = new byte[nameLen];
            buf.get(nameBytes);
            String name = new String(nameBytes, StandardCharsets.UTF_8);
            int off = buf.getInt();
            int len = buf.getInt();
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".tex") && !isAuxiliaryTexture(lower) && len > 2048) {
                texEntries.add(new PkgEntry(name, off, len));
            }
        }
        int dataBase = buf.position();
        if (texEntries.isEmpty()) return null;

        // Sort largest first — main full-res wallpaper backgrounds are almost always among the largest .tex entries
        texEntries.sort(Comparator.comparingInt(PkgEntry::length).reversed());

        BufferedImage best = null;
        long bestScore = -1L;
        int checked = 0;
        for (PkgEntry entry : texEntries) {
            if (checked >= 12 && best != null) break;
            int start = dataBase + entry.offset;
            if (start < 0 || entry.length <= 0 || start + entry.length > all.length) continue;
            checked++;
            try {
                BufferedImage img = decodeTex(all, start, entry.length);
                if (img == null) continue;
                int w = img.getWidth(), h = img.getHeight();
                if (w < 256 || h < 256) continue;
                // Prefer wide landscape backgrounds (16:9 / 16:10 / 21:9) with high resolution
                long area = (long) w * h;
                boolean landscape = w >= h;
                long score = area * (landscape ? 2L : 1L);
                if (w >= 1280 && h >= 720) score += 4_000_000L;
                if (score > bestScore) {
                    bestScore = score;
                    best = img;
                }
            } catch (Throwable ignored) {}
        }
        return best;
    }

    private static boolean isAuxiliaryTexture(String lower) {
        return lower.contains("_normal") || lower.contains("_mask") || lower.contains("_depth")
                || lower.contains("_opacity") || lower.contains("_lut") || lower.contains("_flow")
                || lower.contains("particle/") || lower.contains("particles/")
                || lower.contains("masks/") || lower.contains("effects/");
    }

    private static BufferedImage decodeTex(byte[] data, int offset, int length) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(data, offset, length).order(ByteOrder.LITTLE_ENDIAN);

        String texv = readNullString(buf, 16);
        if (!texv.startsWith("TEXV")) return null;
        String texi = readNullString(buf, 16);
        if (!texi.startsWith("TEXI")) return null;

        int format = buf.getInt();      // 0=RGBA8888, 4=DXT5, 6=DXT3, 7=DXT1, 8=RG88, 9=R8
        int flags = buf.getInt();
        int texW = buf.getInt();
        int texH = buf.getInt();
        int imgW = buf.getInt();
        int imgH = buf.getInt();
        buf.getInt(); // unk

        String texb = readNullString(buf, 16);
        if (!texb.startsWith("TEXB")) return null;
        int texbVer = parseTailInt(texb, 3);

        int imageCount = buf.getInt();
        if (imageCount <= 0) return null;

        int freeImageFormat = -1;
        if (texbVer >= 3) {
            freeImageFormat = buf.getInt();
        }
        if (texbVer >= 4) {
            int isVideoMp4 = buf.getInt();
            if (isVideoMp4 == 1) return null; // embedded mp4 stream, not a static image
        }

        int mipmapCount = buf.getInt();
        if (mipmapCount <= 0) return null;

        // Read mipmap 0 (highest resolution)
        int mipW = buf.getInt();
        int mipH = buf.getInt();
        int isLz4 = 0;
        int decompressedSize = 0;
        if (texbVer >= 2) {
            isLz4 = buf.getInt();
            decompressedSize = buf.getInt();
        }
        int dataSize = buf.getInt();
        if (dataSize <= 0 || dataSize > buf.remaining()) return null;

        byte[] payload = new byte[dataSize];
        buf.get(payload);
        if (isLz4 == 1 && decompressedSize > 0 && decompressedSize <= 64 * 1024 * 1024) {
            payload = decompressLz4Block(payload, decompressedSize);
        }

        // Embedded standard image container (JPEG / PNG / BMP / GIF / WebP)
        if (freeImageFormat >= 0 || looksLikeEncodedImage(payload)) {
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(payload));
            if (decoded != null) {
                return cropIfValid(decoded, imgW, imgH);
            }
        }

        // Raw / DXT pixel formats
        int w = mipW > 0 ? mipW : texW;
        int h = mipH > 0 ? mipH : texH;
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return null;

        BufferedImage decoded = switch (format) {
            case 0 -> decodeRgba8888(payload, w, h);
            case 4 -> decodeDxt5(payload, w, h);
            case 7 -> decodeDxt1(payload, w, h);
            default -> null;
        };
        return decoded != null ? cropIfValid(decoded, imgW, imgH) : null;
    }

    private static BufferedImage cropIfValid(BufferedImage img, int targetW, int targetH) {
        if (targetW > 0 && targetH > 0 && targetW <= img.getWidth() && targetH <= img.getHeight()
                && (targetW != img.getWidth() || targetH != img.getHeight())) {
            return img.getSubimage(0, 0, targetW, targetH);
        }
        return img;
    }

    private static boolean looksLikeEncodedImage(byte[] b) {
        if (b.length < 4) return false;
        int b0 = b[0] & 0xFF, b1 = b[1] & 0xFF, b2 = b[2] & 0xFF, b3 = b[3] & 0xFF;
        // JPEG (FF D8 FF), PNG (89 50 4E 47), GIF (47 49 46 38), BMP (42 4D)
        return (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF)
                || (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47)
                || (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38)
                || (b0 == 0x42 && b1 == 0x4D);
    }

    private static BufferedImage decodeRgba8888(byte[] data, int w, int h) {
        if (data.length < w * h * 4) return null;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] out = new int[w * h];
        for (int i = 0, p = 0; i < out.length; i++, p += 4) {
            int r = data[p] & 0xFF;
            int g = data[p + 1] & 0xFF;
            int b = data[p + 2] & 0xFF;
            int a = data[p + 3] & 0xFF;
            out[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        img.setRGB(0, 0, w, h, out, 0, w);
        return img;
    }

    private static BufferedImage decodeDxt1(byte[] data, int w, int h) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        if (data.length < bw * bh * 8) return null;
        int[] out = new int[w * h];
        int[] c = new int[4];
        int off = 0;
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                int c0 = (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
                int c1 = (data[off + 2] & 0xFF) | ((data[off + 3] & 0xFF) << 8);
                int bits = (data[off + 4] & 0xFF) | ((data[off + 5] & 0xFF) << 8)
                        | ((data[off + 6] & 0xFF) << 16) | ((data[off + 7] & 0xFF) << 24);
                off += 8;
                fillDxtColors(c0, c1, c, c0 <= c1);
                for (int py = 0; py < 4; py++) {
                    int y = by * 4 + py;
                    for (int px = 0; px < 4; px++) {
                        int idx = (bits >>> ((py * 4 + px) * 2)) & 3;
                        int x = bx * 4 + px;
                        if (x < w && y < h) out[y * w + x] = c[idx];
                    }
                }
            }
        }
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, w, h, out, 0, w);
        return img;
    }

    private static BufferedImage decodeDxt5(byte[] data, int w, int h) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        if (data.length < bw * bh * 16) return null;
        int[] out = new int[w * h];
        int[] c = new int[4];
        int[] a = new int[8];
        int off = 0;
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                a[0] = data[off] & 0xFF;
                a[1] = data[off + 1] & 0xFF;
                if (a[0] > a[1]) {
                    for (int i = 1; i <= 6; i++) a[i + 1] = ((7 - i) * a[0] + i * a[1]) / 7;
                } else {
                    for (int i = 1; i <= 4; i++) a[i + 1] = ((5 - i) * a[0] + i * a[1]) / 5;
                    a[6] = 0;
                    a[7] = 255;
                }
                long alphaBits = 0L;
                for (int i = 0; i < 6; i++) alphaBits |= ((long) (data[off + 2 + i] & 0xFF)) << (i * 8);

                int c0 = (data[off + 8] & 0xFF) | ((data[off + 9] & 0xFF) << 8);
                int c1 = (data[off + 10] & 0xFF) | ((data[off + 11] & 0xFF) << 8);
                int bits = (data[off + 12] & 0xFF) | ((data[off + 13] & 0xFF) << 8)
                        | ((data[off + 14] & 0xFF) << 16) | ((data[off + 15] & 0xFF) << 24);
                off += 16;
                fillDxtColors(c0, c1, c, false);

                for (int py = 0; py < 4; py++) {
                    int y = by * 4 + py;
                    for (int px = 0; px < 4; px++) {
                        int pIdx = py * 4 + px;
                        int aIdx = (int) ((alphaBits >>> (pIdx * 3)) & 7L);
                        int cIdx = (bits >>> (pIdx * 2)) & 3;
                        int x = bx * 4 + px;
                        if (x < w && y < h) out[y * w + x] = (a[aIdx] << 24) | (c[cIdx] & 0x00FFFFFF);
                    }
                }
            }
        }
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, w, h, out, 0, w);
        return img;
    }

    private static void fillDxtColors(int c0, int c1, int[] out, boolean transparentMode) {
        int r0 = ((c0 >>> 11) & 31) * 255 / 31;
        int g0 = ((c0 >>> 5) & 63) * 255 / 63;
        int b0 = (c0 & 31) * 255 / 31;
        int r1 = ((c1 >>> 11) & 31) * 255 / 31;
        int g1 = ((c1 >>> 5) & 63) * 255 / 63;
        int b1 = (c1 & 31) * 255 / 31;
        out[0] = 0xFF000000 | (r0 << 16) | (g0 << 8) | b0;
        out[1] = 0xFF000000 | (r1 << 16) | (g1 << 8) | b1;
        if (!transparentMode) {
            out[2] = 0xFF000000 | (((2 * r0 + r1) / 3) << 16) | (((2 * g0 + g1) / 3) << 8) | ((2 * b0 + b1) / 3);
            out[3] = 0xFF000000 | (((r0 + 2 * r1) / 3) << 16) | (((g0 + 2 * g1) / 3) << 8) | ((b0 + 2 * b1) / 3);
        } else {
            out[2] = 0xFF000000 | (((r0 + r1) / 2) << 16) | (((g0 + g1) / 2) << 8) | ((b0 + b1) / 2);
            out[3] = 0x00000000;
        }
    }

    private static byte[] decompressLz4Block(byte[] src, int dstLen) {
        byte[] dst = new byte[dstLen];
        int s = 0, d = 0;
        while (s < src.length && d < dstLen) {
            int token = src[s++] & 0xFF;
            int litLen = token >>> 4;
            if (litLen == 15) {
                int add;
                while (s < src.length && (add = src[s++] & 0xFF) == 255) litLen += 255;
                if (s <= src.length) litLen += (src[s - 1] & 0xFF) == 255 ? 0 : (src[s - 1] & 0xFF);
            }
            int copyLit = Math.min(litLen, Math.min(src.length - s, dstLen - d));
            System.arraycopy(src, s, dst, d, copyLit);
            s += copyLit;
            d += copyLit;
            if (s >= src.length || d >= dstLen) break;

            if (s + 2 > src.length) break;
            int matchOffset = (src[s++] & 0xFF) | ((src[s++] & 0xFF) << 8);
            if (matchOffset <= 0 || matchOffset > d) break;

            int matchLen = (token & 0x0F) + 4;
            if ((token & 0x0F) == 15) {
                while (s < src.length) {
                    int add = src[s++] & 0xFF;
                    matchLen += add;
                    if (add != 255) break;
                }
            }
            int ref = d - matchOffset;
            for (int i = 0; i < matchLen && d < dstLen; i++) {
                dst[d++] = dst[ref + i];
            }
        }
        return dst;
    }

    private static String readNullString(ByteBuffer buf, int maxLen) {
        StringBuilder sb = new StringBuilder();
        while (buf.hasRemaining() && sb.length() < maxLen) {
            byte b = buf.get();
            if (b == 0) break;
            sb.append((char) (b & 0xFF));
        }
        return sb.toString();
    }

    private static int parseTailInt(String s, int fallback) {
        int i = s.length();
        while (i > 0 && Character.isDigit(s.charAt(i - 1))) i--;
        if (i == s.length()) return fallback;
        try { return Integer.parseInt(s.substring(i)); } catch (NumberFormatException e) { return fallback; }
    }
}
