package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class HitReach extends Module {

    private static final String MODE_TARGETS = "Вокруг врагов";
    private static final String MODE_SELF = "Вокруг себя";
    private static final String MODE_BOTH = "Оба";

    private static final String SHAPE_SOLID = "Сплошной";
    private static final String SHAPE_DASHED = "Пунктир";

    private static final int COL_CAN = 0xFF22C55E;
    private static final int COL_CRIT = 0xFFFBBF24;
    private static final int COL_COOLDOWN = 0xFFF59E0B;
    private static final int COL_CANT = 0xFFEF4444;

    private final ModeSetting circleMode = new ModeSetting("Режим кругов", MODE_TARGETS, "Где рисовать круги дистанции удара",
            MODE_TARGETS, MODE_SELF, MODE_BOTH);
    private final ModeSetting ringShape = new ModeSetting("Стиль круга", SHAPE_SOLID, "Вид линии круга на земле",
            SHAPE_SOLID, SHAPE_DASHED);
    private final BooleanSetting respectCooldown = new BooleanSetting("Учитывать КД", true,
            "Показывать оранжевым пока удар перезаряжается");
    private final BooleanSetting critIndicator = new BooleanSetting("Индикатор крита", true,
            "Подсвечивать золотым готовность критического удара");
    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", false,
            "Рисовать круги только вокруг игроков");
    private final SliderSetting maxShowDist = new SliderSetting("Дальность показа", 12.0, 5.0, 24.0, 1.0,
            "Максимальная дистанция отображения кругов врагов");
    private final SliderSetting opacity = new SliderSetting("Прозрачность", 85.0, 20.0, 100.0, 5.0,
            "Яркость кругов дистанции на земле");

    private final Map<Integer, CircleState> circleStates = new HashMap<>();
    private final CircleState selfState = new CircleState();
    private ByteBufferBuilder allocator;
    private long lastWorldNanos = 0L;

    public HitReach() {
        super("HitReach", "Показывает 3D-круги дистанции удара на земле: зелёный — достаёшь, красный — далеко", Category.ESP);
        maxShowDist.setVisible(() -> !circleMode.is(MODE_SELF));
        addSettings(circleMode, ringShape, respectCooldown, critIndicator, onlyPlayers, maxShowDist, opacity);
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;

        long now = System.nanoTime();
        float dt = lastWorldNanos == 0L ? 0.016f : Math.clamp((now - lastWorldNanos) / 1_000_000_000.0f, 0.001f, 0.05f);
        lastWorldNanos = now;

        double reach = Math.max(0.5, mc.player.entityInteractionRange());
        float cooldown = Math.clamp(mc.player.getAttackStrengthScale(tickDelta), 0.0f, 1.0f);
        boolean checkCd = respectCooldown.isEnabled();
        boolean checkCrit = critIndicator.isEnabled() && isCritReady(mc);
        boolean usingItem = mc.player.isUsingItem();
        boolean playersOnly = onlyPlayers.isEnabled();

        Vec3 eye = mc.player.getEyePosition();
        double maxDist = maxShowDist.get();
        double maxDistSq = (maxDist + 2.0) * (maxDist + 2.0);
        float baseAlpha = opacity.getValueFloat() / 100.0f;
        boolean dashed = ringShape.is(SHAPE_DASHED);
        float uOffset = dashed ? 4.0f : 0.0f;

        boolean drawTargets = !circleMode.is(MODE_SELF);
        boolean drawSelf = !circleMode.is(MODE_TARGETS);

        boolean anyTargetInReach = false;
        boolean anyTargetCanHit = false;
        boolean anyTargetCrit = false;

        if (allocator == null) {
            allocator = new ByteBufferBuilder(48 * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }

        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float smoothFactor = Math.clamp(dt * 16.0f, 0.0f, 1.0f);
            double fadeStart = Math.max(2.0, maxDist - 2.5);

            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof LivingEntity living) || !isValidTarget(living, playersOnly)) continue;
                double distSq = entity.distanceToSqr(mc.player);
                if (distSq > maxDistSq) continue;

                AABB bb = living.getBoundingBox().inflate(living.getPickRadius());
                double boxDist = distanceToBox(eye, bb);
                if (boxDist > maxDist) continue;

                boolean los = hasLineOfSight(mc, eye, bb);
                boolean inReach = boxDist <= reach + 0.01 && los;

                int targetCol;
                if (!inReach) {
                    targetCol = COL_CANT;
                } else if (usingItem || (checkCd && cooldown < 0.96f)) {
                    targetCol = COL_COOLDOWN;
                    anyTargetInReach = true;
                } else {
                    anyTargetInReach = true;
                    anyTargetCanHit = true;
                    if (checkCrit) {
                        targetCol = COL_CRIT;
                        anyTargetCrit = true;
                    } else {
                        targetCol = COL_CAN;
                    }
                }

                if (!drawTargets) continue;

                CircleState st = circleStates.computeIfAbsent(living.getId(), id -> new CircleState());
                st.seenAt = now;
                st.color = st.initialized ? ColorUtil.interpolate(st.color, targetCol, smoothFactor) : targetCol;
                double clampedY = Math.clamp(eye.y, bb.minY, bb.maxY);
                double dy = eye.y - clampedY;
                double horizReach = Math.sqrt(Math.max(0.0, reach * reach - dy * dy));
                float targetRadius = Math.max(0.35f, (float) (horizReach + living.getBbWidth() * 0.5));
                st.radius = st.initialized ? Mth.lerp(smoothFactor, st.radius, targetRadius) : targetRadius;
                st.initialized = true;

                float distFade = boxDist > fadeStart
                        ? Math.clamp((float) ((maxDist - boxDist) / Math.max(0.5, maxDist - fadeStart)), 0.0f, 1.0f)
                        : 1.0f;
                float a = baseAlpha * distFade;
                if (a <= 0.01f) continue;

                Vec3 lerped = living.getPosition(tickDelta);
                double groundY = findGroundY(mc, lerped.x, lerped.y, lerped.z);
                emitCircleQuad(mesh, (float) (lerped.x - camPos.x), (float) (groundY - camPos.y), (float) (lerped.z - camPos.z),
                        st.radius, uOffset, st.color, a);
            }

            for (Iterator<Map.Entry<Integer, CircleState>> it = circleStates.entrySet().iterator(); it.hasNext(); ) {
                if (now - it.next().getValue().seenAt > 250_000_000L) {
                    it.remove();
                }
            }

            if (drawSelf) {
                int selfTargetCol;
                if (anyTargetCanHit) {
                    selfTargetCol = anyTargetCrit ? COL_CRIT : COL_CAN;
                } else if (anyTargetInReach) {
                    selfTargetCol = COL_COOLDOWN;
                } else {
                    selfTargetCol = COL_CANT;
                }
                selfState.color = selfState.initialized
                        ? ColorUtil.interpolate(selfState.color, selfTargetCol, smoothFactor)
                        : selfTargetCol;
                float targetSelfR = (float) reach + 0.30f;
                selfState.radius = selfState.initialized
                        ? Mth.lerp(smoothFactor, selfState.radius, targetSelfR)
                        : targetSelfR;
                selfState.initialized = true;

                Vec3 selfPos = mc.player.getPosition(tickDelta);
                double selfGroundY = findGroundY(mc, selfPos.x, selfPos.y, selfPos.z);
                emitCircleQuad(mesh, (float) (selfPos.x - camPos.x), (float) (selfGroundY - camPos.y), (float) (selfPos.z - camPos.z),
                        selfState.radius, uOffset, selfState.color, baseAlpha);
            }

            var built = mesh.build();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.REACH_CIRCLE, built, "egg reach circles");
            }
        } finally {
            allocator.discard();
        }
    }

    private static void emitCircleQuad(BufferBuilder mesh, float cx, float cy, float cz, float worldRadius,
                                       float uOffset, int color, float alpha) {
        float uv = 1.04f;
        float halfQuad = (worldRadius / 0.90f) * uv;
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int a = Math.round(Math.clamp(alpha, 0.0f, 1.0f) * 255.0f);

        mesh.addVertex(cx - halfQuad, cy, cz - halfQuad).setUv(uOffset - uv, -uv).setColor(r, g, b, a);
        mesh.addVertex(cx + halfQuad, cy, cz - halfQuad).setUv(uOffset + uv, -uv).setColor(r, g, b, a);
        mesh.addVertex(cx + halfQuad, cy, cz + halfQuad).setUv(uOffset + uv, uv).setColor(r, g, b, a);
        mesh.addVertex(cx - halfQuad, cy, cz + halfQuad).setUv(uOffset - uv, uv).setColor(r, g, b, a);
    }

    private static double findGroundY(Minecraft mc, double x, double y, double z) {
        Vec3 start = new Vec3(x, y + 0.35, z);
        var hit = mc.level.clip(new ClipContext(
                start, new Vec3(x, y - 2.8, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y + 0.028;
        }
        return y + 0.028;
    }

    private static boolean isCritReady(Minecraft mc) {
        return !mc.player.onGround()
                && mc.player.fallDistance > 0.0f
                && !mc.player.onClimbable()
                && !mc.player.isInWater()
                && !mc.player.hasEffect(MobEffects.BLINDNESS)
                && !mc.player.isPassenger()
                && !mc.player.isSprinting();
    }

    private static boolean isValidTarget(LivingEntity entity, boolean onlyPlayers) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == null || entity == mc.player || !entity.isAlive() || entity.isSpectator()) return false;
        if (entity instanceof ArmorStand) return false;
        if (onlyPlayers && !(entity instanceof Player)) return false;
        return !EntityUtil.isNakedInvisible(entity);
    }

    private static double distanceToBox(Vec3 eye, AABB bb) {
        double cx = Math.clamp(eye.x, bb.minX, bb.maxX);
        double cy = Math.clamp(eye.y, bb.minY, bb.maxY);
        double cz = Math.clamp(eye.z, bb.minZ, bb.maxZ);
        return eye.distanceTo(new Vec3(cx, cy, cz));
    }

    private static boolean hasLineOfSight(Minecraft mc, Vec3 eye, AABB bb) {
        Vec3 center = bb.getCenter();
        var hit = mc.level.clip(new ClipContext(
                eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() != HitResult.Type.BLOCK || eye.distanceTo(hit.getLocation()) + 0.1 >= eye.distanceTo(center);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        circleStates.clear();
        selfState.initialized = false;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
        lastWorldNanos = 0L;
    }

    private static final class CircleState {
        int color;
        float radius;
        boolean initialized;
        long seenAt;
    }
}
