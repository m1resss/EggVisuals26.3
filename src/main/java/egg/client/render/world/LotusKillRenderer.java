package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.WalkAnimationHelper;
import java.util.IdentityHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import egg.client.render.WorldMeshBuffer;
import egg.client.util.ColorUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class LotusKillRenderer {
    private record Bloom(Vec3 origin, float height, EntityRenderState model, float size, int tint, long start, float phase) {}
    private final KillModelPass modelPass;
    private final IdentityHashMap<EntityRenderState, Float> poses = new IdentityHashMap<>();
    private final List<Bloom> blooms = new ArrayList<>();
    private ClientLevel world;
    private final Vector3f right = new Vector3f(), up = new Vector3f();
    private final Vector3f[] section = new Vector3f[8];

    public LotusKillRenderer(KillModelPass modelPass) {
        this.modelPass = modelPass;
        for (int i = 0; i < section.length; i++) section[i] = new Vector3f();
    }

    public void clear() {
        poses.clear();
        blooms.clear();
        world = null;
    }

    public boolean spawn(Minecraft mc, Vec3 origin, double height, EntityRenderState model, int color, boolean sound) {
        if (mc.level == null || mc.player == null) return false;
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        float h = (float) Math.clamp(height, 0.6, 2.5);
        if (blooms.size() >= 6) blooms.removeFirst();
        long now = System.nanoTime();
        blooms.add(new Bloom(origin, h, model, 0.55f + h * 0.25f, color, now,
                (now % 1000000000L) * 6.2831853e-9f));
        if (sound) world.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.65f, 1.48f, false);
        return true;
    }

    public boolean isRendering(EntityRenderState state) {
        return state != null && poses.containsKey(state);
    }

    public void applyPose(HumanoidRenderState state, HumanoidModel<?> model) {
        Float age = poses.get(state);
        if (age == null) return;
        float reach = ease(0.04f, 0.66f, age);
        float release = ease(0.68f, 1.16f, age);
        model.head.xRot = 0.23f - 0.57f * reach + 0.13f * release;
        model.head.zRot = 0.08f * reach;
        model.head.yRot *= 0.28f;
        model.body.xRot = 0.1f * (1f - reach);
        model.body.yRot = 0f;
        model.leftArm.xRot = model.rightArm.xRot = -0.22f + 0.43f * reach;
        model.leftArm.yRot = model.rightArm.yRot = 0f;
        model.rightArm.zRot = 0.12f + 1.03f * reach - 0.19f * release;
        model.leftArm.zRot = -model.rightArm.zRot;
        model.rightLeg.xRot = -0.14f * reach;
        model.leftLeg.xRot = 0.19f * reach;
        WalkAnimationHelper.setPartBend(model.rightLeg, 0.36f * reach, 6f);
        WalkAnimationHelper.setPartBend(model.leftLeg, 0.13f * reach, 6f);
    }

    private static Vec3 lifted(Bloom b, float t) {
        return b.origin.add(0, b.size * (0.32f * ease(0f, 0.65f, t) + 0.10f * ease(0.65f, 1.28f, t)), 0);
    }

    // The mask pass is OpenGL-only. Other backends submit the posed skin directly.
    public void queueFallback(Minecraft mc, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        poses.clear();
        if (blooms.isEmpty() || mc.level != world || GlStateSnapshot.isOpenGl()) return;
        long now = System.nanoTime();
        for (Bloom b : blooms) {
            float t = (now - b.start) * 1e-9f;
            if (b.model == null || t >= 1.22f) continue;
            poses.put(b.model, t);
            float scale = 1f - ease(0.49f, 1.22f, t);
            Vec3 offset = lifted(b, t).subtract(camera.pos);
            matrices.pushPose();
            try {
                matrices.translate(offset.x, offset.y + b.height * (1f - scale), offset.z);
                matrices.scale(scale, scale, scale);
                mc.getEntityRenderDispatcher().getRenderer(b.model).submit(b.model, matrices, queue, camera);
            } finally {
                matrices.popPose();
            }
        }
    }

    public void render(Minecraft mc, PoseStack matrices, Camera camera, WorldMeshBuffer mesh, Vec3 eye) {
        if (mc.level != world || mc.player == null) {
            clear();
            return;
        }
        if (blooms.isEmpty()) return;
        long now = System.nanoTime();
        blooms.removeIf(b -> now - b.start >= 1_900_000_000L);
        if (blooms.isEmpty()) return;
        right.set(1, 0, 0).rotate(camera.rotation());
        up.set(0, 1, 0).rotate(camera.rotation());
        VertexConsumer silk = mesh.getBuffer(RenderTypes.debugQuads());
        VertexConsumer light = mesh.getBuffer(RenderTypes.lightning());
        for (Bloom b : blooms) {
            float t = (now - b.start) * 1e-9f;
            Vec3 origin = lifted(b, t);
            Vec3 p = origin.subtract(eye);
            float visibility = ease(0.30f, 1.22f, (float) p.add(0, b.height * 0.6, 0).length());
            if (visibility <= 0f || p.lengthSqr() > 4096) continue;
            float front = -0.16f + 1.42f * Math.clamp((t - 0.30f) / 0.96f, 0f, 1f);
            if (b.model != null && t < 1.26f && GlStateSnapshot.isOpenGl()) {
                poses.put(b.model, t);
                try {
                    modelPass.render(mc, b.model, origin, b.height, matrices, camera, eye, Pipelines.LOTUS_MODEL,
                            front, ease(0.04f, 0.64f, t), t, visibility, b.tint);
                } finally {
                    poses.remove(b.model);
                }
            }
            float x = (float) p.x, y = (float) p.y, z = (float) p.z;
            float s = b.size;
            int pearl = ColorUtil.lerp(b.tint, 0xFFFFFFFF, 0.77f);
            float flash = ease(0.92f, 1.10f, t) * (1f - ease(1.10f, 1.36f, t));
            star(light, x, y + b.height, z, s * (0.06f + 0.36f * flash), pearl, flash * visibility);
            for (int i = 0; i < 22; i++) {
                boolean inner = (i & 1) != 0;
                float angle = b.phase + i * 2.399963f;
                float row = i / 21f;
                float age = (t - (0.30f + 0.96f * (row + 0.16f) / 1.42f)) * 1.8f;
                if (age <= 0f || age >= 1.42f) continue;
                float open = ease(0f, 0.42f, age);
                float lift = ease(0.47f, 1.39f, age);
                float turn = angle + (inner ? -1 : 1) * (0.26f*open + 1.22f*lift);
                float dx = (float) Math.cos(turn), dz = (float) Math.sin(turn);
                float spread = (inner ? 0.31f : 0.46f) * open;
                float rise = (inner ? 0.31f : 0.17f) + 0.15f * (1f-open);
                float grow = ease(0f, 0.21f, age) * (1f - ease(0.62f, 1.22f, age));
                float radius = s * (0.16f + lift * (inner ? 0.54f : 0.86f));
                float baseY = y + b.height * row + s * lift * (0.52f + 0.11f*(i%3));
                float opacity = visibility * ease(0f, 0.12f, age) * (1f-ease(0.62f, 1.16f, age));
                if (opacity > 0.005f) {
                    petal(silk, light, x + dx*radius, baseY, z + dz*radius, dx, dz, spread, rise,
                            s*grow, inner ? 0.092f : 0.128f, b.tint, pearl, opacity);
                }
                // A glint follows each tip, then continues on its own as the petal dissolves.
                float tip = radius + s * spread * Math.max(grow, lift * 0.42f);
                float glint = ease(0.21f, 0.45f, age) * (1f-ease(0.8f, 1.42f, age));
                float pulse = 0.73f + 0.27f * (float) Math.cos(age * 14 + i * 2.4);
                star(light, x + dx*tip, baseY + s*(rise*grow + 0.5f*lift), z + dz*tip,
                        s * (0.042f + 0.062f*pulse), pearl, visibility*glint*pulse);
            }
        }
    }

    // Adjacent cross sections share a raised central vein and two curved wings.
    private void petal(VertexConsumer silk, VertexConsumer light, float x, float y, float z,
                       float dx, float dz, float spread, float rise, float size, float width,
                       int tint, int pearl, float alpha) {
        int shade = ColorUtil.lerp(tint, 0xFF3B185E, 0.38f);
        int prev = 0;
        for (int j = 0; j <= 10; j++) {
            int k = (j & 1) * 4;
            float u = j * 0.1f;
            float bow = 4f*u*(1f-u);
            float w = size * width * bow * (0.57f + 0.75f*u);
            float r = size * spread * u;
            float cx = x + dx*r, cz = z + dz*r;
            float cy = y + size * (rise*u - 0.11f*bow);
            float fold = size * 0.076f * bow;
            float vein = size * (0.004f + 0.006f*bow);
            section[k].set(cx - dz*w, cy + fold*0.28f, cz + dx*w);
            section[k+1].set(cx - dz*vein, cy + fold, cz + dx*vein);
            section[k+2].set(cx + dz*vein, cy + fold, cz - dx*vein);
            section[k+3].set(cx + dz*w, cy - fold*0.28f, cz - dx*w);
            int tone = ColorUtil.lerp(shade, pearl, u*u);
            if (j > 0) {
                int a = 4-k;
                strip(silk, a, k, prev, tone, 155f*alpha);
                strip(light, a+1, k+1, pearl, pearl, 185f*alpha);
                strip(silk, a+2, k+2, prev, tone, 102f*alpha);
            }
            prev = tone;
        }
    }

    private void strip(VertexConsumer out, int a, int b, int from, int to, float alpha) {
        point(out, section[a], from, alpha);
        point(out, section[b], to, alpha);
        point(out, section[b+1], to, alpha);
        point(out, section[a+1], from, alpha);
    }

    private static void point(VertexConsumer out, Vector3f p, int color, float alpha) {
        out.addVertex(p.x, p.y, p.z).setColor(ColorUtil.withAlpha(color, (int) alpha));
    }

    private void star(VertexConsumer out, float x, float y, float z, float size, int color, float alpha) {
        if (alpha < 0.01f) return;
        for (int i = 0; i < 4; i++) {
            float sign = i < 2 ? 1f : -1f;
            Vector3f axis = (i & 1) == 0 ? up : right;
            Vector3f side = axis == up ? right : up;
            float length = size * sign * (axis == up ? 1f : 0.72f);
            float w = size * 0.135f;
            int edge = ColorUtil.withAlpha(color, (int) (alpha*135));
            out.addVertex(x, y, z).setColor(ColorUtil.withAlpha(0xFFFFFFFF, (int) (alpha*255)));
            out.addVertex(x+w*side.x, y+w*side.y, z+w*side.z).setColor(edge);
            out.addVertex(x+length*axis.x, y+length*axis.y, z+length*axis.z).setColor(ColorUtil.withAlpha(color, 0));
            out.addVertex(x-w*side.x, y-w*side.y, z-w*side.z).setColor(edge);
        }
    }

    private static float ease(float start, float end, float t) {
        float u = Math.clamp((t-start)/(end-start), 0f, 1f);
        return u*u*(3f-2f*u);
    }
}
