package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.render.WorldMeshBuffer;
import egg.client.util.ColorUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class SeraphPopRenderer {
    private record Pop(Entity owner, Vec3 origin, float height, float yaw, int base, int tip,
                       float scale, boolean halo, long started) {}

    private final List<Pop> pops = new ArrayList<>();
    private ClientLevel world;
    private final Vector3f center = new Vector3f(), side = new Vector3f(), up = new Vector3f(), back = new Vector3f();
    private final Vector3f[] section = new Vector3f[8];

    public SeraphPopRenderer() {
        for (int i = 0; i < section.length; i++) section[i] = new Vector3f();
    }

    public synchronized void clear() {
        pops.clear();
        world = null;
    }

    public synchronized void spawn(Minecraft mc, Entity owner, Vec3 origin, boolean gold, int tint,
                                   float scale, boolean halo) {
        if (mc.level == null || mc.player == null) return;
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        float yaw = owner instanceof LivingEntity living ? living.yBodyRot
                : owner == null ? mc.player.getYRot() : owner.getYRot();
        float height = owner == null ? 1.8f : Math.clamp(owner.getBbHeight(), 0.6f, 3f);
        int base = gold ? 0xFF42EABE : ColorUtil.lerp(tint, 0xFF252345, 0.22f);
        int tip = gold ? 0xFFFFD477 : ColorUtil.lerp(tint, 0xFFFFFFFF, 0.55f);
        if (pops.size() >= 8) pops.removeFirst();
        pops.add(new Pop(owner, origin, height, yaw, base, tip, scale, halo, System.nanoTime()));
    }

    public synchronized void render(Minecraft mc, WorldMeshBuffer mesh, Vec3 eye, Camera camera, float delta) {
        if (world != mc.level || mc.player == null) {
            clear();
            return;
        }
        if (pops.isEmpty()) return;
        long now = System.nanoTime();
        pops.removeIf(p -> now - p.started >= 1_280_000_000L);
        if (pops.isEmpty()) return;
        VertexConsumer body = mesh.getBuffer(RenderTypes.debugQuads());
        VertexConsumer glow = mesh.getBuffer(RenderTypes.lightning());
        for (Pop p : pops) {
            float t = (now - p.started) * 1e-9f;
            boolean first = p.owner == mc.player && mc.options.getCameraType().isFirstPerson();
            float size = p.scale;
            float alpha;
            if (first) {
                if (t >= 0.65f) continue;
                side.set(1, 0, 0).rotate(camera.rotation());
                up.set(0, 1, 0).rotate(camera.rotation());
                back.set(0, 0, -1).rotate(camera.rotation());
                center.set(back).mul(1.05f).fma(-0.25f, up);
                size = 0.38f;
                alpha = 0.62f * (1f - ease(0.28f, 0.65f, t));
            } else {
                Entity e = p.owner;
                if (e != null && (e.isRemoved() || e.level() != world)) continue;
                Vec3 pos = (e == null ? p.origin : e.getPosition(delta)).subtract(eye);
                if (pos.lengthSqr() > 4096) continue;
                float yaw = e instanceof LivingEntity living ? Mth.rotLerp(delta, living.yBodyRotO, living.yBodyRot) : p.yaw;
                float angle = (float) Math.toRadians(yaw);
                float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
                side.set(c, 0, s);
                up.set(0, 1, 0);
                back.set(s, 0, -c);
                center.set((float)pos.x, (float)pos.y + p.height * 0.67f, (float)pos.z).fma(0.23f, back);
                alpha = ease(0.34f, 1.15f, center.length());
                if (alpha <= 0.001f) continue;
                if (p.halo) halo(glow, p, t, alpha);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int i = 0; i < 16; i++) {
                    feather(body, glow, p, sign, i, t, size, alpha, first);
                }
            }
        }
    }

    private void feather(VertexConsumer body, VertexConsumer glow, Pop p, int sign, int i,
                         float t, float size, float opacity, boolean first) {
        boolean cover = i >= 10;
        float u = cover ? (i - 10) / 5f : i / 9f;
        float age = t - 0.085f * u - (cover ? 0.045f : 0f);
        if (age <= 0 || age > 1.14f) return;
        float open = 1f - (float)Math.pow(1f - Math.min(1f, age / 0.32f), 3);
        float beat = ease(0.26f, 0.53f, age);
        float drift = ease(0.48f, 1.14f, age);
        float alpha = opacity * ease(0, 0.065f, age) * (1f - ease(0.62f, 1.14f, age));
        if (alpha < 0.005f) return;
        float span = size * (0.25f + 0.75f * open) * (1f - 0.63f * drift);
        float lean = 0.68f * (1f - open) - 0.30f * beat + 0.45f * drift;
        float a = 0.85f - 1.67f * u + lean;
        float cs = (float)Math.cos(a), sn = (float)Math.sin(a);
        float len = span * (cover ? 0.66f : 1.34f) * (1.14f - 0.49f*u);
        float rootX = (first ? 0.69f : 0.13f) + span * (cover ? 0.03f : 0.31f) + size*drift*(0.62f + 0.34f*u);
        float rootY = span * (0.22f - 0.28f*u) + size*drift*(0.45f + 0.42f*(i%3));
        float rootZ = span * (cover ? 0.015f : 0.14f);
        int pearl = ColorUtil.lerp(p.tip, 0xFFFFFFFF, 0.72f);
        int base = cover ? p.base : ColorUtil.lerp(p.base, p.tip, 0.38f);
        int last = base;
        // A curved shaft with two differently lit vanes and a luminous central seam.
        for (int j = 0; j <= 7; j++) {
            float v = j / 7f;
            float arc = v * (1f - v);
            float x = rootX + len * (cs*v + 0.42f*sn*arc);
            float y = rootY + len * (sn*v - 0.42f*cs*arc);
            float z = rootZ + len * v * (0.35f - 0.48f*beat + 0.16f*u) + span*arc*0.42f;
            float w = span * (cover ? 0.36f : 0.52f) * arc * (1.36f - 0.78f*v);
            float line = span * 0.009f * (1f - v*v);
            int k = (j & 1)*4;
            point(section[k], sign*(x-sn*w), y+cs*w, z+w*0.42f);
            point(section[k+1], sign*(x-sn*line), y+cs*line, z);
            point(section[k+2], sign*(x+sn*line), y-cs*line, z);
            point(section[k+3], sign*(x+sn*w), y-cs*w, z+w*0.57f);
            float flare = Math.max(0, 1f - Math.abs(v - age*3.1f + 0.22f) * 3f);
            int tone = ColorUtil.lerp(ColorUtil.lerp(base, p.tip, v), pearl, flare*0.72f);
            if (j != 0) {
                int prev = 4-k;
                strip(body, prev, k, last, tone, alpha*175);
                strip(glow, prev+1, k+1, pearl, pearl, alpha*220);
                strip(body, prev+2, k+2, last, tone, alpha*112);
            }
            last = tone;
            if (j == 7) {
                float spark = ease(0.18f, 0.4f, age) * (1f - ease(0.42f, 0.96f, age));
                float r = size * (0.025f + 0.043f*spark);
                diamond(glow, sign*x, y, z, r, pearl, alpha * spark);
            }
        }
    }

    private void halo(VertexConsumer glow, Pop p, float t, float opacity) {
        float alpha = opacity * ease(0.04f, 0.20f, t) * (1f-ease(0.48f, 0.89f, t));
        if (alpha < 0.005f) return;
        float y = p.height * 0.33f + 0.18f + t*0.21f;
        float r = 0.38f * p.scale * (0.56f + 0.44f * ease(0, 0.25f, t));
        for (int i = 0; i <= 64; i++) {
            float a = (float)(Math.TAU * i / 64) + t*1.8f;
            float c = (float)Math.cos(a), s = (float)Math.sin(a);
            float h = y + s*0.065f;
            int k = (i&1)*4;
            point(section[k], c*r, h-0.012f, s*r-0.23f);
            point(section[k+1], c*r, h+0.012f, s*r-0.23f);
            if (i%16 != 0 && i%16 != 1) strip(glow, 4-k, k, p.tip, p.tip, 210*alpha);
            if (i%16 == 0) diamond(glow, c*r, h, s*r-0.23f, 0.068f, p.tip, alpha);
        }
    }

    private void diamond(VertexConsumer out, float x, float y, float z, float r, int color, float alpha) {
        if (alpha < 0.01f) return;
        int bright = ColorUtil.withAlpha(0xFFFFFFFF, (int)(255*alpha));
        int edge = ColorUtil.withAlpha(color, (int)(155*alpha));
        emit(out, point(section[0], x, y+r, z), bright);
        emit(out, point(section[0], x+r*0.42f, y, z), edge);
        emit(out, point(section[0], x, y-r, z), bright);
        emit(out, point(section[0], x-r*0.42f, y, z), edge);
    }

    private Vector3f point(Vector3f v, float x, float y, float z) {
        return v.set(center).fma(x, side).fma(y, up).fma(z, back);
    }

    private void strip(VertexConsumer out, int a, int b, int from, int to, float alpha) {
        int start = ColorUtil.withAlpha(from, (int)alpha);
        int end = ColorUtil.withAlpha(to, (int)alpha);
        emit(out, section[a], start);
        emit(out, section[b], end);
        emit(out, section[b+1], end);
        emit(out, section[a+1], start);
    }

    private static void emit(VertexConsumer out, Vector3f v, int color) {
        out.addVertex(v.x, v.y, v.z).setColor(color);
    }

    private static float ease(float start, float end, float t) {
        float u = Math.clamp((t-start)/(end-start), 0f, 1f);
        return u*u*(3f-2f*u);
    }
}
