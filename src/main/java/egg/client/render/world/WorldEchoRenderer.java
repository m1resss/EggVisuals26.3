package egg.client.render.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.shader.ProjectionUtil;
import egg.client.ui.theme.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Optional;

public final class WorldEchoRenderer {
    private static final long LIFE = 1_320_000_000L;
    private record Wave(Vec3 origin, long start) {}
    private final ArrayList<Wave> waves = new ArrayList<>(4);
    private ClientLevel world;
    private DynamicGpuDataStorage<Params> uniforms;
    private final Matrix4f inverse = new Matrix4f();

    public void spawn(ClientLevel level, Vec3 origin) {
        if (level == null) return;
        if (world != level) waves.clear();
        world = level;
        if (waves.size() >= 4) waves.removeFirst();
        waves.add(new Wave(origin, System.nanoTime()));
    }

    private record Params(Matrix4f inverse, Vec3 eye, long now, ArrayList<Wave> waves, int color)
            implements DynamicGpuDataStorage.DynamicGpuData {
        public void write(ByteBuffer buffer) {
            for (float v : inverse.get(new float[16])) buffer.putFloat(v);
            buffer.putFloat((float)(eye.x - Math.floor(eye.x))).putFloat((float)(eye.y - Math.floor(eye.y)))
                    .putFloat((float)(eye.z - Math.floor(eye.z))).putFloat(ProjectionUtil.isZeroToOneDepth() ? 1f : 0f);
            buffer.putFloat((color >> 16 & 255) / 255f).putFloat((color >> 8 & 255) / 255f)
                    .putFloat((color & 255) / 255f).putFloat(waves.size());
            for (int i = 0; i < 4; i++) {
                if (i >= waves.size()) {
                    buffer.putLong(0).putLong(0);
                    continue;
                }
                Wave wave = waves.get(i);
                Vec3 p = wave.origin.subtract(eye);
                buffer.putFloat((float)p.x).putFloat((float)p.y).putFloat((float)p.z)
                        .putFloat((now - wave.start) / (float)LIFE);
            }
        }
    }

    public void render(Minecraft mc, Vec3 eye) {
        render(mc, eye, Theme.getAccent());
    }

    public void render(Minecraft mc, Vec3 eye, int color) {
        if (world != mc.level) {
            clear();
            return;
        }
        if (waves.isEmpty()) return;
        if (!GlStateSnapshot.isOpenGl() || !ProjectionUtil.hasValidMatrices()) return;
        long now = System.nanoTime();
        waves.removeIf(wave -> now - wave.start >= LIFE);
        if (waves.isEmpty()) return;
        var frame = mc.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getDepthTextureView() == null || frame.getColorTextureView() == null) return;
        if (uniforms == null) uniforms = new DynamicGpuDataStorageMapped<>("World Echo", 160, GpuBuffer.USAGE_UNIFORM, 4);
        ProjectionUtil.getInverseViewProjection(inverse);
        var params = uniforms.writeData(new Params(inverse, eye, now, waves, color));
        try (var guard = FullscreenPass.guardState(); var bytes = new ByteBufferBuilder(128)) {
            var mesh = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1, 1, 0).setUv(0, 1).setColor(-1);
            mesh.addVertex(-1,-1, 0).setUv(0, 0).setColor(-1);
            mesh.addVertex( 1,-1, 0).setUv(1, 0).setColor(-1);
            mesh.addVertex( 1, 1, 0).setUv(1, 1).setColor(-1);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> "World Echo quad", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var index = indices.getBuffer(6);
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                try (var pass = RenderSystem.getDevice().createCommandEncoder()
                        .createRenderPass(() -> "World Echo", frame.getColorTextureView(), Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.WORLD_ECHO));
                    pass.setUniform("Sampler0", frame.getDepthTextureView(), sampler);
                    pass.setUniform("EchoParams", params);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(index, indices.type());
                    pass.drawIndexed(6, 1, 0, 0, 0);
                }
            }
        }
    }

    public void endFrame() {
        if (uniforms != null) uniforms.endFrame();
    }

    public void clear() {
        waves.clear();
        world = null;
        if (uniforms != null) uniforms.close();
        uniforms = null;
    }
}
