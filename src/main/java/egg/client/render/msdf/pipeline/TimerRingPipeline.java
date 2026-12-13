package egg.client.render.msdf.pipeline;

import com.mojang.renderpearl.api.pipeline.*;
import egg.client.render.shader.CustomVertexFormats;
import egg.client.render.shader.RenderPipelineBuilder;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.nio.ByteBuffer;

public final class TimerRingPipeline extends UniformArrayPipeline {
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("egg", "core/timer_ring");
    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/timer_ring"))
                    .withVertexShader(SHADER)
                    .withFragmentShader(SHADER)
                    .withVertexFormat(CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("RingData", UniformType.UNIFORM_BUFFER)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false).withCull(false).build());

    public TimerRingPipeline() {
        super("timer_ring", PIPELINE, "RingData", 64, 4 * 16, 16);
    }

    @Override
    public int batchLayer() { return 1; }

    public void draw(float x, float y, float inner, float outer, float progress, int track, int active) {
        if (outer <= inner || outer <= 0f) return;
        ByteBuffer data = beginItem();
        data.putFloat(x).putFloat(y).putFloat((outer + inner) * 0.5f).putFloat((outer - inner) * 0.5f);
        data.putFloat(Math.clamp(progress, 0f, 1f)).putFloat(0f).putFloat(0f).putFloat(0f);
        putColor(data, track);
        putColor(data, active);
        endItem();
    }

    private static void putColor(ByteBuffer data, int color) {
        data.putFloat(((color >>> 16) & 255) / 255f).putFloat(((color >>> 8) & 255) / 255f)
                .putFloat((color & 255) / 255f).putFloat((color >>> 24) / 255f);
    }
}
