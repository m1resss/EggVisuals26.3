package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class StarsTargetRenderer {
    private static final int STAR_COUNT = 4;
    private static final int CONTOUR_STEPS = 32;
    private static final long ENTER_TIME = 210_000_000L;
    private static final long RELEASE_TIME = 160_000_000L;
    private static final long HIT_DURATION = 520_000_000L;

    // Slender concave 4-point star contour rotated ~25.8 deg
    private static final float STAR_A = 0.34f;
    private static final float STAR_B = 0.96f;
    private static final float STAR_K = 0.42f;
    private static final float STAR_TILT = 0.45f;
    private static final float[] CONTOUR_X = new float[CONTOUR_STEPS];
    private static final float[] CONTOUR_Y = new float[CONTOUR_STEPS];
    private static final float[] CONTOUR_RIM_Z = new float[CONTOUR_STEPS];
    private static final float[] CONTOUR_SHADE = new float[CONTOUR_STEPS];

    private static final float[] SIZE_SCALES = {1.06f, 0.88f, 0.98f, 0.84f};
    private static final float[] ORBIT_INCLINE = {0.26f, -0.32f, 0.22f, -0.26f};
    private static final float[] SPIN_DIRS = {1.0f, -1.15f, 0.92f, -1.05f};

    static {
        float ct = Mth.cos(STAR_TILT);
        float st = Mth.sin(STAR_TILT);
        for (int i = 0; i < CONTOUR_STEPS; i++) {
            float t = (float) (i * Mth.TWO_PI / CONTOUR_STEPS);
            float dx = Mth.cos(t);
            float dy = Mth.sin(t);
            double termX = Math.pow(Math.abs(dx) / STAR_A, STAR_K);
            double termY = Math.pow(Math.abs(dy) / STAR_B, STAR_K);
            float r = (float) Math.pow(Math.max(termX + termY, 1.0e-6), -1.0 / STAR_K);
            float lx = dx * r;
            float ly = dy * r;
            // Rotate counterclockwise so primary long needle leans top-left <-> bottom-right
            CONTOUR_X[i] = lx * ct - ly * st;
            CONTOUR_Y[i] = lx * st + ly * ct;

            // Razor-thin edge tapering toward the 4 sharp tips
            float edgeRatio = Mth.clamp(r / STAR_B, 0.0f, 1.0f);
            CONTOUR_RIM_Z[i] = Mth.lerp(edgeRatio, 0.022f, 0.005f);
            CONTOUR_SHADE[i] = Mth.clamp(0.72f + 0.28f * (CONTOUR_Y[i] * 0.65f - CONTOUR_X[i] * 0.45f), 0.50f, 1.0f);
        }
    }

    private final Quaternionf starRot = new Quaternionf();
    private LivingEntity current;
    private long acquiredAt;
    private long lastSeen;
    private long hitAt;
    private int lastHurtTime;
    private long lastFrameNanos;
    private float orbitPhase;
    private float selfSpin;
    private float hitOrbitBoost;
    private float hitSpinBoost;
    private ByteBufferBuilder allocator;

    public void render(LivingEntity target, Camera camera, Vec3 camPos, float tickDelta,
                       float radiusScale, float speedScale, float sizeScale, int baseColor, boolean useHurtColor) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        if (target != null && target != current) {
            current = target;
            acquiredAt = now;
            lastHurtTime = target.hurtTime;
            hitAt = 0L;
            hitOrbitBoost = 0.0f;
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
            hitOrbitBoost = 5.4f;
            hitSpinBoost = 11.5f;
        }
        lastHurtTime = current.hurtTime;

        float enter = smooth((now - acquiredAt) / (float) ENTER_TIME);
        float release = target == null ? 1.0f - smooth((now - lastSeen) / (float) RELEASE_TIME) : 1.0f;
        float opacity = enter * release;
        if (opacity < 0.01f) return;

        // Exponentially damped angular momentum bursts for snappy non-wooden hit reaction
        float boostDecay = (float) Math.exp(-dt * 5.6);
        hitOrbitBoost *= boostDecay;
        hitSpinBoost *= boostDecay;

        orbitPhase += dt * (1.85f * Math.max(0.25f, speedScale) + hitOrbitBoost);
        selfSpin += dt * (1.45f * Math.max(0.25f, speedScale) + hitSpinBoost);

        float hitProgress = hitAt == 0L ? 1.0f : Mth.clamp((now - hitAt) / (float) HIT_DURATION, 0.0f, 1.0f);
        float hitActive = (hitAt != 0L && hitProgress < 1.0f) ? 1.0f : 0.0f;
        // Outward knock recoil + elastic inward rebound
        float hitRecoil = hitActive * (float) Math.exp(-hitProgress * 6.0f) * Mth.sin(hitProgress * Mth.PI * 2.2f);
        float hitScalePop = hitActive * (float) Math.exp(-hitProgress * 7.5f) * Mth.sin(Math.min(hitProgress * 12.0f, Mth.PI));
        float hitFlash = (useHurtColor && hitActive > 0.0f)
                ? (1.0f - smooth(hitProgress / 0.72f)) * 0.85f
                : 0.0f;

        Vec3 base = current.getPosition(tickDelta).subtract(camPos);
        float height = current.getBbHeight();
        float width = current.getBbWidth();
        float baseOrbitR = Math.max(0.56f, width * 0.65f + 0.34f * radiusScale);
        float centerY = (float) base.y + height * 0.54f;

        int activeColor = hitFlash > 0.01f
                ? ColorUtil.interpolate(baseColor, 0xFFFF3030, hitFlash)
                : baseColor;
        int finalColor = ColorUtil.withAlphaFloat(activeColor, opacity);

        // 64 quads per star (16 front + 16 back + 32 3D side rim)
        int totalVertices = STAR_COUNT * 64 * 4;
        if (allocator == null) {
            allocator = new ByteBufferBuilder(totalVertices * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < STAR_COUNT; i++) {
                float phase = i * (Mth.TWO_PI / STAR_COUNT);
                float angle = orbitPhase + phase;
                float starHitWave = hitRecoil * (1.0f + 0.16f * Mth.cos(phase + orbitPhase));
                float orbitR = Math.max(0.42f, baseOrbitR + starHitWave * 0.24f);

                float ox = Mth.cos(angle) * orbitR;
                float oz = Mth.sin(angle) * orbitR;
                float oy = Mth.sin(angle + i * 0.85f) * (height * Math.abs(ORBIT_INCLINE[i]))
                        + Mth.sin(orbitPhase * 1.1f + phase) * 0.06f;

                float sx = (float) base.x + ox;
                float sy = centerY + oy;
                float sz = (float) base.z + oz;

                float half = 0.28f * sizeScale * SIZE_SCALES[i]
                        * (0.72f + 0.28f * enter)
                        * (1.0f + hitScalePop * 0.24f);

                // Orient each slender 3D star tangentially + full 3D rotation so its thin edges catch light
                float yaw = -angle + selfSpin * SPIN_DIRS[i] * 0.55f;
                float pitch = ORBIT_INCLINE[i] * 1.35f + Mth.sin(selfSpin * 0.8f + phase) * 0.28f + hitRecoil * 0.45f;
                float roll = selfSpin * SPIN_DIRS[i] * 0.42f + Mth.cos(angle) * 0.20f;
                starRot.rotationYXZ(yaw, pitch, roll);

                emit3dStar(mesh, sx, sy, sz, half, starRot, finalColor);
            }
            var built = mesh.build();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.TARGET_STARS, built, "egg target stars 3d");
            }
        } finally {
            allocator.discard();
        }
    }

    private void emit3dStar(BufferBuilder mesh, float cx, float cy, float cz, float half, Quaternionf rot, int color) {
        float centerZ = half * 0.065f;

        Vector3f frontApex = new Vector3f(0.0f, 0.0f, centerZ).rotate(rot).add(cx, cy, cz);
        Vector3f backApex = new Vector3f(0.0f, 0.0f, -centerZ).rotate(rot).add(cx, cy, cz);

        Vector3f[] fRim = new Vector3f[CONTOUR_STEPS];
        Vector3f[] bRim = new Vector3f[CONTOUR_STEPS];
        float[] u = new float[CONTOUR_STEPS];
        float[] v = new float[CONTOUR_STEPS];

        for (int i = 0; i < CONTOUR_STEPS; i++) {
            float px = CONTOUR_X[i];
            float py = CONTOUR_Y[i];
            float rz = CONTOUR_RIM_Z[i] * half;

            fRim[i] = new Vector3f(px * half, py * half, rz).rotate(rot).add(cx, cy, cz);
            bRim[i] = new Vector3f(px * half, py * half, -rz).rotate(rot).add(cx, cy, cz);
            u[i] = px * 0.5f + 0.5f;
            v[i] = py * 0.5f + 0.5f;
        }

        // Front and back faceted sculpted halftone faces (step by 2: center -> i -> i+1 -> i+2)
        for (int i = 0; i < CONTOUR_STEPS; i += 2) {
            int i1 = (i + 1) % CONTOUR_STEPS;
            int i2 = (i + 2) % CONTOUR_STEPS;

            mesh.addVertex(frontApex.x, frontApex.y, frontApex.z).setUv(0.5f, 0.5f).setColor(color);
            mesh.addVertex(fRim[i].x, fRim[i].y, fRim[i].z).setUv(u[i], v[i]).setColor(color);
            mesh.addVertex(fRim[i1].x, fRim[i1].y, fRim[i1].z).setUv(u[i1], v[i1]).setColor(color);
            mesh.addVertex(fRim[i2].x, fRim[i2].y, fRim[i2].z).setUv(u[i2], v[i2]).setColor(color);

            mesh.addVertex(backApex.x, backApex.y, backApex.z).setUv(0.5f, 0.5f).setColor(color);
            mesh.addVertex(bRim[i2].x, bRim[i2].y, bRim[i2].z).setUv(u[i2], v[i2]).setColor(color);
            mesh.addVertex(bRim[i1].x, bRim[i1].y, bRim[i1].z).setUv(u[i1], v[i1]).setColor(color);
            mesh.addVertex(bRim[i].x, bRim[i].y, bRim[i].z).setUv(u[i], v[i]).setColor(color);
        }

        // Thin 3D extruded bevel walls along the star perimeter (negative u signals silver rim shader)
        for (int i = 0; i < CONTOUR_STEPS; i++) {
            int next = (i + 1) % CONTOUR_STEPS;
            float s0 = CONTOUR_SHADE[i];
            float s1 = CONTOUR_SHADE[next];

            mesh.addVertex(fRim[i].x, fRim[i].y, fRim[i].z).setUv(-1.0f, s0).setColor(color);
            mesh.addVertex(fRim[next].x, fRim[next].y, fRim[next].z).setUv(-1.0f, s1).setColor(color);
            mesh.addVertex(bRim[next].x, bRim[next].y, bRim[next].z).setUv(-1.0f, s1).setColor(color);
            mesh.addVertex(bRim[i].x, bRim[i].y, bRim[i].z).setUv(-1.0f, s0).setColor(color);
        }
    }

    public void clear() {
        current = null;
        lastFrameNanos = 0L;
        lastHurtTime = 0;
        hitAt = 0L;
        hitOrbitBoost = 0.0f;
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
