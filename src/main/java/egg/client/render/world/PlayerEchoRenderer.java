package egg.client.render.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import egg.client.render.WorldMeshBuffer;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Random;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3f;
import egg.client.util.ColorUtil;
import java.util.Comparator;
import java.util.List;

public final class PlayerEchoRenderer {
    private static final int MAX_ECHOES = 4;
    private static final long LIFE = 1_300_000_000L;
    private final List<EchoEntry> entries = new ArrayList<>();
    private final KillModelPass pass = new KillModelPass();

    public void captureAt(Player player, Vec3 originPos, Vec3 destination) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || player == null || originPos == null) return;

        float tickDelta = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EntityRenderState model = captureModel(client.getEntityRenderDispatcher().getRenderer(player), player, tickDelta);
        model.nameTag = null;
        model.outlineColor = EntityRenderState.NO_OUTLINE;
        model.shadowPieces.clear();
        model.shadowRadius = 0;
        model.leashStates = null;
        model.displayFireAnimation = false;
        model.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        if (model instanceof LivingEntityRenderState living) living.hasRedOverlay = false;

        Vec3 delta = destination != null ? destination.subtract(originPos) : Vec3.ZERO;
        Vec3 travelDir = delta.lengthSqr() > 1.0e-4 ? delta.normalize() : Vec3.ZERO;

        if (entries.size() >= MAX_ECHOES) {
            entries.removeFirst();
        }
        float height = Math.max(.4f, player.getBbHeight());
        float angle = (float) Math.atan2(travelDir.z, travelDir.x);
        float body = model instanceof LivingEntityRenderState living ? living.bodyRot : player.getYRot();
        entries.add(new EchoEntry(client.level, originPos, travelDir, height, angle, model,
                fragments(height, body, angle, player.getId()), System.nanoTime()));
    }

    private static <S extends EntityRenderState> S captureModel(EntityRenderer<? super Player, S> renderer,
                                                               Player player, float tickDelta) {
        S snapshot = renderer.createRenderState();
        renderer.extractRenderState(player, snapshot, tickDelta);
        return snapshot;
    }

    private static Fragment[] fragments(float height, float yaw, float angle, int id) {
        Random random = new Random(id);
        Fragment[] parts = new Fragment[92];
        float cos = Mth.cos((float)Math.toRadians(yaw)), sin = Mth.sin((float)Math.toRadians(yaw));
        for (int i = 0; i < parts.length; i++) {
            float y = .025f + .96f * random.nextFloat();
            float half = y > .74f ? .13f : y > .37f ? .22f : .115f;
            float side = (random.nextFloat()*2 - 1) * half;
            float front = (random.nextBoolean() ? 1 : -1) * (y > .74f ? .118f : .06f);
            float x = side*cos - front*sin, z = side*sin + front*cos;
            float along = x*Mth.cos(angle) + z*Mth.sin(angle);
            float release = .19f + .43f*(1-y) - .18f*along + .11f*(random.nextFloat()-.5f);
            parts[i] = new Fragment(new Vec3(x*height,y*height,z*height), release,
                    .22f + random.nextFloat()*.15f, 1.15f + random.nextFloat()*2.2f,
                    .012f + random.nextFloat()*.026f, random.nextFloat()*6.283f);
        }
        return parts;
    }

    public void render(Camera camera, GpuBufferSlice fog, int tint) {
        if (entries.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        entries.removeIf(e -> e.world != mc.level || now - e.started >= LIFE);
        if (entries.isEmpty() || !GlStateSnapshot.isOpenGl()) return;
        Vec3 eye = camera.position();
        entries.sort(Comparator.comparingDouble((EchoEntry e) -> e.origin.distanceToSqr(eye)).reversed());
        GpuBufferSlice previous = RenderSystem.getShaderFog();
        try {
            RenderSystem.setShaderFog(fog);
            PoseStack matrices = new PoseStack();
            for (EchoEntry e : entries) {
                float t = (now - e.started) / (float)LIFE;
                if (t >= .75f || e.origin.distanceToSqr(eye) > 4096) continue;
                float alpha = .72f * smooth(t/.05f) * (1-smooth((t-.52f)/.22f));
                if (alpha < .003f) continue;
                pass.render(mc, e.model, e.origin, e.height, matrices, camera, eye, Pipelines.PLAYER_ECHO,
                        0f, t, t*1.3f, alpha, tint, e.angle);
            }
        } finally {
            RenderSystem.setShaderFog(previous);
        }
    }

    public void renderFragments(WorldMeshBuffer mesh, Vec3 eye, int tint) {
        if (entries.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        var camera = mc.gameRenderer.mainCamera();
        Vector3f right = new Vector3f(1,0,0).rotate(camera.rotation());
        Vector3f up = new Vector3f(0,1,0).rotate(camera.rotation());
        VertexConsumer light = mesh.getBuffer(RenderTypes.lightning());
        for (EchoEntry e : entries) {
            if (e.world != mc.level || e.origin.distanceToSqr(eye) > 4096) continue;
            float t = (now-e.started)/(float)LIFE;
            Vec3 offset = e.origin.subtract(eye);
            double distance = Math.sqrt(offset.lengthSqr());
            for (Fragment f : e.parts) {
                float u = (t-f.release)/f.duration;
                if (u <= 0 || u >= 1) continue;
                float fade = smooth(u/.13f) * (1-smooth((u-.34f)/.66f)) * (1-smooth((t-.88f)/.12f));
                double travel = Math.min(f.range, distance*.72) * u*(.24 + .76*u);
                float bend = .17f * Mth.sin(u*Mth.PI);
                float x = (float)(offset.x + f.start.x + e.direction.x*travel) + bend*Mth.cos(f.phase);
                float y = (float)(offset.y + f.start.y + e.direction.y*travel) + bend*(.75f + Mth.sin(f.phase));
                float z = (float)(offset.z + f.start.z + e.direction.z*travel) + bend*Mth.sin(f.phase);
                float size = f.size * (1f - .62f*u);
                int color = ColorUtil.lerp(tint, 0xFFFFFFFF, .56f*(1-u));
                quad(light,right,up,x,y,z,size*1.95f,ColorUtil.withAlphaFloat(tint,.085f*fade));
                quad(light,right,up,x,y,z,size,ColorUtil.withAlphaFloat(color,.88f*fade));
            }
        }
    }

    private static void quad(VertexConsumer out, Vector3f r, Vector3f v, float x, float y, float z, float size, int col) {
        float ax = (r.x+v.x)*size, ay = (r.y+v.y)*size, az = (r.z+v.z)*size;
        float bx = (r.x-v.x)*size, by = (r.y-v.y)*size, bz = (r.z-v.z)*size;
        out.addVertex(x-ax,y-ay,z-az).setColor(col);
        out.addVertex(x+bx,y+by,z+bz).setColor(col);
        out.addVertex(x+ax,y+ay,z+az).setColor(col);
        out.addVertex(x-bx,y-by,z-bz).setColor(col);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }

    public void endFrame() { pass.endFrame(); }

    public void clear() {
        entries.clear();
        pass.clear();
    }

    private record Fragment(Vec3 start, float release, float duration, float range, float size, float phase) {}
    private record EchoEntry(ClientLevel world, Vec3 origin, Vec3 direction, float height, float angle,
                             EntityRenderState model, Fragment[] parts, long started) {}
}