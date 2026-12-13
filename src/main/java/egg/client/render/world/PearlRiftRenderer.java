package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import egg.client.render.WorldMeshBuffer;
import egg.client.render.shader.CausticUniforms;
import egg.client.render.shader.CausticUniformStorage;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 3D Projectile Impact Visualizer:
 * - Ender Pearl Landing Rift Portal (swirling void core, countdown arc, spiraling particles & collapse burst)
 * - Archery Bullseye Reticle for Bow / Crossbow / Trident (tension-converging crosshair & compass ticks)
 * - Alchemical Potion Splash Seal with rising bubbling droplets for Potions & XP Bottles
 */
public final class PearlRiftRenderer {
    public enum ImpactKind {
        ARCHERY,
        POTION
    }

    private static final PearlRiftRenderer INSTANCE = new PearlRiftRenderer();
    private static final float CLOSE_DURATION_SEC = 0.42f;
    private static final int RIFT_PARTICLE_COUNT = 26;
    private static final int POTION_BUBBLE_COUNT = 18;
    private static final int ARCHERY_GLINT_COUNT = 10;

    private final Map<Integer, ActiveRift> activeRifts = new LinkedHashMap<>();
    private final Map<Integer, ThematicImpact> thematicImpacts = new LinkedHashMap<>();
    private final List<ClosingRift> closingRifts = new ArrayList<>();
    private final Random random = new Random();

    private ByteBufferBuilder quadAllocator;
    private ClientLevel lastWorld;
    private long lastFrameNanos = 0L;
    private long frameId = 1L;
    private float simTime = 0.0f;

    private PearlRiftRenderer() {
    }

    public static PearlRiftRenderer getInstance() {
        return INSTANCE;
    }

    public void submitPortal(int key, Vec3 impactPos, Direction side, int timeMs,
                             boolean inFlight, int accentColor, float radius) {
        if (impactPos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;
        if (lastWorld != mc.level) {
            clear();
            lastWorld = mc.level;
        }

        Direction resolvedSide = side != null ? side : Direction.UP;
        float clampedR = Mth.clamp(radius, 0.25f, 1.40f);
        int clampedMs = Math.max(0, timeMs);

        ActiveRift existing = activeRifts.get(key);
        if (existing == null) {
            existing = new ActiveRift(key, impactPos, resolvedSide, clampedMs, inFlight,
                    accentColor, clampedR, frameId, makeRiftParticles(RIFT_PARTICLE_COUNT));
            activeRifts.put(key, existing);
        } else {
            // Keep higher-priority in-flight submission if both Trajectories & PearlPredict submit on the same frame
            if (existing.lastSubmitFrame == frameId && existing.inFlight) {
                return;
            }
            if (existing.smoothPos.distanceToSqr(impactPos) > 9.0) {
                existing.smoothPos = impactPos;
            }
            existing.targetPos = impactPos;
            existing.side = resolvedSide;
            existing.timeMs = clampedMs;
            if (inFlight && !existing.inFlight) {
                existing.initialTimeMs = Math.max(120, clampedMs);
            } else if (!inFlight) {
                existing.initialTimeMs = Math.max(120, clampedMs);
            } else if (clampedMs > existing.initialTimeMs) {
                existing.initialTimeMs = clampedMs;
            }
            existing.inFlight = inFlight;
            existing.accentColor = accentColor;
            existing.radius = clampedR;
            existing.lastSubmitFrame = frameId;
        }
    }

    public void submitThematicImpact(int key, ImpactKind kind, Vec3 impactPos, Direction side,
                                     float tension, int accentColor, float radius) {
        if (impactPos == null || kind == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;
        if (lastWorld != mc.level) {
            clear();
            lastWorld = mc.level;
        }

        Direction resolvedSide = side != null ? side : Direction.UP;
        float clampedR = Mth.clamp(radius, 0.25f, 1.40f);
        float clampedT = Mth.clamp(tension, 0.0f, 1.0f);

        ThematicImpact existing = thematicImpacts.get(key);
        if (existing == null || existing.kind != kind) {
            int count = kind == ImpactKind.POTION ? POTION_BUBBLE_COUNT : ARCHERY_GLINT_COUNT;
            existing = new ThematicImpact(key, kind, impactPos, resolvedSide, clampedT,
                    accentColor, clampedR, frameId, makeRiftParticles(count));
            thematicImpacts.put(key, existing);
        } else {
            if (existing.lastSubmitFrame == frameId) return;
            if (existing.smoothPos.distanceToSqr(impactPos) > 9.0) {
                existing.smoothPos = impactPos;
            }
            existing.targetPos = impactPos;
            existing.side = resolvedSide;
            existing.tension = clampedT;
            existing.accentColor = accentColor;
            existing.radius = clampedR;
            existing.lastSubmitFrame = frameId;
        }
    }

    public void renderWorld3D(Camera camera, WorldMeshBuffer immediate, Vec3 camPos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            clear();
            return;
        }
        if (lastWorld != mc.level) {
            clear();
            lastWorld = mc.level;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) * 1.0e-9f, 0.001f, 0.05f);
        lastFrameNanos = now;
        simTime += dt;

        Iterator<Map.Entry<Integer, ActiveRift>> it = activeRifts.entrySet().iterator();
        while (it.hasNext()) {
            ActiveRift rift = it.next().getValue();
            if (rift.lastSubmitFrame != frameId) {
                if (rift.inFlight && rift.key >= 0) {
                    closingRifts.add(new ClosingRift(rift.smoothPos, rift.side, rift.accentColor, rift.radius, makeBurstSparks()));
                }
                it.remove();
            }
        }

        thematicImpacts.entrySet().removeIf(e -> e.getValue().lastSubmitFrame != frameId);

        Iterator<ClosingRift> closeIt = closingRifts.iterator();
        while (closeIt.hasNext()) {
            ClosingRift cr = closeIt.next();
            cr.age += dt;
            if (cr.age >= CLOSE_DURATION_SEC) {
                closeIt.remove();
            }
        }

        if (activeRifts.isEmpty() && thematicImpacts.isEmpty() && closingRifts.isEmpty()) {
            frameId++;
            return;
        }

        if (quadAllocator == null) {
            quadAllocator = new ByteBufferBuilder(4096);
        }

        Vector3f camRight = new Vector3f(1, 0, 0).rotate(camera.rotation());
        Vector3f camUp = new Vector3f(0, 1, 0).rotate(camera.rotation());
        VertexConsumer lightBuf = immediate.getBuffer(RenderTypes.lightning());

        try {
            // 1. Ender Pearl Rifts
            for (ActiveRift rift : activeRifts.values()) {
                float posLerp = 1.0f - (float) Math.exp(-(rift.inFlight ? 16.0f : 26.0f) * dt);
                rift.smoothPos = rift.smoothPos.lerp(rift.targetPos, posLerp);
                rift.openAnim = Math.min(1.0f, rift.openAnim + dt * 5.8f);

                float openEase = 1.0f - (1.0f - rift.openAnim) * (1.0f - rift.openAnim) * (1.0f - rift.openAnim);
                float ratio = rift.inFlight
                        ? Mth.clamp((float) rift.timeMs / Math.max(120.0f, rift.initialTimeMs), 0.0f, 1.0f)
                        : 1.0f;

                float portalScaleR = rift.radius * 1.48f * (0.25f + 0.75f * openEase);
                drawImpactQuad(Pipelines.PEARL_RIFT, "egg pearl rift",
                        rift.smoothPos, rift.side, camPos, portalScaleR,
                        ratio, simTime, rift.inFlight ? 1.0f : 0.0f, 1.25f,
                        0.95f * openEase, openEase, 0.0f, rift.accentColor);

                emitVortexParticles(lightBuf, rift.particles, rift.smoothPos, rift.side,
                        rift.radius, rift.openAnim, rift.inFlight, rift.accentColor, dt, camPos, camRight, camUp);
            }

            // 2. Thematic Archery & Potion Impacts
            for (ThematicImpact imp : thematicImpacts.values()) {
                float posLerp = 1.0f - (float) Math.exp(-22.0f * dt);
                imp.smoothPos = imp.smoothPos.lerp(imp.targetPos, posLerp);
                imp.openAnim = Math.min(1.0f, imp.openAnim + dt * 6.5f);

                float openEase = 1.0f - (1.0f - imp.openAnim) * (1.0f - imp.openAnim) * (1.0f - imp.openAnim);
                float modeParam = imp.kind == ImpactKind.POTION ? 1.0f : 0.0f;
                float quadR = imp.radius * (imp.kind == ImpactKind.POTION ? 1.45f : 1.28f) * (0.30f + 0.70f * openEase);

                drawImpactQuad(Pipelines.TRAJECTORY_IMPACT, "egg trajectory impact",
                        imp.smoothPos, imp.side, camPos, quadR,
                        imp.tension, simTime, modeParam, 1.20f,
                        0.92f * openEase, openEase, 0.0f, imp.accentColor);

                if (imp.kind == ImpactKind.POTION) {
                    emitPotionBubbles(lightBuf, imp.particles, imp.smoothPos, imp.side,
                            imp.radius, imp.openAnim, imp.accentColor, dt, camPos, camRight, camUp);
                } else {
                    emitArcheryGlints(lightBuf, imp.particles, imp.smoothPos, imp.side,
                            imp.radius, imp.openAnim, imp.tension, imp.accentColor, dt, camPos, camRight, camUp);
                }
            }

            // 3. Collapsing Pearl Shockwaves
            for (ClosingRift cr : closingRifts) {
                float k = Mth.clamp(cr.age / CLOSE_DURATION_SEC, 0.0f, 1.0f);
                float fade = (1.0f - k) * (1.0f - k);
                float scaleR = cr.radius * 1.65f * (1.0f + k * 0.55f);
                drawImpactQuad(Pipelines.PEARL_RIFT, "egg pearl close",
                        cr.pos, cr.side, camPos, scaleR,
                        0.0f, simTime, 1.0f, 1.55f,
                        fade * 0.92f, 1.0f - k * 0.45f, k, cr.accentColor);

                emitClosingSparks(lightBuf, cr, k, dt, camPos, camRight, camUp);
            }
        } finally {
            quadAllocator.discard();
            frameId++;
        }
    }

    private void drawImpactQuad(RenderPipeline pipeline, String label, Vec3 center, Direction side,
                                Vec3 camPos, float quadHalfSize, float p0, float time, float p2,
                                float brightness, float alpha, float openScale, float closingFlash, int color) {
        Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        Vector3f u = Math.abs(normal.y) > 0.9f
                ? new Vector3f(1.0f, 0.0f, 0.0f)
                : new Vector3f(0.0f, 1.0f, 0.0f).cross(normal).normalize();
        Vector3f v = new Vector3f(normal).cross(u).normalize();

        float cx = (float) (center.x + normal.x * 0.018 - camPos.x);
        float cy = (float) (center.y + normal.y * 0.018 - camPos.y);
        float cz = (float) (center.z + normal.z * 0.018 - camPos.z);

        Vector3f p00 = new Vector3f(cx, cy, cz).fma(-quadHalfSize, u).fma(-quadHalfSize, v);
        Vector3f p10 = new Vector3f(cx, cy, cz).fma(quadHalfSize, u).fma(-quadHalfSize, v);
        Vector3f p11 = new Vector3f(cx, cy, cz).fma(quadHalfSize, u).fma(quadHalfSize, v);
        Vector3f p01 = new Vector3f(cx, cy, cz).fma(-quadHalfSize, u).fma(quadHalfSize, v);

        BufferBuilder buf = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        buf.addVertex(p00.x, p00.y, p00.z).setUv(-1.0f, -1.0f).setColor(0xFFFFFFFF);
        buf.addVertex(p10.x, p10.y, p10.z).setUv(1.0f, -1.0f).setColor(0xFFFFFFFF);
        buf.addVertex(p11.x, p11.y, p11.z).setUv(1.0f, 1.0f).setColor(0xFFFFFFFF);
        buf.addVertex(p01.x, p01.y, p01.z).setUv(-1.0f, 1.0f).setColor(0xFFFFFFFF);

        MeshData built = buf.build();
        if (built != null) {
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;
            CausticUniforms uniforms = new CausticUniforms(
                    p0, time, p2, brightness,
                    r, g, b, 1.0f,
                    alpha, openScale, closingFlash, 0.0f
            );
            GpuBufferSlice slice = CausticUniformStorage.write(uniforms);
            MeshDrawUtil.drawWithUniform(pipeline, built, label, "CausticUniforms", slice);
        }
    }

    private static void emitVortexParticles(VertexConsumer lightBuf, List<RiftParticle> particles, Vec3 pos,
                                            Direction side, float radius, float openAnim, boolean inFlight,
                                            int accentColor, float dt, Vec3 camPos, Vector3f camRight, Vector3f camUp) {
        Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        Vector3f u = Math.abs(normal.y) > 0.9f
                ? new Vector3f(1.0f, 0.0f, 0.0f)
                : new Vector3f(0.0f, 1.0f, 0.0f).cross(normal).normalize();
        Vector3f v = new Vector3f(normal).cross(u).normalize();

        float openEase = 1.0f - (1.0f - openAnim) * (1.0f - openAnim);
        float maxH = (0.55f + radius * 0.85f) * (inFlight ? 1.25f : 0.90f);
        float speedMult = inFlight ? 1.65f : 1.0f;
        int coreTint = ColorUtil.interpolate(accentColor, 0xFFFFFFFF, 0.50f);

        for (RiftParticle p : particles) {
            p.heightFrac += dt * (0.45f + p.seed * 0.45f) * speedMult;
            p.angle += dt * p.angSpeed * speedMult;
            if (p.heightFrac >= 1.0f) p.heightFrac -= 1.0f;

            float hFrac = p.heightFrac;
            float fade = Mth.sin(hFrac * Mth.PI) * openEase;
            if (fade <= 0.03f) continue;

            float rad = radius * p.radiusFrac * (1.05f - 0.55f * hFrac) * openEase;
            float rise = (0.04f + hFrac * maxH) * openEase;
            float ox = Mth.cos(p.angle) * rad;
            float oz = Mth.sin(p.angle) * rad;

            float wx = (float) (pos.x - camPos.x) + u.x * ox + v.x * oz + normal.x * rise;
            float wy = (float) (pos.y - camPos.y) + u.y * ox + v.y * oz + normal.y * rise;
            float wz = (float) (pos.z - camPos.z) + u.z * ox + v.z * oz + normal.z * rise;

            float sz = p.size * (0.75f + 0.55f * (1.0f - hFrac));
            int col = ColorUtil.withAlphaFloat(p.seed > 0.55f ? coreTint : accentColor, fade * 0.92f);
            emitBillboardDiamond(lightBuf, wx, wy, wz, sz, camRight, camUp, col);
        }
    }

    private static void emitPotionBubbles(VertexConsumer lightBuf, List<RiftParticle> particles, Vec3 pos,
                                          Direction side, float radius, float openAnim,
                                          int accentColor, float dt, Vec3 camPos, Vector3f camRight, Vector3f camUp) {
        Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        Vector3f u = Math.abs(normal.y) > 0.9f
                ? new Vector3f(1.0f, 0.0f, 0.0f)
                : new Vector3f(0.0f, 1.0f, 0.0f).cross(normal).normalize();
        Vector3f v = new Vector3f(normal).cross(u).normalize();

        float openEase = 1.0f - (1.0f - openAnim) * (1.0f - openAnim);
        float maxH = 0.52f + radius * 0.65f;
        int coreTint = ColorUtil.interpolate(accentColor, 0xFFFFFFFF, 0.45f);

        for (RiftParticle p : particles) {
            p.heightFrac += dt * (0.55f + p.seed * 0.45f);
            if (p.heightFrac >= 1.0f) p.heightFrac -= 1.0f;

            float hFrac = p.heightFrac;
            float fade = Mth.sin(hFrac * Mth.PI) * openEase;
            if (fade <= 0.03f) continue;

            // Bubbles wobble softly as they float upward off the alchemical pool
            float wobble = Mth.sin(hFrac * 9.0f + p.seed * 12.0f) * 0.06f;
            float rad = radius * (0.25f + p.radiusFrac * 0.72f) * openEase + wobble;
            float rise = (0.03f + hFrac * maxH) * openEase;
            float ox = Mth.cos(p.angle) * rad;
            float oz = Mth.sin(p.angle) * rad;

            float wx = (float) (pos.x - camPos.x) + u.x * ox + v.x * oz + normal.x * rise;
            float wy = (float) (pos.y - camPos.y) + u.y * ox + v.y * oz + normal.y * rise;
            float wz = (float) (pos.z - camPos.z) + u.z * ox + v.z * oz + normal.z * rise;

            float sz = p.size * (0.85f + 0.45f * Mth.sin(hFrac * Mth.PI));
            int col = ColorUtil.withAlphaFloat(p.seed > 0.6f ? coreTint : accentColor, fade * 0.88f);
            emitBillboardDiamond(lightBuf, wx, wy, wz, sz, camRight, camUp, col);
        }
    }

    private static void emitArcheryGlints(VertexConsumer lightBuf, List<RiftParticle> particles, Vec3 pos,
                                          Direction side, float radius, float openAnim, float tension,
                                          int accentColor, float dt, Vec3 camPos, Vector3f camRight, Vector3f camUp) {
        Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        Vector3f u = Math.abs(normal.y) > 0.9f
                ? new Vector3f(1.0f, 0.0f, 0.0f)
                : new Vector3f(0.0f, 1.0f, 0.0f).cross(normal).normalize();
        Vector3f v = new Vector3f(normal).cross(u).normalize();

        float openEase = 1.0f - (1.0f - openAnim) * (1.0f - openAnim);
        float maxH = 0.28f + radius * 0.38f;
        int coreTint = ColorUtil.interpolate(accentColor, 0xFFFFF8DF, 0.55f);

        for (RiftParticle p : particles) {
            p.heightFrac += dt * (0.65f + 0.55f * tension);
            p.angle += dt * (0.85f + tension * 0.9f);
            if (p.heightFrac >= 1.0f) p.heightFrac -= 1.0f;

            float hFrac = p.heightFrac;
            float fade = Mth.sin(hFrac * Mth.PI) * openEase;
            if (fade <= 0.03f) continue;

            // Subtle converging glints tightening toward the bullseye center at full draw
            float rad = radius * (0.12f + p.radiusFrac * Mth.lerp(tension, 0.72f, 0.42f)) * (1.0f - hFrac * 0.35f) * openEase;
            float rise = (0.02f + hFrac * maxH) * openEase;
            float ox = Mth.cos(p.angle) * rad;
            float oz = Mth.sin(p.angle) * rad;

            float wx = (float) (pos.x - camPos.x) + u.x * ox + v.x * oz + normal.x * rise;
            float wy = (float) (pos.y - camPos.y) + u.y * ox + v.y * oz + normal.y * rise;
            float wz = (float) (pos.z - camPos.z) + u.z * ox + v.z * oz + normal.z * rise;

            float sz = p.size * 0.78f * (0.65f + 0.35f * tension);
            int col = ColorUtil.withAlphaFloat(coreTint, fade * 0.82f);
            emitBillboardDiamond(lightBuf, wx, wy, wz, sz, camRight, camUp, col);
        }
    }

    private static void emitClosingSparks(VertexConsumer lightBuf, ClosingRift cr, float k, float dt, Vec3 camPos,
                                          Vector3f camRight, Vector3f camUp) {
        float fade = (1.0f - k) * (1.0f - k);
        int coreTint = ColorUtil.interpolate(cr.accentColor, 0xFFFFFFFF, 0.62f);
        for (BurstSpark s : cr.sparks) {
            s.vy -= 1.8f * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.z += s.vz * dt;
            float wx = (float) (cr.pos.x + s.x - camPos.x);
            float wy = (float) (cr.pos.y + s.y - camPos.y);
            float wz = (float) (cr.pos.z + s.z - camPos.z);
            float sz = s.size * (1.0f - k * 0.55f);
            emitBillboardDiamond(lightBuf, wx, wy, wz, sz, camRight, camUp,
                    ColorUtil.withAlphaFloat(coreTint, fade * 0.95f));
        }
    }

    private static void emitBillboardDiamond(VertexConsumer buf, float cx, float cy, float cz, float sz,
                                             Vector3f right, Vector3f up, int color) {
        buf.addVertex(cx + up.x * sz * 1.4f, cy + up.y * sz * 1.4f, cz + up.z * sz * 1.4f).setColor(color);
        buf.addVertex(cx + right.x * sz, cy + right.y * sz, cz + right.z * sz).setColor(color);
        buf.addVertex(cx - up.x * sz * 1.4f, cy - up.y * sz * 1.4f, cz - up.z * sz * 1.4f).setColor(color);
        buf.addVertex(cx - right.x * sz, cy - right.y * sz, cz - right.z * sz).setColor(color);
    }

    private List<RiftParticle> makeRiftParticles(int count) {
        List<RiftParticle> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new RiftParticle(
                    random.nextFloat() * Mth.TWO_PI,
                    0.18f + random.nextFloat() * 0.78f,
                    random.nextFloat(),
                    1.4f + random.nextFloat() * 2.4f,
                    0.022f + random.nextFloat() * 0.026f,
                    random.nextFloat()
            ));
        }
        return list;
    }

    private List<BurstSpark> makeBurstSparks() {
        List<BurstSpark> list = new ArrayList<>(18);
        for (int i = 0; i < 18; i++) {
            float ang = random.nextFloat() * Mth.TWO_PI;
            float spd = 0.65f + random.nextFloat() * 1.45f;
            list.add(new BurstSpark(
                    Mth.cos(ang) * spd,
                    0.55f + random.nextFloat() * 1.35f,
                    Mth.sin(ang) * spd,
                    0.032f + random.nextFloat() * 0.032f
            ));
        }
        return list;
    }

    public void clear() {
        activeRifts.clear();
        thematicImpacts.clear();
        closingRifts.clear();
        lastFrameNanos = 0L;
        if (quadAllocator != null) {
            quadAllocator.close();
            quadAllocator = null;
        }
    }

    private static final class ActiveRift {
        final int key;
        Vec3 targetPos;
        Vec3 smoothPos;
        Direction side;
        int timeMs;
        int initialTimeMs;
        boolean inFlight;
        int accentColor;
        float radius;
        long lastSubmitFrame;
        float openAnim = 0.0f;
        final List<RiftParticle> particles;

        ActiveRift(int key, Vec3 pos, Direction side, int timeMs, boolean inFlight,
                   int accentColor, float radius, long frameId, List<RiftParticle> particles) {
            this.key = key;
            this.targetPos = pos;
            this.smoothPos = pos;
            this.side = side;
            this.timeMs = timeMs;
            this.initialTimeMs = Math.max(120, timeMs);
            this.inFlight = inFlight;
            this.accentColor = accentColor;
            this.radius = radius;
            this.lastSubmitFrame = frameId;
            this.particles = particles;
        }
    }

    private static final class ThematicImpact {
        final int key;
        final ImpactKind kind;
        Vec3 targetPos;
        Vec3 smoothPos;
        Direction side;
        float tension;
        int accentColor;
        float radius;
        long lastSubmitFrame;
        float openAnim = 0.0f;
        final List<RiftParticle> particles;

        ThematicImpact(int key, ImpactKind kind, Vec3 pos, Direction side, float tension,
                       int accentColor, float radius, long frameId, List<RiftParticle> particles) {
            this.key = key;
            this.kind = kind;
            this.targetPos = pos;
            this.smoothPos = pos;
            this.side = side;
            this.tension = tension;
            this.accentColor = accentColor;
            this.radius = radius;
            this.lastSubmitFrame = frameId;
            this.particles = particles;
        }
    }

    private static final class ClosingRift {
        final Vec3 pos;
        final Direction side;
        final int accentColor;
        final float radius;
        final List<BurstSpark> sparks;
        float age = 0.0f;

        ClosingRift(Vec3 pos, Direction side, int accentColor, float radius, List<BurstSpark> sparks) {
            this.pos = pos;
            this.side = side;
            this.accentColor = accentColor;
            this.radius = radius;
            this.sparks = sparks;
        }
    }

    private static final class RiftParticle {
        float angle;
        final float radiusFrac;
        float heightFrac;
        final float angSpeed;
        final float size;
        final float seed;

        RiftParticle(float angle, float radiusFrac, float heightFrac, float angSpeed, float size, float seed) {
            this.angle = angle;
            this.radiusFrac = radiusFrac;
            this.heightFrac = heightFrac;
            this.angSpeed = angSpeed;
            this.size = size;
            this.seed = seed;
        }
    }

    private static final class BurstSpark {
        float x = 0.0f, y = 0.06f, z = 0.0f;
        float vx, vy, vz;
        final float size;

        BurstSpark(float vx, float vy, float vz, float size) {
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
        }
    }
}
