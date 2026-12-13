package egg.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import egg.client.render.shader.FrameBufferPool;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

public final class WorldMeshBuffer implements AutoCloseable {
    private final RenderTarget target;
    private final Map<RenderType, PendingMesh> pending = new LinkedHashMap<>();

    public WorldMeshBuffer(RenderTarget target) {
        this.target = target;
    }

    public VertexConsumer getBuffer(RenderType type) {
        return pending.computeIfAbsent(type, PendingMesh::new).builder;
    }

    public RenderTarget target() {
        return target;
    }

    public void endBatch() {
        if (pending.isEmpty()) return;
        try {
            for (var entry : pending.entrySet()) {
                try (MeshData mesh = entry.getValue().builder.build()) {
                    if (mesh != null) draw(entry.getKey(), entry.getValue().allocator, mesh);
                }
            }
        } finally {
            clear();
        }
    }

    private void draw(RenderType type, ByteBufferBuilder allocator, MeshData mesh) {
        var state = mesh.drawState();
        var topology = state.primitiveTopology();
        if (type.sortOnUpload()) mesh.sortQuads(allocator, VertexSorting.DISTANCE_TO_ORIGIN);
        var indices = mesh.indexBuffer();
        GpuBuffer vertexBuffer = FrameBufferPool.createBuffer(() -> "Egg world geometry", mesh.vertexBuffer());
        GpuBuffer indexBuffer;
        var indexType = state.indexType();
        if (indices != null) {
            indexBuffer = FrameBufferPool.createBuffer(() -> "Egg world indices", GpuBuffer.USAGE_INDEX, indices);
        } else {
            var shapeIndexBuffer = RenderSystem.getSequentialBuffer(topology);
            indexBuffer = shapeIndexBuffer.getBuffer(state.indexCount());
            indexType = shapeIndexBuffer.type();
        }
        var info = new StagedVertexBuffer.ExecuteInfo(vertexBuffer, indexBuffer, indexType,
                0, 0, state.indexCount(), topology);
        var prepared = type.prepare();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                prepared::name, target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            prepared.drawFromBuffer(info, pass);
        }
    }

    private void clear() {
        pending.values().forEach(mesh -> mesh.allocator.close());
        pending.clear();
    }

    @Override
    public void close() {
        clear();
    }

    private static final class PendingMesh {
        final ByteBufferBuilder allocator = new ByteBufferBuilder(4096);
        final BufferBuilder builder;

        PendingMesh(RenderType type) {
            builder = new BufferBuilder(allocator, type.primitiveTopology(), type.format());
        }
    }
}
