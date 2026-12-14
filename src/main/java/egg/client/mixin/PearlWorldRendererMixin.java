package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.blaze3d.systems.RenderSystem;
import egg.client.render.world.PearlCameraRenderer;
import egg.client.module.ModuleManager;
import egg.client.module.render.PearlPredict;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Comparator;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;

@Mixin(LevelRenderer.class)
public abstract class PearlWorldRendererMixin {
    @Shadow private ViewArea viewArea;
    @Shadow private GpuSampler chunkLayerSampler;
    @Shadow public abstract ChunkSectionsToRender prepareChunkRenders(Matrix4fc view, boolean sortTranslucency);

    @Unique private ObjectArrayList<SectionRenderDispatcher.RenderSection> egg$previewSections;

    @ModifyExpressionValue(method = "extractSectionDrawGroups", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;visibleSections:Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> egg$selectPreviewSections(ObjectArrayList<SectionRenderDispatcher.RenderSection> original) {
        return egg$previewSections == null ? original : egg$previewSections;
    }

    @Unique
    private boolean egg$renderPearlTerrain(Matrix4f view, Matrix4f projection, Vec3 position) {
        if (viewArea == null || chunkLayerSampler == null) return false;

        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(position.x, position.y, position.z);
        ObjectArrayList<SectionRenderDispatcher.RenderSection> sections = new ObjectArrayList<>();
        for (SectionRenderDispatcher.RenderSection chunk : ((ViewAreaSectionsAccessor) viewArea).egg$sections()) {
            if (chunk != null && chunk.getSectionMesh().hasRenderableLayers() && chunk.getBoundingBox().distanceToSqr(position) <= 96 * 96 && frustum.isVisible(chunk.getBoundingBox())) {
                sections.add(chunk);
            }
        }
        sections.sort(Comparator.comparingDouble(chunk -> chunk.getBoundingBox().distanceToSqr(position)));
        if (sections.isEmpty()) return false;
        egg$previewSections = sections;
        try {
            ChunkSectionsToRender state = prepareChunkRenders(view, true);
            var target = PearlCameraRenderer.getActiveTarget();
            var atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
            try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "Egg pearl terrain", target.getColorTextureView(), Optional.empty(),
                    target.getDepthTextureView(), OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                try {
                    state.renderGroup(ChunkSectionLayerGroup.OPAQUE, pass, chunkLayerSampler, atlas, false);
                    state.renderGroup(ChunkSectionLayerGroup.TRANSLUCENT, pass, chunkLayerSampler, atlas, false);
                } catch (RuntimeException e) {
                    for (int i = 0; i < 8; i++) {
                        try {
                            pass.popDebugGroup();
                        } catch (IllegalStateException ignored) {
                            break;
                        }
                    }
                    throw e;
                }
            }
            return true;
        } finally {
            egg$previewSections = null;
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void egg$capturePearlCamera(GraphicsResourceAllocator allocator, boolean renderOutline,
                                        CameraRenderState camera, GpuBufferSlice fog, Vector4f fogColor,
                                        boolean renderSky, boolean cameraEntityInvisible, CallbackInfo ci) {
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled()) {
            pearlPredict.capture(Minecraft.getInstance().getDeltaTracker(), fog, fogColor, this::egg$renderPearlTerrain);
        }
    }
}
