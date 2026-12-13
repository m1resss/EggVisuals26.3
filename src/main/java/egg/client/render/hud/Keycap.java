package egg.client.render.hud;

import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.util.ColorUtil;
import org.joml.Matrix3x2f;

public final class Keycap {
    private Keycap() {}

    public static float width(String text, float scale) {
        return Math.clamp(Fonts.b.a(text, 9.5f * scale) + 11f * scale, 19f * scale, 64f * scale);
    }

    public static void draw(Matrix3x2f matrix, float x, float centerY, float width, float scale,
                            String text, float alpha, float pressed, int accent) {
        float height = 15f * scale;
        float size = 9.5f * scale;
        float available = width - 8f * scale;
        float natural = Fonts.b.a(text, size);
        if (natural > available) size *= available / natural;
        int tint = ColorUtil.lerp(accent, 0xFFFFFFFF, 0.22f);
        int fill = ColorUtil.lerp(0x18FFFFFF, ColorUtil.withAlpha(tint, 82), pressed);
        int ink = ColorUtil.lerp(0xFFE0E6F0, 0xFFFFFFFF, pressed);
        Draw2DProcessor.INSTANCE.drawRect(matrix, x, centerY - height / 2f, width, height, 4.5f * scale,
                ColorUtil.withAlphaFloat(fill, alpha));
        Fonts.b.a(matrix, text, x + (width - Fonts.b.a(text, size)) / 2f,
                centerY - Fonts.b.a(size) / 2f, size, ColorUtil.withAlphaFloat(ink, alpha));
    }
}
