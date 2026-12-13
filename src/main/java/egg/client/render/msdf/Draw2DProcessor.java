package egg.client.render.msdf;

import egg.client.render.msdf.pipeline.BlurPipeline;
import egg.client.render.msdf.pipeline.OutlinePipeline;
import egg.client.render.msdf.pipeline.RectPipeline;
import egg.client.render.msdf.pipeline.TexturePipeline;
import egg.client.render.msdf.pipeline.TimerRingPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.joml.Matrix3x2f;
import org.joml.Vector4f;

public class Draw2DProcessor {
    public static final Draw2DProcessor INSTANCE = new Draw2DProcessor();

    private float b = 1.0f;

    private final RectPipeline rectPipeline = new RectPipeline();
    private final OutlinePipeline outlinePipeline = new OutlinePipeline();
    private final TimerRingPipeline timerRings = new TimerRingPipeline();

    public void drawTimerRing(float x, float y, float inner, float outer, float progress, int track, int active) {
        timerRings.draw(x, y, inner, outer, progress, track, active);
    }
    private final TexturePipeline texturePipeline = new TexturePipeline();

    private final BlurPipeline blurPipeline = new BlurPipeline();
    private final TexturePipeline panelBlurPipeline = new TexturePipeline(-1);

    public void setScale(float scale) {
        this.b = scale;
    }

    public float getScale() {
        return this.b;
    }

    public RectPipeline getRectPipeline() {
        return this.rectPipeline;
    }

    public OutlinePipeline getOutlinePipeline() {
        return this.outlinePipeline;
    }

    public TexturePipeline getTexturePipeline() {
        return this.texturePipeline;
    }

    public BlurPipeline getBlurPipeline() {
        return this.blurPipeline;
    }

    public void close() {
        this.rectPipeline.close();
        this.outlinePipeline.close();
        this.timerRings.close();
        this.texturePipeline.close();
        this.blurPipeline.close();
        this.panelBlurPipeline.close();
    }

    public void captureBlur() {
        this.blurPipeline.capture();
    }

    public void captureBlur(float strength) {
        this.blurPipeline.capture(strength);
    }

    public static float[] transformRect(Matrix3x2f mat, float x, float y, float width, float height, float radius) {
        if (mat == null) {
            return new float[]{x, y, width, height, radius, 1.0f};
        }
        float p0x = mat.m00 * x + mat.m10 * y + mat.m20;
        float p0y = mat.m01 * x + mat.m11 * y + mat.m21;
        float p1x = mat.m00 * (x + width) + mat.m10 * (y + height) + mat.m20;
        float p1y = mat.m01 * (x + width) + mat.m11 * (y + height) + mat.m21;
        float tx = Math.min(p0x, p1x);
        float ty = Math.min(p0y, p1y);
        float tw = Math.abs(p1x - p0x);
        float th = Math.abs(p1y - p0y);
        float scale = width > 0 ? tw / width : 1.0f;
        return new float[]{tx, ty, tw, th, radius * scale, scale};
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color) {
        drawRect(matrices, x, y, width, height, radius, color);
    }

    public void drawRect(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color) {
        if (matrices == null) {
            this.rectPipeline.drawRect(x, y, width, height, color, radius);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{color}, new float[]{t[4], t[4], t[4], t[4]});
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, Vector4f radius, int color) {
        float[] t = transformRect(matrices, x, y, width, height, radius.x);
        float s = t[5];
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{color}, new float[]{radius.x * s, radius.y * s, radius.z * s, radius.w * s});
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, float outlineWidth, int color) {
        drawOutline(matrices, x, y, width, height, radius, outlineWidth, color);
    }

    public void drawOutline(Matrix3x2f matrices, float x, float y, float width, float height, float radius, float outlineWidth, int color) {
        if (matrices == null) {
            this.outlinePipeline.drawOutline(x, y, width, height, color, outlineWidth, radius, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        float s = t[5];
        this.outlinePipeline.drawOutline(t[0], t[1], t[2], t[3], color, outlineWidth * s, t[4], 0.5f);
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, Vector4f radius, float outlineWidth, int color) {
        if (matrices == null) {
            this.outlinePipeline.drawOutline(x, y, width, height, color, outlineWidth, radius.x, radius.y, radius.z, radius.w, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius.x);
        float s = t[5];
        this.outlinePipeline.drawOutline(t[0], t[1], t[2], t[3], color, outlineWidth * s, radius.x * s, radius.y * s, radius.z * s, radius.w * s, 0.5f);
    }

    public void a(Matrix3x2f matrices, Identifier texture, float x, float y, float width, float height, float radius, int color) {
        if (matrices == null) {
            this.texturePipeline.drawTexture(texture, x, y, width, height, 0.0f, 0.0f, 1.0f, 1.0f, color, radius, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        this.texturePipeline.drawTexture(texture, t[0], t[1], t[2], t[3], 0.0f, 0.0f, 1.0f, 1.0f, color, t[4], 0.5f);
    }

    public void drawTextureUv(Matrix3x2f matrices, Identifier texture, float x, float y, float width, float height,
                              float u0, float v0, float u1, float v1, int color) {
        if (matrices == null) {
            this.texturePipeline.drawTexture(texture, x, y, width, height, u0, v0, u1, v1, color, 0.0f, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, 0.0f);
        this.texturePipeline.drawTexture(texture, t[0], t[1], t[2], t[3], u0, v0, u1, v1, color, 0.0f, 0.5f);
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color, float u, float v, float textureWidth, float textureHeight, int textureId) {
        drawRect(matrices, x, y, width, height, radius, color);
    }

    public void a(Matrix3x2f matrices, Identifier skin, LivingEntity target, float x, float y, float width, float height, float radius, float alpha) {
        drawTargetFace(matrices, skin, target, x, y, width, height, radius, alpha, 0.125f, 0.125f, 0.25f, 0.25f);
    }

    public void drawTargetFace(Matrix3x2f matrices, Identifier texture, LivingEntity target, float x, float y,
                               float width, float height, float radius, float alpha, float u0, float v0, float u1, float v1) {
        if (texture == null) return;
        float hurt = target == null ? 0.0f : Mth.clamp(target.hurtTime / 10.0f, 0.0f, 1.0f);
        int tint = (int) (255 * (1.0f - hurt * 0.75f));
        int color = ColorUtil.a(255, tint, tint, (int) (alpha * 255.0f));
        if (matrices == null) {
            this.texturePipeline.drawTexture(texture, x, y, width, height, u0, v0, u1, v1, color, radius, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        this.texturePipeline.drawTexture(texture, t[0], t[1], t[2], t[3], u0, v0, u1, v1, color, t[4], 0.5f);
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int topLeftColor, int topRightColor, int bottomLeftColor, int bottomRightColor) {
        drawGradient(matrices, x, y, width, height, radius, topLeftColor, topRightColor, bottomLeftColor, bottomRightColor);
    }

    public void drawGradient(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int topLeftColor, int topRightColor, int bottomLeftColor, int bottomRightColor) {
        if (matrices == null) {
            this.rectPipeline.drawGradient(x, y, width, height, radius, topLeftColor, topRightColor, bottomLeftColor, bottomRightColor);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{topLeftColor, topRightColor, bottomRightColor, bottomLeftColor}, new float[]{t[4], t[4], t[4], t[4]});
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, Vector4f radius, int topLeftColor, int topRightColor, int bottomLeftColor, int bottomRightColor) {
        float[] t = transformRect(matrices, x, y, width, height, radius.x);
        float s = t[5];
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{topLeftColor, topRightColor, bottomRightColor, bottomLeftColor}, new float[]{radius.x * s, radius.y * s, radius.z * s, radius.w * s});
    }

    public void b(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color) {
        a(matrices, x, y, width, height, radius, color, 0.8f);
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color, float mix) {
        a(matrices, x, y, width, height, radius, color);
    }

    public void b(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color, float alpha) {
        float[] t = transformRect(matrices, x, y, width, height, radius);
        float s = t[5];
        drawPanelBlur(t, alpha);
        int finalColor = ColorUtil.a(color, ((color >>> 24) / 255.0f) * alpha);
        this.rectPipeline.drawGlow(t[0], t[1], t[2], t[3], ColorUtil.a(0, 0, 0, (int) (30.0f * alpha)), new float[]{t[4], t[4], t[4], t[4]}, 2.5f * s, 0.6f);
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{finalColor}, new float[]{t[4], t[4], t[4], t[4]});
    }

    public void a(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int color, float alpha, int glowColor, float glowRadius) {
        float[] t = transformRect(matrices, x, y, width, height, radius);
        float s = t[5];
        drawPanelBlur(t, alpha);
        if (glowRadius > 0.0f) {
            this.rectPipeline.drawGlow(t[0], t[1], t[2], t[3], glowColor, new float[]{t[4], t[4], t[4], t[4]}, glowRadius * s, 0.5f);
        }
        int finalColor = ColorUtil.a(color, ((color >>> 24) / 255.0f) * alpha);
        this.rectPipeline.drawRect(t[0], t[1], t[2], t[3], new int[]{finalColor}, new float[]{t[4], t[4], t[4], t[4]});
    }

    public void drawGlow(Matrix3x2f matrices, float x, float y, float width, float height, float radius, int glowColor, float glowRadius) {
        if (glowRadius <= 0.0f) return;
        if (matrices == null) {
            this.rectPipeline.drawGlow(x, y, width, height, glowColor, radius, glowRadius, 0.5f);
            return;
        }
        float[] t = transformRect(matrices, x, y, width, height, radius);
        float s = t[5];
        this.rectPipeline.drawGlow(t[0], t[1], t[2], t[3], glowColor, new float[]{t[4], t[4], t[4], t[4]}, glowRadius * s, 0.5f);
    }

    public boolean drawFrostedBackdrop(Matrix3x2f matrices, float x, float y, float width, float height,
                                       float radius, float alpha, float transmission) {
        GpuTextureView blurView = this.blurPipeline.view();
        if (blurView == null || blurView.isClosed()) return false;
        float[] rect = transformRect(matrices, x, y, width, height, radius);
        this.panelBlurPipeline.drawFrostTexture(blurView, rect[0], rect[1], rect[2], rect[3], rect[4], alpha, transmission);
        return true;
    }

    public boolean drawFullscreenBlur(float width, float height, float alpha) {
        GpuTextureView blurView = this.blurPipeline.view();
        if (blurView == null || blurView.isClosed() || alpha <= 0.0f) return false;
        this.panelBlurPipeline.drawBlurTexture(blurView, 0.0f, 0.0f, width, height, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, alpha);
        return true;
    }

    public boolean drawRoundedBlur(float x, float y, float width, float height, float radius, float alpha) {
        GpuTextureView blurView = this.blurPipeline.view();
        if (blurView == null || blurView.isClosed() || alpha <= 0.0f || width <= 2.0f || height <= 2.0f) return false;
        float r = Math.max(0.0f, radius);
        this.panelBlurPipeline.drawFrostTexture(blurView, x, y, width, height, r, alpha, 0.86f);
        return true;
    }

    public boolean drawRoundedBlur(Matrix3x2f matrices, float x, float y, float width, float height, float radius, float alpha) {
        if (matrices == null) return drawRoundedBlur(x, y, width, height, radius, alpha);
        GpuTextureView blurView = this.blurPipeline.view();
        if (blurView == null || blurView.isClosed() || alpha <= 0.0f || width <= 2.0f || height <= 2.0f) return false;
        float[] t = transformRect(matrices, x, y, width, height, radius);
        if (t[2] <= 2.0f || t[3] <= 2.0f) return false;
        float r = Math.max(0.0f, t[4]);
        this.panelBlurPipeline.drawFrostTexture(blurView, t[0], t[1], t[2], t[3], r, alpha, 0.86f);
        return true;
    }

    public void drawPanelBlur(Matrix3x2f matrices, float x, float y, float width, float height, float radius, float alpha) {
        if (!egg.client.module.render.Interface.isHudBlurEnabled() || alpha <= 0.01f) return;
        float[] t = transformRect(matrices, x, y, width, height, radius);
        drawPanelBlur(t, alpha);
    }

    private void drawPanelBlur(float[] t, float alpha) {
        GpuTextureView blurView = this.blurPipeline.view();
        if (blurView != null && !blurView.isClosed() && alpha > 0.0f && t[2] > 2.0f && t[3] > 2.0f) {
            float radius = Math.max(0.0f, t[4]);
            this.panelBlurPipeline.drawFrostTexture(blurView, t[0], t[1], t[2], t[3], radius, alpha, 0.86f);
        }
    }

    public void a(GuiGraphicsExtractor context, float x, float y, float width, float height, int color) {
        context.fill((int) x, (int) y, (int) (x + width), (int) (y + height), color);
    }
}
