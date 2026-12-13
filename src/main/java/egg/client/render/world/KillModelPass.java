package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.math.Axis;
import egg.client.render.shader.FeaturePass;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.shader.ProjectionUtil;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

public final class KillModelPass {
    private final Matrix4f invViewProj = new Matrix4f();
    private TextureTarget sceneCopy;
    private TextureTarget targetMask;
    private DynamicGpuDataStorage<ModelUniform> uniforms;
    private ByteBufferBuilder quadAllocator;
    private EntityRenderState renderingModel;

    public boolean isRendering(EntityRenderState state) {
        return state != null && state == renderingModel;
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity) {
        render(client, model, position, height, matrices, camera, camPos, pipeline, front, progress, age, opacity, 0.0f, 1.0f, 1.0f, 0xFFFF6A14);
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity, int fireColor) {
        render(client, model, position, height, matrices, camera, camPos, pipeline, front, progress, age, opacity, 0.0f, 1.0f, 1.0f, fireColor, 0.0f);
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity, int fireColor, float yawRad) {
        render(client, model, position, height, matrices, camera, camPos, pipeline, front, progress, age, opacity, 0.0f, 1.0f, 1.0f, fireColor, yawRad);
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity,
                float spinRad, float scaleXZ, float scaleY) {
        render(client, model, position, height, matrices, camera, camPos, pipeline, front, progress, age, opacity, spinRad, scaleXZ, scaleY, 0xFFFF6A14, 0.0f);
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity,
                float spinRad, float scaleXZ, float scaleY, int fireColor) {
        render(client, model, position, height, matrices, camera, camPos, pipeline, front, progress, age, opacity, spinRad, scaleXZ, scaleY, fireColor, 0.0f);
    }

    void render(Minecraft client, EntityRenderState model, Vec3 position, float height,
                PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                float front, float progress, float age, float opacity,
                float spinRad, float scaleXZ, float scaleY, int fireColor, float yawRad) {
        if (model == null || !GlStateSnapshot.isOpenGl()) return;
        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.getDepthTextureView() == null) {
            return;
        }

        sceneCopy = resize(sceneCopy, "Egg kill scene", frame, false);
        targetMask = resize(targetMask, "Egg kill mask", frame, true);

        try (var ignored = FullscreenPass.guardState()) {
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, sceneCopy, frame.getColorTextureView(), sampler, 0);
            renderCapturedModel(client, model, position, height, matrices, camera, camPos, spinRad, scaleXZ, scaleY);
            compose(frame, position.subtract(camPos), height, pipeline, front, progress, age, opacity, fireColor, yawRad);
        }
    }

    void renderPitched(Minecraft client, EntityRenderState model, Vec3 position, float height,
                       PoseStack matrices, Camera camera, Vec3 camPos, RenderPipeline pipeline,
                       float front, float progress, float age, float opacity,
                       int fireColor, float bodyYawDeg, float bodyPitchRad, float pivotY) {
        if (model == null || !GlStateSnapshot.isOpenGl()) return;
        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.getDepthTextureView() == null) {
            return;
        }

        sceneCopy = resize(sceneCopy, "Egg kill scene", frame, false);
        targetMask = resize(targetMask, "Egg kill mask", frame, true);

        try (var ignored = FullscreenPass.guardState()) {
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, sceneCopy, frame.getColorTextureView(), sampler, 0);
            renderCapturedModelPitched(client, model, position, matrices, camera, camPos, bodyYawDeg, bodyPitchRad, pivotY);
            compose(frame, position.subtract(camPos), height, pipeline, front, progress, age, opacity, fireColor, 0.0f);
        }
    }

    private void renderCapturedModel(Minecraft client, EntityRenderState model, Vec3 position, float height,
                                     PoseStack matrices, Camera camera, Vec3 camPos,
                                     float spinRad, float scaleXZ, float scaleY) {
        EntityRenderDispatcher manager = client.getEntityRenderDispatcher();
        CameraRenderState camState = new CameraRenderState();
        camState.pos = camPos;
        camState.blockPos = net.minecraft.core.BlockPos.containing(camPos);
        camState.initialized = camera.isInitialized();
        camState.orientation = camera.rotation();

        GlStateSnapshot snapshot = GlStateSnapshot.capture();
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                targetMask.getColorTexture(), new org.joml.Vector4f(0.0f), targetMask.getDepthTexture(), 0.0);




        renderingModel = model;
        try {
            var nodes = new net.minecraft.client.renderer.SubmitNodeStorage();
            Vec3 offset = position.subtract(camPos);
            if (spinRad != 0.0f || scaleXZ != 1.0f || scaleY != 1.0f) {
                float pivotY = height * 0.52f;
                matrices.pushPose();
                matrices.translate(offset.x, offset.y + pivotY, offset.z);
                if (spinRad != 0.0f) matrices.rotate(Axis.YP.rotation(spinRad));
                matrices.scale(scaleXZ, scaleY, scaleXZ);
                matrices.translate(0.0, -pivotY, 0.0);
                manager.submit(model, camState, 0.0, 0.0, 0.0, matrices, nodes);
                matrices.popPose();
            } else {
                manager.submit(model, camState, offset.x, offset.y, offset.z, matrices, nodes);
            }
            FeaturePass.drawModelMask(client, nodes, targetMask);

        } finally {
            renderingModel = null;


            snapshot.restore();
        }
    }

    private void renderCapturedModelPitched(Minecraft client, EntityRenderState model, Vec3 position,
                                            PoseStack matrices, Camera camera, Vec3 camPos,
                                            float bodyYawDeg, float bodyPitchRad, float pivotY) {
        EntityRenderDispatcher manager = client.getEntityRenderDispatcher();
        CameraRenderState camState = new CameraRenderState();
        camState.pos = camPos;
        camState.blockPos = net.minecraft.core.BlockPos.containing(camPos);
        camState.initialized = camera.isInitialized();
        camState.orientation = camera.rotation();

        GlStateSnapshot snapshot = GlStateSnapshot.capture();
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                targetMask.getColorTexture(), new org.joml.Vector4f(0.0f), targetMask.getDepthTexture(), 0.0);

        renderingModel = model;
        try {
            var nodes = new net.minecraft.client.renderer.SubmitNodeStorage();
            Vec3 offset = position.subtract(camPos);
            matrices.pushPose();
            matrices.translate(offset.x, offset.y + pivotY, offset.z);
            matrices.rotate(Axis.YP.rotationDegrees(180.0f - bodyYawDeg));
            if (bodyPitchRad != 0.0f) matrices.rotate(Axis.XP.rotation(bodyPitchRad));
            matrices.translate(0.0, -pivotY, 0.0);
            manager.submit(model, camState, 0.0, 0.0, 0.0, matrices, nodes);
            matrices.popPose();
            FeaturePass.drawModelMask(client, nodes, targetMask);
        } finally {
            renderingModel = null;
            snapshot.restore();
        }
    }

    private void compose(RenderTarget frame, Vec3 rel, float height, RenderPipeline pipeline,
                         float front, float progress, float age, float opacity, int fireColor, float yawRad) {
        if (uniforms == null) uniforms = new DynamicGpuDataStorageMapped<>("EggKillModel", 128, GpuBuffer.USAGE_UNIFORM, 16);
        ProjectionUtil.getInverseViewProjection(invViewProj);
        float fireR = ((fireColor >> 16) & 0xFF) / 255.0f;
        float fireG = ((fireColor >> 8) & 0xFF) / 255.0f;
        float fireB = (fireColor & 0xFF) / 255.0f;
        GpuBufferSlice uniformSlice = uniforms.writeData(new ModelUniform(
                invViewProj,
                (float) rel.x, (float) rel.y, (float) rel.z, height,
                front, progress, age, opacity,
                ProjectionUtil.isZeroToOneDepth() ? 1.0f : 0.0f,
                (float) Math.cos(yawRad), (float) Math.sin(yawRad),
                fireR, fireG, fireB
        ));

        if (quadAllocator == null) quadAllocator = new ByteBufferBuilder(256);
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1, 1, 0).setUv(0, 1).setColor(255, 255, 255, 255);
            mesh.addVertex(-1, -1, 0).setUv(0, 0).setColor(255, 255, 255, 255);
            mesh.addVertex(1, -1, 0).setUv(1, 0).setColor(255, 255, 255, 255);
            mesh.addVertex(1, 1, 0).setUv(1, 1).setColor(255, 255, 255, 255);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> "Egg kill model quad", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Egg kill model composite",
                        frame.getColorTextureView(),
                        java.util.Optional.empty(),
                        frame.getDepthTextureView(),
                        OptionalDouble.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                    pass.setUniform("Sampler0", sceneCopy.getColorTextureView(), sampler);
                    pass.setUniform("Sampler1", targetMask.getColorTextureView(), sampler);
                    pass.setUniform("Sampler2", targetMask.getDepthTextureView(), sampler);
                    pass.setUniform("KillModelUniforms", uniformSlice);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(indexBuffer, indices.type());
                    pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private static TextureTarget resize(TextureTarget target, String name, RenderTarget source, boolean depth) {
        if (target == null) return new TextureTarget(name, source.width, source.height, GpuFormat.RGBA8_UNORM, depth ? GpuFormat.D32_FLOAT : null);
        if (target.width != source.width || target.height != source.height) {
            target.resize(source.width, source.height);
        }
        return target;
    }

    public void endFrame() {
        if (uniforms != null) {
            uniforms.endFrame();
        }
    }

    public void clear() {
        if (sceneCopy != null) {
            sceneCopy.destroyBuffers();
            sceneCopy = null;
        }
        if (targetMask != null) {
            targetMask.destroyBuffers();
            targetMask = null;
        }
        if (uniforms != null) {
            uniforms.close();
            uniforms = null;
        }
        if (quadAllocator != null) {
            quadAllocator.close();
            quadAllocator = null;
        }
    }

    private record ModelUniform(Matrix4fc invViewProj, float relX, float relY, float relZ, float height,
                                 float front, float progress, float age, float opacity,
                                 float zeroToOneDepth, float cosYaw, float sinYaw, float fireR, float fireG, float fireB) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buffer) {
            for (float v : invViewProj.get(new float[16])) {
                buffer.putFloat(v);
            }
            buffer.putFloat(relX).putFloat(relY).putFloat(relZ).putFloat(height);
            buffer.putFloat(front).putFloat(progress).putFloat(age).putFloat(opacity);
            buffer.putFloat(zeroToOneDepth).putFloat(cosYaw).putFloat(sinYaw).putFloat(0.0f);
            buffer.putFloat(fireR).putFloat(fireG).putFloat(fireB).putFloat(1.0f);
        }
    }
}
