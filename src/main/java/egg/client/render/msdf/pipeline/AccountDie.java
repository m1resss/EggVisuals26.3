package egg.client.render.msdf.pipeline;

import com.mojang.renderpearl.api.pipeline.*;
import egg.client.render.shader.CustomVertexFormats;
import egg.client.render.shader.RenderPipelineBuilder;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.util.concurrent.ThreadLocalRandom;

public final class AccountDie extends UniformArrayPipeline {
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("egg", "core/account_die");
    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/account_die"))
                    .withVertexShader(SHADER).withFragmentShader(SHADER)
                    .withVertexFormat(CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("DieData", UniformType.UNIFORM_BUFFER)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false).withCull(false).build());

    private static final float TURN = (float)(Math.PI * 2);
    private float fromX, fromY, toX = -.46f, toY = -.54f;
    private long started;
    private int face;

    public AccountDie() {
        super("account_die", PIPELINE, "DieData", 1, 32, 8);
    }

    @Override public int batchLayer() { return 1; }

    public float progress(long now) {
        return started == 0 ? 1f : Math.clamp((now-started)/620_000_000f, 0f, 1f);
    }

    private static float angle(float start, float end, float t) {
        // Fast launch, gentle braking, then a short settling motion.
        float left = 1-t;
        return end - (end-start)*left*left*left + .065f*(float)Math.sin(t*5*Math.PI)*t*t;
    }

    public void roll() {
        long now = System.nanoTime();
        float t = progress(now);
        fromX = angle(fromX,toX,t) % TURN;
        fromY = angle(fromY,toY,t) % TURN;
        face = (face + ThreadLocalRandom.current().nextInt(1,6)) % 6;
        float pitch = -.46f + (face == 4 ? .25f*TURN : face == 5 ? -.25f*TURN : 0f);
        float yaw = -.54f + (face % 4)*.25f*TURN;
        toX = pitch + TURN * Math.round((fromX-pitch)/TURN + 1f);
        toY = yaw + TURN * Math.round((fromY-yaw)/TURN + 1.35f);
        started = now;
    }

    public void draw(float x, float y, float hover, float opacity) {
        if (opacity <= .01f) return;
        float t = progress(System.nanoTime());
        float lift = (float)Math.sin(t*Math.PI);
        var data = beginItem();
        data.putFloat(x).putFloat(y-.9f*lift).putFloat(5.55f + hover*.36f).putFloat(opacity);
        data.putFloat(angle(fromX,toX,t) + .09f*hover).putFloat(angle(fromY,toY,t) - .13f*hover)
                .putFloat(hover).putFloat(lift);
        endItem();
    }
}
