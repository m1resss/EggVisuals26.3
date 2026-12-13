package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 3D TargetESP renderer ("Цепи"): two crossing loops of interlocking 3D forged chain links
 * with acquire spread, hit clench/spin impulse, and metallic bevel shading.
 */
public final class ChainsTargetRenderer {
    private static final long ACQUIRE_TIME = 190_000_000L;
    private static final long RELEASE_TIME = 150_000_000L;
    private static final long HIT_TIME = 420_000_000L;

    private static final int CHAIN_LOOPS = 2;
    private static final int LINKS_PER_LOOP = 18;
    private static final int LINK_STEPS = 10; // stadium oval segments around one link
    private static final Vector3f LIGHT_DIR = new Vector3f(0.35f, 0.90f, 0.25f).normalize();

    private static final float[] OVAL_X = new float[LINK_STEPS];
    private static final float[] OVAL_Y = new float[LINK_STEPS];
    private static final float[] OVAL_NX = new float[LINK_STEPS];
    private static final float[] OVAL_NY = new float[LINK_STEPS];

    static {
        // Precompute clean stadium/oval ring path in XY plane (X = along chain, Y = link width)
        float halfLen = 1.0f;
        float halfWid = 0.56f;
        for (int i = 0; i < LINK_STEPS; i++) {
            float a = (i * Mth.TWO_PI) / LINK_STEPS;
            float ca = Mth.cos(a);
            float sa = Mth.sin(a);
            // Superellipse n=2.8 produces classic forged chain link silhouette with rounded ends
            float px = Math.signum(ca) * (float) Math.pow(Math.abs(ca), 0.72) * halfLen;
            float py = Math.signum(sa) * (float) Math.pow(Math.abs(sa), 0.72) * halfWid;
            OVAL_X[i] = px;
            OVAL_Y[i] = py;
            float len = Math.max(1.0e-4f, (float) Math.hypot(ca / halfLen, sa / halfWid));
            OVAL_NX[i] = (ca / halfLen) / len;
            OVAL_NY[i] = (sa / halfWid) / len;
        }
    }

    private LivingEntity current;
    private long acquiredAt;
    private long lastSeen;
    private long hitAt;
    private int lastHurtTime;
    private long lastFrameNanos;
    private float chainPhase;
    private float hitSpinBoost;
    private ByteBufferBuilder allocator;

    private final Matrix3f loopBasis = new Matrix3f();
    private final Vector3f centerPos = new Vector3f();
    private final Vector3f tangent = new Vector3f();
    private final Vector3f normalA = new Vector3f();
    private final Vector3f normalB = new Vector3f();
    private final Vector3f tmpN = new Vector3f();
    private final Vector3f[] outerTop = new Vector3f[LINK_STEPS];
    private final Vector3f[] outerBot = new Vector3f[LINK_STEPS];
    private final Vector3f[] innerTop = new Vector3f[LINK_STEPS];
    private final Vector3f[] innerBot = new Vector3f[LINK_STEPS];

    {
        for (int i = 0; i < LINK_STEPS; i++) {
            outerTop[i] = new Vector3f();
            outerBot[i] = new Vector3f();
            innerTop[i] = new Vector3f();
            innerBot[i] = new Vector3f();
        }
    }

    public void render(LivingEntity target, Vec3 camPos, float tickDelta,
                       float radiusScale, float speedScale, float sizeScale, int baseColor, boolean useHurtColor) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        if (target != null && target != current) {
            current = target;
            acquiredAt = now;
            lastHurtTime = target.hurtTime;
            hitAt = 0L;
            hitSpinBoost = 0.0f;
        }
        if (target != null) {
            lastSeen = now;
        }
        if (current == null || !current.isAlive() || current.isRemoved()
                || current.level() != Minecraft.getInstance().level
                || EntityUtil.isNakedInvisible(current) || now - lastSeen >= RELEASE_TIME) {
            clear();
            return;
        }

        if (current.hurtTime > lastHurtTime) {
            hitAt = now;
            hitSpinBoost = 3.2f;
        }
        lastHurtTime = current.hurtTime;

        float enter = smooth((now - acquiredAt) / (float) ACQUIRE_TIME);
        float release = target == null ? 1.0f - smooth((now - lastSeen) / (float) RELEASE_TIME) : 1.0f;
        float opacity = enter * release;
        if (opacity < 0.01f) return;

        hitSpinBoost *= (float) Math.exp(-dt * 5.8);
        chainPhase += dt * (0.55f * Math.max(0.25f, speedScale) + hitSpinBoost);

        float hitProgress = hitAt == 0L ? 1.0f : Mth.clamp((now - hitAt) / (float) HIT_TIME, 0.0f, 1.0f);
        float hitActive = (hitAt != 0L && hitProgress < 1.0f) ? 1.0f : 0.0f;
        float hitClench = hitActive * (float) Math.exp(-hitProgress * 6.5f) * Mth.sin(Math.min(hitProgress * 10.0f, Mth.PI));
        float hitFlash = (useHurtColor && hitActive > 0.0f)
                ? (1.0f - smooth(hitProgress / 0.78f)) * 0.88f
                : 0.0f;

        int activeColor = hitFlash > 0.01f
                ? ColorUtil.interpolate(baseColor, 0xFFFF2E2E, hitFlash)
                : baseColor;
        int finalColor = ColorUtil.withAlphaFloat(activeColor, opacity);

        Vec3 feet = current.getPosition(tickDelta).subtract(camPos);
        float height = current.getBbHeight();
        float width = current.getBbWidth();

        float acquireSpread = 1.0f + (1.0f - enter) * 0.42f;
        float clenchScale = 1.0f - hitClench * 0.17f;
        float orbitR = Math.max(0.46f, (width * 0.68f + 0.24f * (radiusScale / 0.95f)) * acquireSpread * clenchScale);
        float centerY = (float) feet.y + height * 0.54f;

        // Allocate enough for 2 loops * 18 links * 40 quads
        int quadsNeeded = CHAIN_LOOPS * LINKS_PER_LOOP * LINK_STEPS * 4;
        if (allocator == null) {
            allocator = new ByteBufferBuilder(quadsNeeded * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }

        float linkSize = 0.095f * Math.clamp(sizeScale, 0.4f, 2.2f) * (0.70f + 0.30f * enter);
        // Scale link length cleanly to circle circumference so links interlock tightly
        float circum = Mth.TWO_PI * orbitR;
        float linkLen = Math.max(linkSize * 1.15f, (circum / LINKS_PER_LOOP) * 0.66f);
        float tubeHalf = linkSize * 0.22f;

        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float age = (now - acquiredAt) / 1_000_000_000.0f;
            float hoverY = Mth.sin(age * 1.6f) * 0.055f;

            for (int loop = 0; loop < CHAIN_LOOPS; loop++) {
                float dir = (loop == 0) ? 1.0f : -1.0f;
                float tiltX = (loop == 0) ? 0.46f : -0.44f;
                float tiltZ = (loop == 0) ? 0.22f : -0.24f;
                float yaw = age * 0.32f * dir + loop * 0.78f;
                float yOff = (loop == 0 ? 0.05f : -0.05f) * height + hoverY * dir;

                loopBasis.identity().rotateY(yaw).rotateX(tiltX).rotateZ(tiltZ);

                for (int i = 0; i < LINKS_PER_LOOP; i++) {
                    float angle = (i / (float) LINKS_PER_LOOP) * Mth.TWO_PI + chainPhase * dir;
                    float ca = Mth.cos(angle);
                    float sa = Mth.sin(angle);

                    // Local position on ring in XZ plane
                    centerPos.set(ca * orbitR, 0.0f, sa * orbitR).mul(loopBasis)
                            .add((float) feet.x, centerY + yOff, (float) feet.z);
                    tangent.set(-sa, 0.0f, ca).mul(loopBasis).normalize();

                    // Alternate link roll by 90 degrees so consecutive links physically interlock
                    float twistRoll = (i % 2 == 0) ? 0.38f : 0.38f + Mth.HALF_PI;
                    Vector3f radial = new Vector3f(ca, 0.0f, sa).mul(loopBasis).normalize();
                    Vector3f binormal = new Vector3f(tangent).cross(radial).normalize();

                    float cr = Mth.cos(twistRoll);
                    float sr = Mth.sin(twistRoll);
                    normalA.set(radial).mul(cr).fma(sr, binormal).normalize();
                    normalB.set(radial).mul(-sr).fma(cr, binormal).normalize();

                    emitForgedLink(mesh, centerPos, tangent, normalA, normalB, linkLen, linkLen * 0.56f, tubeHalf, finalColor);
                }
            }

            var built = mesh.build();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.TARGET_CHAINS, built, "egg target chains 3d");
            }
        } finally {
            allocator.discard();
        }
    }

    private void emitForgedLink(BufferBuilder mesh, Vector3f center, Vector3f axisT, Vector3f axisW, Vector3f axisD,
                                float halfLen, float halfWid, float tubeHalf, int color) {
        for (int i = 0; i < LINK_STEPS; i++) {
            float cx = OVAL_X[i] * halfLen;
            float cy = OVAL_Y[i] * halfWid;
            float nx = OVAL_NX[i];
            float ny = OVAL_NY[i];

            float ox = cx + nx * tubeHalf;
            float oy = cy + ny * tubeHalf;
            float ix = cx - nx * tubeHalf;
            float iy = cy - ny * tubeHalf;

            setPoint(outerTop[i], center, axisT, axisW, axisD, ox, oy, tubeHalf);
            setPoint(outerBot[i], center, axisT, axisW, axisD, ox, oy, -tubeHalf);
            setPoint(innerTop[i], center, axisT, axisW, axisD, ix, iy, tubeHalf);
            setPoint(innerBot[i], center, axisT, axisW, axisD, ix, iy, -tubeHalf);
        }

        for (int i = 0; i < LINK_STEPS; i++) {
            int next = (i + 1) % LINK_STEPS;
            // Top face (+axisD)
            emitFace(mesh, outerTop[i], outerTop[next], innerTop[next], innerTop[i], 0.95f, color);
            // Bottom face (-axisD)
            emitFace(mesh, innerBot[i], innerBot[next], outerBot[next], outerBot[i], 0.55f, color);
            // Outer rim wall
            emitFace(mesh, outerBot[i], outerBot[next], outerTop[next], outerTop[i], 0.90f, color);
            // Inner rim wall
            emitFace(mesh, innerTop[i], innerTop[next], innerBot[next], innerBot[i], 0.45f, color);
        }
    }

    private static void setPoint(Vector3f out, Vector3f center, Vector3f t, Vector3f w, Vector3f d,
                                 float lt, float lw, float ld) {
        out.set(center)
                .fma(lt, t)
                .fma(lw, w)
                .fma(ld, d);
    }

    private void emitFace(BufferBuilder mesh, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float edgeSpec, int color) {
        tmpN.set(b).sub(a).cross(c.x - a.x, c.y - a.y, c.z - a.z);
        float diffuse = 0.55f;
        if (tmpN.lengthSquared() > 1.0e-6f) {
            tmpN.normalize();
            diffuse = Mth.clamp(tmpN.dot(LIGHT_DIR) * 0.5f + 0.5f, 0.0f, 1.0f);
        }
        mesh.addVertex(a.x, a.y, a.z).setUv(diffuse, edgeSpec).setColor(color);
        mesh.addVertex(b.x, b.y, b.z).setUv(diffuse, edgeSpec).setColor(color);
        mesh.addVertex(c.x, c.y, c.z).setUv(diffuse, edgeSpec).setColor(color);
        mesh.addVertex(d.x, d.y, d.z).setUv(diffuse, edgeSpec).setColor(color);
    }

    public void clear() {
        current = null;
        lastFrameNanos = 0L;
        lastHurtTime = 0;
        hitAt = 0L;
        hitSpinBoost = 0.0f;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private static float smooth(float v) {
        float t = Math.clamp(v, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
