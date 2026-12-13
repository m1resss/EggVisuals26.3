package egg.client.cosmetic;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

public class CosmeticMeshGuiRenderState implements GuiElementRenderState {
    private final RenderPipeline pipeline;
    private final TextureSetup textureSetup;
    private final Matrix3x2f pose;
    private final float[] quadVertices;
    private final int color;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    public CosmeticMeshGuiRenderState(Identifier texture, Matrix3x2f pose, float[] quadVertices, int color,
                                     float x, float y, float w, float h, ScreenRectangle scissorArea) {
        this.pipeline = RenderPipelines.GUI_TEXTURED;
        this.pose = pose != null ? pose : new Matrix3x2f();
        this.quadVertices = quadVertices;
        this.color = color;
        this.scissorArea = scissorArea;
        this.bounds = new ScreenRectangle((int) Math.floor(x), (int) Math.floor(y), Math.max(1, (int) Math.ceil(w)), Math.max(1, (int) Math.ceil(h)));

        Minecraft mc = Minecraft.getInstance();
        AbstractTexture tex = mc.getTextureManager().getTexture(texture);
        GpuTextureView view = tex != null ? tex.getTextureView() : null;
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        this.textureSetup = TextureSetup.singleTexture(view, sampler);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i + 3 < this.quadVertices.length; i += 4) {
            float x = this.quadVertices[i];
            float y = this.quadVertices[i + 1];
            float u = this.quadVertices[i + 2];
            float v = this.quadVertices[i + 3];
            consumer.addVertexWith2DPose(this.pose, x, y).setUv(u, v).setColor(this.color);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return this.pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return this.textureSetup;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return this.scissorArea;
    }

    @Override
    public ScreenRectangle bounds() {
        return this.bounds;
    }
}
