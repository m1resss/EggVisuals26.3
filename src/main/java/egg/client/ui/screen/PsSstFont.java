package egg.client.ui.screen;

import com.mojang.blaze3d.platform.NativeImage;
import egg.client.render.msdf.Draw2DProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public final class PsSstFont {
    private static final float BASE_PX = 52.0f;
    private static final int ATLAS_W = 1024;
    private static final int ATLAS_H = 1024;
    private static final int PAD = 4;

    public static final PsSstFont REGULAR = new PsSstFont("sst_regular", "/assets/egg/font/sst_regular.ttf");
    public static final PsSstFont MEDIUM = new PsSstFont("sst_medium", "/assets/egg/font/sst_medium.ttf");
    public static final PsSstFont BOLD = new PsSstFont("sst_bold", "/assets/egg/font/sst_bold.ttf");

    private final Identifier texId;
    private final String resourcePath;
    private final Map<Character, Glyph> glyphs = new HashMap<>();
    private DynamicTexture texture;
    private float baseAscent;
    private float baseLineHeight;
    private boolean initialized;

    private record Glyph(float u0, float v0, float u1, float v1, float width, float height, float advance) {}

    private PsSstFont(String id, String resourcePath) {
        this.texId = Identifier.fromNamespaceAndPath("egg", "ps_font_" + id);
        this.resourcePath = resourcePath;
    }

    private void ensureLoaded() {
        if (initialized) return;
        initialized = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        try (InputStream in = PsSstFont.class.getResourceAsStream(resourcePath)) {
            if (in == null) return;
            Font awtFont = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(Font.PLAIN, BASE_PX);

            BufferedImage atlas = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = atlas.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setFont(awtFont);
            g.setColor(Color.WHITE);

            FontMetrics fm = g.getFontMetrics();
            baseAscent = fm.getAscent();
            baseLineHeight = fm.getHeight();
            int cellH = fm.getHeight() + PAD * 2;

            StringBuilder chars = new StringBuilder();
            for (char c = 32; c <= 126; c++) chars.append(c);
            for (char c = 0x0410; c <= 0x044F; c++) chars.append(c); // А-Я, а-я
            chars.append("Ёё—–•…«»№✓×+•");

            int x = PAD;
            int y = PAD;
            for (int i = 0; i < chars.length(); i++) {
                char c = chars.charAt(i);
                if (glyphs.containsKey(c)) continue;
                int adv = Math.max(1, fm.charWidth(c));
                int gw = adv + PAD * 2;
                if (x + gw + PAD >= ATLAS_W) {
                    x = PAD;
                    y += cellH + 2;
                }
                if (y + cellH >= ATLAS_H) break;

                g.drawString(String.valueOf(c), x + PAD, y + PAD + fm.getAscent());
                glyphs.put(c, new Glyph(
                        x / (float) ATLAS_W,
                        y / (float) ATLAS_H,
                        (x + gw) / (float) ATLAS_W,
                        (y + cellH) / (float) ATLAS_H,
                        gw,
                        cellH,
                        adv
                ));
                x += gw + 2;
            }
            g.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(atlas, "png", baos);
            NativeImage img = NativeImage.read(new ByteArrayInputStream(baos.toByteArray()));
            texture = new DynamicTexture(texId::toString, img);
            mc.getTextureManager().register(texId, texture);
        } catch (Throwable ignored) {
        }
    }

    public float width(String text, float size) {
        if (text == null || text.isEmpty()) return 0.0f;
        ensureLoaded();
        if (texture == null) return text.length() * size * 0.55f;
        float scale = size / BASE_PX;
        float w = 0.0f;
        Glyph space = glyphs.get(' ');
        float fallbackAdv = space != null ? space.advance : BASE_PX * 0.35f;
        for (int i = 0; i < text.length(); i++) {
            Glyph gl = glyphs.get(text.charAt(i));
            w += (gl != null ? gl.advance : fallbackAdv) * scale;
        }
        return w;
    }

    public void draw(String text, float x, float y, float size, int color) {
        if (text == null || text.isEmpty() || ((color >>> 24) & 0xFF) == 0) return;
        ensureLoaded();
        if (texture == null) return;
        float scale = size / BASE_PX;
        float cx = x;
        float padScaled = PAD * scale;
        Glyph space = glyphs.get(' ');
        float fallbackAdv = space != null ? space.advance : BASE_PX * 0.35f;
        Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            Glyph gl = glyphs.get(c);
            if (gl == null) {
                cx += fallbackAdv * scale;
                continue;
            }
            if (c != ' ') {
                draw.drawTextureUv(null, texId, cx - padScaled, y - padScaled,
                        gl.width * scale, gl.height * scale, gl.u0, gl.v0, gl.u1, gl.v1, color);
            }
            cx += gl.advance * scale;
        }
    }

    public String truncate(String text, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (width(text, size) <= maxWidth) return text;
        String cur = text;
        while (cur.length() > 1 && width(cur + "...", size) > maxWidth) {
            cur = cur.substring(0, cur.length() - 1);
        }
        return cur + "...";
    }
}
