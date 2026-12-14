package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import egg.client.ui.theme.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class ChainsTargetRenderer {
    private static final int CAP = 7, STEPS = CAP * 2, SIDES = 6;
    private static final float[] X = new float[STEPS], Y = new float[STEPS];
    private static final float[] C = new float[SIDES], S = new float[SIDES];
    static {
        for (int i = 0; i < STEPS; i++) {
            double a = Math.PI * ((i % CAP) / (CAP - 1.0) - 0.5 + i / CAP);
            X[i] = (float)Math.cos(a);
            Y[i] = (float)Math.sin(a);
        }
        for (int i = 0; i < SIDES; i++) {
            C[i] = Mth.cos(Mth.TWO_PI * i / SIDES);
            S[i] = Mth.sin(Mth.TWO_PI * i / SIDES);
        }
    }

    private LivingEntity current;
    private ByteBufferBuilder allocator, haloArena;
    private final Vector3f right = new Vector3f(), vertical = new Vector3f(), sample = new Vector3f();
    private long frame, acquired, seen, struck;
    private int hurt;
    private float spin, time, strikeAngle;
    private final Vector3f[] nodes = points(48);
    private final Vector3f[] positions = points(STEPS * SIDES);
    private final Vector3f[] normals = points(STEPS * SIDES);
    private final Vector3f along = new Vector3f(), radial = new Vector3f(), up = new Vector3f();
    private final Vector3f wide = new Vector3f(), depth = new Vector3f(), root = new Vector3f();

    private static Vector3f[] points(int count) {
        Vector3f[] result = new Vector3f[count];
        for (int i = 0; i < count; ++i) result[i] = new Vector3f();
        return result;
    }

    public void render(LivingEntity target, Vec3 camPos, float tickDelta,
                       float radiusScale, float speedScale, float sizeScale, int baseColor, boolean useHurtColor) {
        long now = System.nanoTime();
        if (target != null) {
            if (target != current) {
                current = target;
                acquired = now;
                struck = 0;
                hurt = 0;
            }
            seen = now;
        }
        if (current == null || !current.isAlive() || current.isRemoved()
                || current.level() != Minecraft.getInstance().level || EntityUtil.isNakedInvisible(current)
                || now - seen >= 210_000_000L) {
            clear();
            return;
        }
        float dt = frame == 0 ? 0 : Math.min(0.06f, (now - frame) * 1e-9f);
        frame = now;
        Vec3 feet = current.getPosition(tickDelta).subtract(camPos);
        if (current.hurtTime > hurt) {
            struck = now;
            strikeAngle = (float)Math.atan2(-feet.z, -feet.x);
        }
        hurt = current.hurtTime;
        float hit = struck == 0 ? 1f : Math.min(1f, (now - struck) / 550_000_000f);
        float enter = smooth((now - acquired) / 310_000_000f);
        float fade = 1 - smooth((now - seen) / 210_000_000f);
        float tension = Mth.sin(hit * Mth.PI) * (1-hit);
        time += dt;
        // The second strand runs at -18/25 speed. Wrap only when both phases agree.
        spin = (spin + dt * (0.46f * speedScale + tension * 1.8f)) % (25f * Mth.TWO_PI);
        float h = current.getBbHeight();
        float radius = Math.max(0.35f, current.getBbWidth() * 0.68f + radiusScale * 0.24f);
        float scale = (float)Math.sqrt(Math.clamp(sizeScale, 0.35f, 2.5f) / 1.1f);
        float y = (float)feet.y + h * 0.585f + 0.023f * Mth.sin(time * 1.9f);
        if (enter * fade < 0.012f) return;
        if (allocator == null) allocator = new ByteBufferBuilder(1024 * 1024);
        if (haloArena == null) haloArena = new ByteBufferBuilder(32768);
        int theme = Theme.getAccent();
        try {
            BufferBuilder halo = new BufferBuilder(haloArena, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
            for (int strand = 0; strand < 2; strand++) {
                boolean fine = strand == 1;
                float r = radius + (fine ? 0.067f : 0);
                int count = 2 * Math.clamp(Math.round(Mth.PI * r / ((fine ? 0.163f : 0.215f) * scale)), 6, 24);
                r *= 1 + 0.18f * (1-enter) + 0.12f * (1-fade) - tension * 0.12f;
                float step = Mth.TWO_PI / count;
                float phase = fine ? -spin * 0.72f : spin;
                float tilt = Math.min(0.16f, h * 0.087f);
                for (int i = 0; i < count; i++) {
                    float a = phase + step * i;
                    float swing = tilt * Mth.sin(a + 0.48f * time);
                    float drop = 0.5f + 0.5f * Mth.cos(3*a - spin);
                    float sag = fine ? tilt * (0.8f + 1.32f * drop * (1 - tension)) : 0;
                    float lift = (fine ? -1 : 1) * (1-enter) * 0.18f;
                    nodes[i].set((float)feet.x + r*Mth.cos(a), y + swing - sag + lift, (float)feet.z + r*Mth.sin(a));
                }
                for (int i = 0; i < count; i++) {
                    Vector3f prev = nodes[(i+count-1)%count], p = nodes[i], next = nodes[(i+1)%count];
                    float angle = phase + i*step;
                    along.set(next).sub(prev).normalize();
                    radial.set(Mth.cos(angle), 0, Mth.sin(angle));
                    up.set(along).cross(radial).normalize();
                    float twist = (i%2 == 0 ? 0.44f : 0.44f + Mth.PI * 0.5f) + 0.22f*Mth.sin(2*angle + time);
                    wide.set(up).mul(Mth.cos(twist)).fma(Mth.sin(twist), radial);
                    depth.set(along).cross(wide).normalize();
                    float distance = Math.abs(Mth.wrapDegrees((angle-strikeAngle) * (180f / Mth.PI))) / 180f;
                    float wave = Math.max(0, 1 - Math.abs(distance - hit*1.35f)*4.2f) * (1-hit*hit);
                    float gleam = Math.max(0, Mth.cos(angle*2 - time*3.1f));
                    gleam *= gleam;
                    float light = wave + 0.26f*gleam*gleam*gleam;
                    int tint = useHurtColor ? ColorUtil.interpolate(baseColor, 0xFFFF354B, wave) : baseColor;
                    float pitch = 0.5f * (p.distance(prev) + p.distance(next));
                    float intensity = (fine ? 0.095f : 0.145f) * (1f + light * 0.88f);
                    int glow = ColorUtil.withAlphaFloat(theme, intensity * enter * fade);
                    for (int k = 0; k < 3; k++) {
                        sample.set(p).lerp(next, k / 3f);
                        haloSpot(halo, sample, pitch * 0.96f, glow);
                    }
                    link(mesh, p, pitch, ColorUtil.withAlphaFloat(tint, enter*fade), light, fine);
                }
            }
            var built = mesh.build();
            if (built != null) MeshDrawUtil.drawLabeled(Pipelines.TARGET_CHAINS, built, "egg woven chains");
            var glowMesh = halo.build();
            if (glowMesh != null) MeshDrawUtil.drawLabeled(Pipelines.CHAIN_HALO, glowMesh, "egg chain halo");
        } finally {
            haloArena.discard();
            allocator.discard();
        }
    }

    private void haloSpot(BufferBuilder buf, Vector3f p, float radius, int color) {
        if (p.lengthSquared() < 0.0001f) return;
        right.set(p.z, 0, -p.x);
        if (right.lengthSquared() < 0.0001f) right.set(1, 0, 0);
        right.normalize(radius);
        vertical.set(p).cross(right).normalize(radius);
        for (int i = 0; i < 4; i++) {
            int u = i == 1 || i == 2 ? 1 : -1;
            int v = i < 2 ? -1 : 1;
            buf.addVertex(p.x + u*right.x + v*vertical.x, p.y + v*vertical.y,
                    p.z + u*right.z + v*vertical.z).setUv(u,v).setColor(color);
        }
    }

    // Two semicircles joined by straight rails. Rotate the cross-section with the link.
    private void link(BufferBuilder mesh, Vector3f p, float pitch, int color, float pulse, boolean fine) {
        float bend = pitch * 0.303f, wire = pitch * (fine ? 0.078f : 0.094f);
        for (int i = 0; i < STEPS; i++) {
            float x = (i < CAP ? 0.331f : -0.331f) * pitch + X[i]*bend;
            root.set(p).fma(x, along).fma(Y[i]*bend, wide);
            for (int j = 0; j < SIDES; j++) {
                int k = i*SIDES+j;
                normals[k].set(along).mul(X[i]*C[j]).fma(Y[i]*C[j], wide).fma(S[j], depth);
                positions[k].set(root).fma(wire, normals[k]);
            }
        }
        for (int i = 0; i < STEPS; i++) {
            int a = i*SIDES, b = (i+1)%STEPS*SIDES;
            for (int j = 0; j < SIDES; j++) {
                int next = (j+1)%SIDES;
                float band = fine ? 0.72f : 1f;
                vertex(mesh, a+j, color, pulse, band);
                vertex(mesh, b+j, color, pulse, band);
                vertex(mesh, b+next, color, pulse, band);
                vertex(mesh, a+next, color, pulse, band);
            }
        }
    }

    private void vertex(BufferBuilder mesh, int k, int color, float pulse, float band) {
        Vector3f p = positions[k], n = normals[k];
        mesh.addVertex(p.x,p.y,p.z).setUv(pulse,band).setColor(color).setNormal(n.x,n.y,n.z);
    }

    public void clear() {
        current = null;
        frame = struck = 0;
        spin = time = 0;
        if (haloArena != null) {
            haloArena.close();
            haloArena = null;
        }
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private static float smooth(float v) {
        float t = Math.clamp(v, 0f, 1f);
        return t*t*(3-2*t);
    }
}
