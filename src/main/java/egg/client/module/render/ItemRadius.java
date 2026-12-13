package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.render.world.TrajectoryLines;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import egg.client.util.FriendManager;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class ItemRadius extends Module {

    private static final String SRV_FT = "FunTime";
    private static final String SRV_HW = "HolyWorld";

    private static final int HIT_COLOR = 0xFF22C55E;
    private static final int FRIEND_COLOR = 0xFF2BFF88;

    private final ModeSetting server = new ModeSetting("Сервер", SRV_FT, "Выбор сервера", SRV_FT, SRV_HW);

    private final BooleanSetting showDez = new BooleanSetting("Дезориентация", true, "Радиус дезориентации (10м)");
    private final BooleanSetting showYavka = new BooleanSetting("Явная пыль", true, "Радиус явной пыли (10м)");
    private final BooleanSetting showFireCharge = new BooleanSetting("Огненный смерч", true, "Радиус огненного смерча (10м)");
    private final BooleanSetting showGodAura = new BooleanSetting("Божья Аура", true, "Радиус божьей ауры (2м)");
    private final BooleanSetting showSnowball = new BooleanSetting("Снежок заморозка", true, "Траектория и радиус снежка заморозки (5м)");
    private final BooleanSetting showTrap = new BooleanSetting("Трапка", true, "Зона трапки (5x4x5 или 7x6x7)");
    private final BooleanSetting dragonTrap = new BooleanSetting("Драконья трапка", false, "Увеличенная зона драконьей трапки и пласта (7x6x7)");
    private final BooleanSetting showPlast = new BooleanSetting("Пласт", true, "Зона установки пласта (по взгляду)");
    private final BooleanSetting showDrill = new BooleanSetting("Бур / Бульдозер", true, "Зона копания кирки с чарами Бур или Бульдозер");

    private final BooleanSetting hwStun = new BooleanSetting("Стан (Звезда)", true, "Зона стана 30x30x30 (15м)");
    private final BooleanSetting hwExplosiveTrap = new BooleanSetting("Взрывная трапка", true, "Зона взрывной трапки (осколок призмарина)");
    private final BooleanSetting hwTrap = new BooleanSetting("Трапка HW", true, "Зона обычной трапки (плод хоруса)");
    private final BooleanSetting hwJake = new BooleanSetting("Светильник Джейка", true, "Радиус светильника Джейка (15м)");

    private final BooleanSetting onlyDonate = new BooleanSetting("Только донат-NBT", false, "Проверять NBT и лор сервера (выкл — любые предметы)");
    private final SliderSetting fillOpacity = new SliderSetting("Прозрачность", 30.0, 0.0, 100.0, 5.0, "Прозрачность заливки");

    private float threatTimer = 0.0f;
    private long lastFrameNanos = 0L;
    private ByteBufferBuilder lineAllocator;

    public ItemRadius() {
        super("ItemRadius", "Показывает зоны и радиусы донат-предметов (FunTime, HolyWorld)", Category.ESP);

        showDez.setVisible(() -> server.is(SRV_FT));
        showYavka.setVisible(() -> server.is(SRV_FT));
        showFireCharge.setVisible(() -> server.is(SRV_FT));
        showGodAura.setVisible(() -> server.is(SRV_FT));
        showSnowball.setVisible(() -> server.is(SRV_FT));
        showTrap.setVisible(() -> server.is(SRV_FT));
        dragonTrap.setVisible(() -> server.is(SRV_FT) && (showTrap.isEnabled() || showPlast.isEnabled()));
        showPlast.setVisible(() -> server.is(SRV_FT));
        showDrill.setVisible(() -> server.is(SRV_FT) || server.is(SRV_HW));

        hwStun.setVisible(() -> server.is(SRV_HW));
        hwExplosiveTrap.setVisible(() -> server.is(SRV_HW));
        hwTrap.setVisible(() -> server.is(SRV_HW));
        hwJake.setVisible(() -> server.is(SRV_HW));

        addSettings(
                server,
                showDez, showYavka, showFireCharge, showGodAura, showSnowball, showTrap, dragonTrap, showPlast,
                hwStun, hwExplosiveTrap, hwTrap, hwJake,
                showDrill, onlyDonate, fillOpacity
        );
    }

    @Override
    public void onDisable() {
        super.onDisable();
        if (lineAllocator != null) {
            lineAllocator.close();
            lineAllocator = null;
        }
        threatTimer = 0.0f;
    }

    public void render(WorldMeshBuffer consumers, Vec3 camPos) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = Math.clamp((float) ((now - lastFrameNanos) * 1e-9), 0.001f, 0.05f);
        lastFrameNanos = now;

        float tickDelta = mc.getDeltaTracker() != null ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 1.0f;
        Vec3 playerPos = new Vec3(
                Mth.lerp(tickDelta, mc.player.xOld, mc.player.getX()),
                Mth.lerp(tickDelta, mc.player.yOld, mc.player.getY()),
                Mth.lerp(tickDelta, mc.player.zOld, mc.player.getZ())
        );

        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();

        List<String> activeTypes = new ArrayList<>(2);
        String mainType = resolveMatchingType(main);
        if (mainType != null) activeTypes.add(mainType);
        String offType = resolveMatchingType(off);
        if (offType != null && !offType.equals(mainType)) activeTypes.add(offType);

        if (activeTypes.isEmpty()) {
            threatTimer = Math.max(0.0f, threatTimer - dt * 4.0f);
            return;
        }

        VertexConsumer quadBuffer = consumers.getBuffer(RenderTypes.debugQuads());
        int accentColor = Theme.getAccent();
        boolean anyEnemy = false;

        for (String type : activeTypes) {
            boolean hit = renderFeature(mc, type, type.equals(mainType) ? main : off, quadBuffer, playerPos, camPos, tickDelta, accentColor);
            if (hit) anyEnemy = true;
        }

        float targetThreat = anyEnemy ? 1.0f : 0.0f;
        threatTimer += (targetThreat - threatTimer) * Math.min(1.0f, dt * 8.0f);
    }

    private String resolveMatchingType(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Item item = stack.getItem();
        boolean strict = onlyDonate.isEnabled();

        if (server.is(SRV_FT)) {
            if (showTrap.isEnabled() && item == Items.NETHERITE_SCRAP && (!strict || isFunTimeTrap(stack))) {
                return "ft_trap";
            }
            if (showPlast.isEnabled() && item == Items.DRIED_KELP && (!strict || isFunTimePlast(stack))) {
                return "ft_plast";
            }
            if (showDez.isEnabled() && item == Items.ENDER_EYE && (!strict || matchesKeywordOrBukkit(stack, "disorient", "dez", "дез", "ослеп"))) {
                return "ft_dez";
            }
            if (showYavka.isEnabled() && item == Items.SUGAR && (!strict || matchesKeywordOrBukkit(stack, "dust", "yavka", "явн", "пыль", "световая вспышка"))) {
                return "ft_yavka";
            }
            if (showFireCharge.isEnabled() && item == Items.FIRE_CHARGE && (!strict || matchesKeywordOrBukkit(stack, "fire", "smerch", "смерч", "огненная волна"))) {
                return "ft_fire";
            }
            if (showGodAura.isEnabled() && item == Items.PHANTOM_MEMBRANE && (!strict || matchesKeywordOrBukkit(stack, "aura", "аур", "бож", "божественная аура"))) {
                return "ft_aura";
            }
            if (showSnowball.isEnabled() && item == Items.SNOWBALL && (!strict || matchesKeywordOrBukkit(stack, "freeze", "snow", "снеж", "замороз", "ледяная сфера"))) {
                return "ft_snowball";
            }
            if (showDrill.isEnabled() && isPickaxe(item) && resolveDrillSpec(stack, true) != null) {
                return "drill_ft";
            }
            return null;
        }

        if (server.is(SRV_HW)) {
            if (hwStun.isEnabled() && item == Items.NETHER_STAR && (!strict || matchesKeywordOrKringe(stack, "stun", "стан"))) {
                return "hw_stun";
            }
            if (hwExplosiveTrap.isEnabled() && item == Items.PRISMARINE_SHARD && (!strict || matchesKeywordOrKringe(stack, "explos", "взрыв", "трап"))) {
                return "hw_explosive_trap";
            }
            if (hwTrap.isEnabled() && item == Items.POPPED_CHORUS_FRUIT && (!strict || matchesKeywordOrKringe(stack, "trap", "трап"))) {
                return "hw_trap";
            }
            if (hwJake.isEnabled() && item == Items.JACK_O_LANTERN && (!strict || isHolyWorldJake(stack))) {
                return "hw_jake";
            }
            if (showDrill.isEnabled() && isPickaxe(item) && resolveDrillSpec(stack, false) != null) {
                return "drill_hw";
            }
            return null;
        }

        return null;
    }

    private boolean renderFeature(Minecraft mc, String type, ItemStack stack, VertexConsumer buf,
                                  Vec3 playerPos, Vec3 camPos, float tickDelta, int accentColor) {
        switch (type) {
            case "ft_dez":
            case "ft_yavka":
            case "ft_fire": {
                double groundY = findGroundY(mc, playerPos.x, playerPos.y, playerPos.z);
                Vec3 circleCenter = new Vec3(playerPos.x, groundY, playerPos.z);
                boolean hit = hasEnemyInRadius(mc, playerPos, 10.0);
                renderCyberCircle(buf, circleCenter, camPos, 10.0f, accentColor, HIT_COLOR, hit ? Math.max(threatTimer, 0.35f) : threatTimer);
                return hit;
            }
            case "ft_aura": {
                double groundY = findGroundY(mc, playerPos.x, playerPos.y, playerPos.z);
                Vec3 circleCenter = new Vec3(playerPos.x, groundY, playerPos.z);
                boolean friendIn = hasFriendInRadius(mc, playerPos, 2.0);
                boolean enemyIn = hasEnemyInRadius(mc, playerPos, 2.0);
                int baseCol = friendIn ? FRIEND_COLOR : accentColor;
                renderCyberCircle(buf, circleCenter, camPos, 2.0f, baseCol, HIT_COLOR, enemyIn ? Math.max(threatTimer, 0.35f) : threatTimer);
                return enemyIn;
            }
            case "ft_snowball": {
                return renderSnowballZone(mc, buf, camPos, tickDelta, accentColor);
            }
            case "ft_trap": {
                BlockPos pos = mc.player.blockPosition();
                boolean dragon = dragonTrap.isEnabled();
                AABB zone = dragon
                        ? new AABB(pos.getX() - 3, pos.getY(), pos.getZ() - 3, pos.getX() + 4, pos.getY() + 6, pos.getZ() + 4)
                        : new AABB(pos.getX() - 2, pos.getY(), pos.getZ() - 2, pos.getX() + 3, pos.getY() + 4, pos.getZ() + 3);
                boolean hit = hasEnemyInBox(mc, zone);
                renderZoneBox(buf, zone.deflate(0.01), camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, true);
                return hit;
            }
            case "ft_plast": {
                return renderFunTimePlast(mc, buf, camPos, accentColor);
            }
            case "drill_ft": {
                int[] spec = resolveDrillSpec(stack, true);
                if (spec != null) {
                    AABB box = computeDrillBox(mc, spec[0], spec[1]);
                    if (box != null) {
                        renderZoneBox(buf, box.deflate(0.005), camPos, accentColor, HIT_COLOR, 0.0f, false);
                    }
                }
                return false;
            }
            case "hw_stun": {
                AABB box = new AABB(playerPos.x - 15.0, playerPos.y - 15.0, playerPos.z - 15.0,
                        playerPos.x + 15.0, playerPos.y + 15.0, playerPos.z + 15.0);
                boolean hit = hasEnemyInBox(mc, box);
                renderZoneBox(buf, box, camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, false);
                double groundY = findGroundY(mc, playerPos.x, playerPos.y, playerPos.z);
                renderCyberCircle(buf, new Vec3(playerPos.x, groundY, playerPos.z), camPos, 15.0f, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer);
                return hit;
            }
            case "hw_explosive_trap": {
                BlockPos pos = mc.player.blockPosition();
                AABB visual = new AABB(pos.getX() - 3, pos.getY() - 3, pos.getZ() - 3, pos.getX() + 4, pos.getY(), pos.getZ() + 4);
                AABB detect = new AABB(pos.getX() - 3, pos.getY() - 3, pos.getZ() - 3, pos.getX() + 4, pos.getY() + 4, pos.getZ() + 4);
                boolean hit = hasEnemyInBox(mc, detect);
                renderZoneBox(buf, visual.deflate(0.01), camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, true);
                return hit;
            }
            case "hw_trap": {
                BlockPos pos = mc.player.blockPosition();
                AABB zone = new AABB(pos.getX() - 2, pos.getY(), pos.getZ() - 2, pos.getX() + 3, pos.getY() + 4, pos.getZ() + 3);
                boolean hit = hasEnemyInBox(mc, zone);
                renderZoneBox(buf, zone.deflate(0.01), camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, true);
                return hit;
            }
            case "hw_jake": {
                double groundY = findGroundY(mc, playerPos.x, playerPos.y, playerPos.z);
                Vec3 circleCenter = new Vec3(playerPos.x, groundY, playerPos.z);
                boolean hit = hasEnemyInRadius(mc, playerPos, 15.0);
                renderCyberCircle(buf, circleCenter, camPos, 15.0f, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer);
                return hit;
            }
            case "drill_hw": {
                int[] spec = resolveDrillSpec(stack, false);
                if (spec != null) {
                    AABB box = computeDrillBox(mc, spec[0], spec[1]);
                    if (box != null) {
                        renderZoneBox(buf, box.deflate(0.005), camPos, accentColor, HIT_COLOR, 0.0f, false);
                    }
                }
                return false;
            }
            default:
                return false;
        }
    }

    private boolean renderFunTimePlast(Minecraft mc, VertexConsumer buf, Vec3 camPos, int accentColor) {
        BlockPos pos = mc.player.blockPosition();
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        boolean dragon = dragonTrap.isEnabled();

        if (Math.abs(pitch) > 45.0f) {
            AABB detect;
            if (pitch < -45.0f) {
                detect = dragon
                        ? new AABB(pos.getX() - 3, pos.getY() + 3, pos.getZ() - 3, pos.getX() + 4, pos.getY() + 7, pos.getZ() + 4)
                        : new AABB(pos.getX() - 2, pos.getY() + 3, pos.getZ() - 2, pos.getX() + 3, pos.getY() + 5, pos.getZ() + 3);
            } else {
                detect = dragon
                        ? new AABB(pos.getX() - 3, pos.getY() - 3, pos.getZ() - 3, pos.getX() + 4, pos.getY() - 1, pos.getZ() + 4)
                        : new AABB(pos.getX() - 2, pos.getY() - 3, pos.getZ() - 2, pos.getX() + 3, pos.getY() - 1, pos.getZ() + 3);
            }
            boolean hit = hasEnemyInBox(mc, detect);
            renderZoneBox(buf, detect.deflate(0.01), camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, true);
            return hit;
        }

        float normYaw = (yaw % 360.0f + 360.0f) % 360.0f;
        float diagThreshold = 22.0f;
        boolean diagonal = Math.abs(normYaw - 45.0f) < diagThreshold
                || Math.abs(normYaw - 135.0f) < diagThreshold
                || Math.abs(normYaw - 225.0f) < diagThreshold
                || Math.abs(normYaw - 315.0f) < diagThreshold;

        if (diagonal) {
            float d45 = Math.abs(normYaw - 45.0f);
            float d135 = Math.abs(normYaw - 135.0f);
            float d225 = Math.abs(normYaw - 225.0f);
            float d315 = Math.abs(normYaw - 315.0f);
            float minD = Math.min(Math.min(d45, d135), Math.min(d225, d315));

            int snapped;
            int ox;
            int oz;
            if (minD == d45) {
                snapped = 45;
                ox = -3;
                oz = 2;
            } else if (minD == d135) {
                snapped = 135;
                ox = -3;
                oz = -2;
            } else if (minD == d225) {
                snapped = 225;
                ox = 2;
                oz = -2;
            } else {
                snapped = 315;
                ox = 2;
                oz = 2;
            }

            BlockPos origin = pos.offset(ox, -1, oz);
            Set<BlockPos> blocks = new HashSet<>();
            int rangeMin = dragon ? -3 : -2;
            int rangeMax = dragon ? 3 : 2;
            int height = dragon ? 7 : 5;

            for (int d = rangeMin; d <= rangeMax; d++) {
                int dz = (snapped == 45 || snapped == 225) ? d : -d;
                for (int y = 0; y < height; y++) {
                    blocks.add(origin.offset(d, y, dz));
                    blocks.add(origin.offset(d + 1, y, dz));
                }
            }

            boolean hit = hasEnemyInBlockCluster(mc, blocks);
            renderBlockCluster(buf, blocks, camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer);
            return hit;
        }

        int forwardDist = 3;
        BlockPos anchor;
        boolean alongZ;
        if (normYaw >= 315.0f || normYaw < 45.0f) {
            anchor = pos.offset(0, -1, forwardDist);
            alongZ = true;
        } else if (normYaw >= 45.0f && normYaw < 135.0f) {
            anchor = pos.offset(-forwardDist, -1, 0);
            alongZ = false;
        } else if (normYaw >= 135.0f && normYaw < 225.0f) {
            anchor = pos.offset(0, -1, -forwardDist);
            alongZ = true;
        } else {
            anchor = pos.offset(forwardDist, -1, 0);
            alongZ = false;
        }

        AABB detect;
        if (!alongZ) {
            detect = dragon
                    ? new AABB(anchor.getX() - 1, anchor.getY(), anchor.getZ() - 3, anchor.getX() + 1, anchor.getY() + 7, anchor.getZ() + 4)
                    : new AABB(anchor.getX() - 1, anchor.getY(), anchor.getZ() - 2, anchor.getX() + 1, anchor.getY() + 5, anchor.getZ() + 3);
        } else {
            detect = dragon
                    ? new AABB(anchor.getX() - 3, anchor.getY(), anchor.getZ() - 1, anchor.getX() + 4, anchor.getY() + 7, anchor.getZ() + 1)
                    : new AABB(anchor.getX() - 2, anchor.getY(), anchor.getZ() - 1, anchor.getX() + 3, anchor.getY() + 5, anchor.getZ() + 1);
        }

        boolean hit = hasEnemyInBox(mc, detect);
        renderZoneBox(buf, detect.deflate(0.01), camPos, accentColor, HIT_COLOR, hit ? 1.0f : threatTimer, true);
        return hit;
    }

    private boolean renderSnowballZone(Minecraft mc, VertexConsumer quadBuf, Vec3 camPos, float tickDelta, int accentColor) {
        Vec3 start = mc.player.getEyePosition(tickDelta);
        float yaw = mc.player.getViewYRot(tickDelta);
        float pitch = mc.player.getViewXRot(tickDelta);

        float cosP = Mth.cos(pitch * (float) (Math.PI / 180.0));
        float sinP = Mth.sin(pitch * (float) (Math.PI / 180.0));
        float cosY = Mth.cos(yaw * (float) (Math.PI / 180.0));
        float sinY = Mth.sin(yaw * (float) (Math.PI / 180.0));
        Vec3 dir = new Vec3(-sinY * cosP, -sinP, cosY * cosP).normalize();

        Vec3 vel = dir.scale(1.5).add(0.0, mc.player.getDeltaMovement().y * 0.5, 0.0);
        Vec3 pos = start;
        List<Vec3> path = new ArrayList<>(64);
        path.add(pos);

        Vec3 impact = null;
        for (int step = 0; step < 160; step++) {
            Vec3 next = pos.add(vel);
            BlockHitResult blockHit = mc.level.clip(new ClipContext(
                    pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
            ));
            Entity hitEntity = findEntityAlongSegment(mc, pos, blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : next);
            if (hitEntity != null) {
                impact = hitEntity.getBoundingBox().inflate(0.3).clip(pos, next).orElse(hitEntity.position());
                path.add(impact);
                break;
            }
            if (blockHit.getType() != HitResult.Type.MISS) {
                impact = blockHit.getLocation();
                path.add(impact);
                break;
            }
            if (next.y < mc.level.getMinY()) {
                impact = next;
                path.add(impact);
                break;
            }
            pos = next;
            path.add(pos);
            vel = vel.scale(0.99).subtract(0.0, 0.03, 0.0);
        }

        if (impact == null) return false;

        float radius = 5.0f;
        boolean enemyInZone = hasEnemyInRadius(mc, impact, radius);
        int drawColor = ColorUtil.interpolate(accentColor, HIT_COLOR, enemyInZone ? 1.0f : threatTimer);

        if (path.size() >= 2) {
            if (lineAllocator == null) {
                lineAllocator = new ByteBufferBuilder(16 * 1024);
            }
            try {
                BufferBuilder mesh = new BufferBuilder(lineAllocator, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
                Vector3f forward = new Vector3f(0, 0, -1).rotate(mc.gameRenderer.mainCamera().rotation());
                float pixelScale = Mth.clamp(mc.gameRenderer.mainRenderTarget().height / 1080.0f, 0.78f, 1.75f);
                TrajectoryLines lines = new TrajectoryLines(mesh, camPos, new Vec3(forward.x, forward.y, forward.z), 1.6f, pixelScale, false);
                lines.path(path, Vec3.ZERO, drawColor);
                var built = mesh.build();
                if (built != null) {
                    MeshDrawUtil.drawLabeled(Pipelines.TRAJECTORY_LINE, built, "ItemRadius snowball");
                }
            } finally {
                lineAllocator.discard();
            }
        }

        double groundY = findGroundY(mc, impact.x, impact.y + 0.15, impact.z);
        Vec3 ringCenter = new Vec3(impact.x, Math.max(groundY, impact.y + 0.025), impact.z);
        renderCyberCircle(quadBuf, ringCenter, camPos, radius, accentColor, HIT_COLOR, enemyInZone ? 1.0f : threatTimer);
        return enemyInZone;
    }

    private Entity findEntityAlongSegment(Minecraft mc, Vec3 start, Vec3 end) {
        Entity closest = null;
        double closestDist = Double.MAX_VALUE;
        AABB search = new AABB(start, end).inflate(1.0);
        for (Entity candidate : mc.level.getEntities(mc.player, search)) {
            if (!candidate.isAlive() || candidate.isSpectator() || !(candidate instanceof LivingEntity) || EntityUtil.isNakedInvisible(candidate)) {
                continue;
            }
            Optional<Vec3> hit = candidate.getBoundingBox().inflate(0.3).clip(start, end);
            if (hit.isPresent()) {
                double distSq = start.distanceToSqr(hit.get());
                if (distSq < closestDist) {
                    closestDist = distSq;
                    closest = candidate;
                }
            }
        }
        return closest;
    }

    private AABB computeDrillBox(Minecraft mc, int radius, int depth) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        Direction side = hit.getDirection();
        Direction.Axis axis = side.getAxis();
        Direction opposite = side.getOpposite();

        BlockPos p1 = offsetInPlane(pos, axis, -radius, -radius);
        BlockPos p2 = offsetInPlane(pos.relative(opposite, depth - 1), axis, radius, radius);

        return new AABB(
                Math.min(p1.getX(), p2.getX()),
                Math.min(p1.getY(), p2.getY()),
                Math.min(p1.getZ(), p2.getZ()),
                Math.max(p1.getX(), p2.getX()) + 1,
                Math.max(p1.getY(), p2.getY()) + 1,
                Math.max(p1.getZ(), p2.getZ()) + 1
        );
    }

    private static BlockPos offsetInPlane(BlockPos pos, Direction.Axis axis, int a, int b) {
        return switch (axis) {
            case X -> pos.offset(0, a, b);
            case Y -> pos.offset(a, 0, b);
            case Z -> pos.offset(a, b, 0);
        };
    }

    private boolean isFunTimeTrap(ItemStack stack) {
        String ftTag = readBukkitTag(stack);
        if ("trap".equals(ftTag) || readBukkitInt(stack, "minecraft:trap") == 1) return true;
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (name.contains("трап") || name.contains("trap")) return true;
        return hasLoreContaining(stack, "нерушимая клетка");
    }

    private boolean isFunTimePlast(ItemStack stack) {
        String ftTag = readBukkitTag(stack);
        if ("stratum".equals(ftTag) || readBukkitInt(stack, "minecraft:stratum") == 1) return true;
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (name.contains("пласт") || name.contains("stratum")) return true;
        return hasLoreContaining(stack, "нерушимая стена");
    }

    private boolean isHolyWorldJake(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag root = data.copyTag();
            CompoundTag kringe = root.getCompound("kringeItems").orElse(null);
            if (kringe != null && "JakeLuminaire".equals(kringe.getString("type").orElse(""))) {
                return true;
            }
        }
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        return name.contains("джейк") || name.contains("jake");
    }

    private boolean matchesKeywordOrBukkit(ItemStack stack, String... keywords) {
        String ftTag = readBukkitTag(stack);
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT).replace('ё', 'е');
        for (String kw : keywords) {
            if (ftTag != null && ftTag.contains(kw)) return true;
            if (name.contains(kw)) return true;
            if (hasLoreContaining(stack, kw)) return true;
        }
        return false;
    }

    private boolean matchesKeywordOrKringe(ItemStack stack, String... keywords) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag root = data.copyTag();
            if (root.contains("kringeItems")) return true;
        }
        return matchesKeywordOrBukkit(stack, keywords);
    }

    private static String readBukkitTag(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag pbv = data.copyTag().getCompound("PublicBukkitValues").orElse(null);
        if (pbv == null || pbv.isEmpty()) return null;
        String ftid = pbv.getString("minecraft:ftid").orElse("");
        if (!ftid.isEmpty()) return ftid.toLowerCase(Locale.ROOT);
        String don = pbv.getString("minecraft:don-item").orElse("");
        return don.isEmpty() ? null : don.toLowerCase(Locale.ROOT);
    }

    private static int readBukkitInt(ItemStack stack, String key) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return 0;
        CompoundTag pbv = data.copyTag().getCompound("PublicBukkitValues").orElse(null);
        if (pbv == null) return 0;
        return pbv.getInt(key).orElse(0);
    }

    private static boolean hasLoreContaining(ItemStack stack, String substr) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        for (Component line : lore.lines()) {
            String s = line.getString().toLowerCase(Locale.ROOT).replace('ё', 'е');
            if (s.contains(substr)) return true;
        }
        return false;
    }

    private static boolean isPickaxe(Item item) {
        return item == Items.WOODEN_PICKAXE || item == Items.STONE_PICKAXE
                || item == Items.IRON_PICKAXE || item == Items.GOLDEN_PICKAXE
                || item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE;
    }

    private static int[] resolveDrillSpec(ItemStack stack, boolean funTime) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag root = data.copyTag();
            CompoundTag pbv = root.getCompound("PublicBukkitValues").orElse(null);
            if (pbv != null) {
                ListTag enchants = pbv.getList("minecraft:custom-enchantments").orElse(null);
                if (enchants != null) {
                    for (int i = 0; i < enchants.size(); i++) {
                        CompoundTag entry = enchants.getCompound(i).orElse(null);
                        if (entry == null) continue;
                        String type = entry.getString("minecraft:type").orElse("").toLowerCase(Locale.ROOT);
                        if (type.isEmpty()) continue;
                        if (funTime) {
                            if (type.contains("mega")) return new int[]{4, 5};
                            if (type.contains("bulldozer")) {
                                int lvl = entry.getInt("minecraft:level").orElse(1);
                                return new int[]{1, lvl >= 2 ? 3 : 1};
                            }
                        } else if (type.contains("drill")) {
                            int lvl = entry.getInt("minecraft:level").orElse(1);
                            return new int[]{1, lvl >= 2 ? 2 : 1};
                        }
                    }
                }
            }
        }
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component text : lore.lines()) {
                String line = text.getString();
                if (line == null) continue;
                String lower = line.toLowerCase(Locale.ROOT);
                if (funTime) {
                    if (lower.contains("9x9x5") || lower.contains("мега-бульдозер")) return new int[]{4, 5};
                    if (line.contains("Бульдозер II")) return new int[]{1, 3};
                    if (line.contains("Бульдозер I")) return new int[]{1, 1};
                } else {
                    if (line.contains("Бур II")) return new int[]{1, 2};
                    if (line.contains("Бур I")) return new int[]{1, 1};
                }
            }
        }
        return null;
    }

    private boolean hasEnemyInRadius(Minecraft mc, Vec3 center, double radius) {
        if (mc.level == null || mc.player == null) return false;
        double rSq = radius * radius;
        for (Player p : mc.level.players()) {
            if (!isValidTarget(mc.player, p, true)) continue;
            if (p.distanceToSqr(center) <= rSq) return true;
        }
        return false;
    }

    private boolean hasFriendInRadius(Minecraft mc, Vec3 center, double radius) {
        if (mc.level == null || mc.player == null) return false;
        double rSq = radius * radius;
        for (Player p : mc.level.players()) {
            if (!isValidTarget(mc.player, p, false)) continue;
            if (p.distanceToSqr(center) <= rSq) return true;
        }
        return false;
    }

    private boolean hasEnemyInBox(Minecraft mc, AABB box) {
        if (mc.level == null || mc.player == null) return false;
        for (Player p : mc.level.players()) {
            if (!isValidTarget(mc.player, p, true)) continue;
            if (box.contains(p.position()) || box.intersects(p.getBoundingBox())) return true;
        }
        return false;
    }

    private boolean hasEnemyInBlockCluster(Minecraft mc, Set<BlockPos> blocks) {
        if (mc.level == null || mc.player == null) return false;
        for (Player p : mc.level.players()) {
            if (!isValidTarget(mc.player, p, true)) continue;
            BlockPos bp = p.blockPosition();
            if (blocks.contains(bp) || blocks.contains(bp.above())) return true;
        }
        return false;
    }

    private static boolean isValidTarget(Player self, Player p, boolean enemyOnly) {
        if (p == self || p.isSpectator() || !p.isAlive()) return false;
        if (EntityUtil.isNakedInvisible(p)) return false;
        boolean isFriend = FriendManager.getInstance().isFriend(p.getName().getString());
        return enemyOnly != isFriend;
    }

    private static double findGroundY(Minecraft mc, double x, double y, double z) {
        Vec3 start = new Vec3(x, y + 0.35, z);
        BlockHitResult hit = mc.level.clip(new ClipContext(
                start, new Vec3(x, y - 3.0, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
        ));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y + 0.025;
        }
        return y + 0.025;
    }

    private void renderCyberCircle(VertexConsumer buf, Vec3 center, Vec3 camPos, float radius,
                                   int primaryCol, int hitCol, float threat) {
        int color = ColorUtil.interpolate(primaryCol, hitCol, threat);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        float cx = (float) (center.x - camPos.x);
        float cy = (float) (center.y - camPos.y);
        float cz = (float) (center.z - camPos.z);

        int segments = 72;
        float angleStep = (float) (2.0 * Math.PI / segments);
        float baseFillAlpha = (float) fillOpacity.get();

        if (baseFillAlpha > 0.5f) {
            int alphaInner = Math.round(baseFillAlpha * 0.45f);
            int alphaOuter = Math.round(baseFillAlpha * 0.85f);
            float fillRadius = Math.max(0.2f, radius - 0.05f);

            for (int i = 0; i < segments; i++) {
                float a1 = i * angleStep;
                float a2 = (i + 1) * angleStep;

                float x1 = cx + Mth.sin(a1) * fillRadius;
                float z1 = cz + Mth.cos(a1) * fillRadius;
                float x2 = cx + Mth.sin(a2) * fillRadius;
                float z2 = cz + Mth.cos(a2) * fillRadius;

                drawTriDoubleSided(buf, cx, cy, cz, x1, cy, z1, x2, cy, z2, r, g, b, alphaInner, alphaOuter);
            }
        }

        float coreHalfW = 0.045f;
        float haloWidth = 0.14f;
        float rIn = Math.max(0.05f, radius - coreHalfW);
        float rOut = radius + coreHalfW;
        float rHalo = radius + haloWidth;

        for (int i = 0; i < segments; i++) {
            float a1 = i * angleStep;
            float a2 = (i + 1) * angleStep;
            float s1 = Mth.sin(a1), c1 = Mth.cos(a1);
            float s2 = Mth.sin(a2), c2 = Mth.cos(a2);

            drawQuadDoubleSided(buf,
                    cx + s1 * rIn, cy + 0.01f, cz + c1 * rIn,
                    cx + s1 * rOut, cy + 0.01f, cz + c1 * rOut,
                    cx + s2 * rOut, cy + 0.01f, cz + c2 * rOut,
                    cx + s2 * rIn, cy + 0.01f, cz + c2 * rIn,
                    r, g, b, 235);

            drawQuadDoubleSidedGrad(buf,
                    cx + s1 * rOut, cy + 0.01f, cz + c1 * rOut,
                    cx + s1 * rHalo, cy + 0.01f, cz + c1 * rHalo,
                    cx + s2 * rHalo, cy + 0.01f, cz + c2 * rHalo,
                    cx + s2 * rOut, cy + 0.01f, cz + c2 * rOut,
                    r, g, b, 90, 0);
        }
    }

    private void renderZoneBox(VertexConsumer buf, AABB box, Vec3 camPos,
                               int primaryCol, int hitCol, float threat, boolean showCorners) {
        int color = ColorUtil.interpolate(primaryCol, hitCol, threat);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        float x1 = (float) (box.minX - camPos.x);
        float y1 = (float) (box.minY - camPos.y);
        float z1 = (float) (box.minZ - camPos.z);
        float x2 = (float) (box.maxX - camPos.x);
        float y2 = (float) (box.maxY - camPos.y);
        float z2 = (float) (box.maxZ - camPos.z);

        int faceAlpha = Math.round(Mth.clamp((float) fillOpacity.get(), 0.0f, 100.0f) * 0.65f);
        if (faceAlpha > 0) {
            drawQuadDoubleSided(buf, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, faceAlpha);
            drawQuadDoubleSided(buf, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, faceAlpha);
            drawQuadDoubleSided(buf, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, r, g, b, faceAlpha);
            drawQuadDoubleSided(buf, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, faceAlpha);
            drawQuadDoubleSided(buf, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, faceAlpha);
            drawQuadDoubleSided(buf, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, r, g, b, faceAlpha);
        }

        float edgeT = 0.018f;
        int edgeA = 235;
        drawSolidBox(buf, x1 - edgeT, y1 - edgeT, z1 - edgeT, x2 + edgeT, y1 + edgeT, z1 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x1 - edgeT, y1 - edgeT, z2 - edgeT, x2 + edgeT, y1 + edgeT, z2 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x1 - edgeT, y2 - edgeT, z1 - edgeT, x2 + edgeT, y2 + edgeT, z1 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x1 - edgeT, y2 - edgeT, z2 - edgeT, x2 + edgeT, y2 + edgeT, z2 + edgeT, r, g, b, edgeA);

        drawSolidBox(buf, x1 - edgeT, y1, z1 - edgeT, x1 + edgeT, y2, z1 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x2 - edgeT, y1, z1 - edgeT, x2 + edgeT, y2, z1 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x1 - edgeT, y1, z2 - edgeT, x1 + edgeT, y2, z2 + edgeT, r, g, b, edgeA);
        drawSolidBox(buf, x2 - edgeT, y1, z2 - edgeT, x2 + edgeT, y2, z2 + edgeT, r, g, b, edgeA);

        drawSolidBox(buf, x1 - edgeT, y1 - edgeT, z1, x1 + edgeT, y1 + edgeT, z2, r, g, b, edgeA);
        drawSolidBox(buf, x2 - edgeT, y1 - edgeT, z1, x2 + edgeT, y1 + edgeT, z2, r, g, b, edgeA);
        drawSolidBox(buf, x1 - edgeT, y2 - edgeT, z1, x1 + edgeT, y2 + edgeT, z2, r, g, b, edgeA);
        drawSolidBox(buf, x2 - edgeT, y2 - edgeT, z1, x2 + edgeT, y2 + edgeT, z2, r, g, b, edgeA);

        if (showCorners) {
            float bLen = Math.min(0.60f, Math.min(x2 - x1, Math.min(y2 - y1, z2 - z1)) * 0.25f);
            float cT = 0.035f;
            float[] xs = {x1, x2};
            float[] ys = {y1, y2};
            float[] zs = {z1, z2};
            for (float kx : xs) {
                float sx = kx == x1 ? bLen : -bLen;
                for (float ky : ys) {
                    float sy = ky == y1 ? bLen : -bLen;
                    for (float kz : zs) {
                        float sz = kz == z1 ? bLen : -bLen;
                        drawSolidBox(buf, Math.min(kx, kx + sx) - cT, ky - cT, kz - cT, Math.max(kx, kx + sx) + cT, ky + cT, kz + cT, r, g, b, 255);
                        drawSolidBox(buf, kx - cT, Math.min(ky, ky + sy) - cT, kz - cT, kx + cT, Math.max(ky, ky + sy) + cT, kz + cT, r, g, b, 255);
                        drawSolidBox(buf, kx - cT, ky - cT, Math.min(kz, kz + sz) - cT, kx + cT, ky + cT, Math.max(kz, kz + sz) + cT, r, g, b, 255);
                    }
                }
            }
        }
    }

    private void renderBlockCluster(VertexConsumer buf, Set<BlockPos> blocks, Vec3 camPos,
                                    int primaryCol, int hitCol, float threat) {
        if (blocks.isEmpty()) return;
        int color = ColorUtil.interpolate(primaryCol, hitCol, threat);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos bp : blocks) {
            minX = Math.min(minX, bp.getX());
            minY = Math.min(minY, bp.getY());
            minZ = Math.min(minZ, bp.getZ());
            maxX = Math.max(maxX, bp.getX());
            maxY = Math.max(maxY, bp.getY());
            maxZ = Math.max(maxZ, bp.getZ());
        }

        int faceAlpha = Math.round(Mth.clamp((float) fillOpacity.get(), 10.0f, 100.0f) * 0.72f);
        float edgeT = 0.015f;

        for (BlockPos bp : blocks) {
            float iMinX = bp.getX() == minX ? 0.01f : 0.0f;
            float iMinY = bp.getY() == minY ? 0.01f : 0.0f;
            float iMinZ = bp.getZ() == minZ ? 0.01f : 0.0f;
            float iMaxX = bp.getX() == maxX ? 0.01f : 0.0f;
            float iMaxY = bp.getY() == maxY ? 0.01f : 0.0f;
            float iMaxZ = bp.getZ() == maxZ ? 0.01f : 0.0f;

            float x1 = (float) (bp.getX() - camPos.x + iMinX);
            float y1 = (float) (bp.getY() - camPos.y + iMinY);
            float z1 = (float) (bp.getZ() - camPos.z + iMinZ);
            float x2 = (float) (bp.getX() + 1 - camPos.x - iMaxX);
            float y2 = (float) (bp.getY() + 1 - camPos.y - iMaxY);
            float z2 = (float) (bp.getZ() + 1 - camPos.z - iMaxZ);

            boolean down = blocks.contains(bp.below());
            boolean up = blocks.contains(bp.above());
            boolean north = blocks.contains(bp.north());
            boolean south = blocks.contains(bp.south());
            boolean west = blocks.contains(bp.west());
            boolean east = blocks.contains(bp.east());

            if (!down) drawQuadDoubleSided(buf, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, faceAlpha);
            if (!up) drawQuadDoubleSided(buf, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, faceAlpha);
            if (!north) drawQuadDoubleSided(buf, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, r, g, b, faceAlpha);
            if (!south) drawQuadDoubleSided(buf, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, faceAlpha);
            if (!west) drawQuadDoubleSided(buf, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, faceAlpha);
            if (!east) drawQuadDoubleSided(buf, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, r, g, b, faceAlpha);

            if (!down) {
                if (!west) drawSolidBox(buf, x1 - edgeT, y1 - edgeT, z1, x1 + edgeT, y1 + edgeT, z2, r, g, b, 235);
                if (!east) drawSolidBox(buf, x2 - edgeT, y1 - edgeT, z1, x2 + edgeT, y1 + edgeT, z2, r, g, b, 235);
                if (!north) drawSolidBox(buf, x1, y1 - edgeT, z1 - edgeT, x2, y1 + edgeT, z1 + edgeT, r, g, b, 235);
                if (!south) drawSolidBox(buf, x1, y1 - edgeT, z2 - edgeT, x2, y1 + edgeT, z2 + edgeT, r, g, b, 235);
            }
            if (!up) {
                if (!west) drawSolidBox(buf, x1 - edgeT, y2 - edgeT, z1, x1 + edgeT, y2 + edgeT, z2, r, g, b, 235);
                if (!east) drawSolidBox(buf, x2 - edgeT, y2 - edgeT, z1, x2 + edgeT, y2 + edgeT, z2, r, g, b, 235);
                if (!north) drawSolidBox(buf, x1, y2 - edgeT, z1 - edgeT, x2, y2 + edgeT, z1 + edgeT, r, g, b, 235);
                if (!south) drawSolidBox(buf, x1, y2 - edgeT, z2 - edgeT, x2, y2 + edgeT, z2 + edgeT, r, g, b, 235);
            }
            if (!west && !north) drawSolidBox(buf, x1 - edgeT, y1, z1 - edgeT, x1 + edgeT, y2, z1 + edgeT, r, g, b, 235);
            if (!east && !north) drawSolidBox(buf, x2 - edgeT, y1, z1 - edgeT, x2 + edgeT, y2, z1 + edgeT, r, g, b, 235);
            if (!east && !south) drawSolidBox(buf, x2 - edgeT, y1, z2 - edgeT, x2 + edgeT, y2, z2 + edgeT, r, g, b, 235);
            if (!west && !south) drawSolidBox(buf, x1 - edgeT, y1, z2 - edgeT, x1 + edgeT, y2, z2 + edgeT, r, g, b, 235);
        }
    }

    private static void drawSolidBox(VertexConsumer buf,
                                     float x1, float y1, float z1,
                                     float x2, float y2, float z2,
                                     int r, int g, int b, int a) {
        if (x1 > x2) { float t = x1; x1 = x2; x2 = t; }
        if (y1 > y2) { float t = y1; y1 = y2; y2 = t; }
        if (z1 > z2) { float t = z1; z1 = z2; z2 = t; }
        drawQuadDoubleSided(buf, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, a);
        drawQuadDoubleSided(buf, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, a);
        drawQuadDoubleSided(buf, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, r, g, b, a);
        drawQuadDoubleSided(buf, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, a);
        drawQuadDoubleSided(buf, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, a);
        drawQuadDoubleSided(buf, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, r, g, b, a);
    }

    private static void drawQuadDoubleSided(VertexConsumer buf,
                                            float x1, float y1, float z1,
                                            float x2, float y2, float z2,
                                            float x3, float y3, float z3,
                                            float x4, float y4, float z4,
                                            int r, int g, int b, int a) {
        buf.addVertex(x1, y1, z1).setColor(r, g, b, a);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(x4, y4, z4).setColor(r, g, b, a);

        buf.addVertex(x4, y4, z4).setColor(r, g, b, a);
        buf.addVertex(x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, a);
    }

    private static void drawQuadDoubleSidedGrad(VertexConsumer buf,
                                                float x1, float y1, float z1,
                                                float x2, float y2, float z2,
                                                float x3, float y3, float z3,
                                                float x4, float y4, float z4,
                                                int r, int g, int b, int aIn, int aOut) {
        buf.addVertex(x1, y1, z1).setColor(r, g, b, aIn);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, aOut);
        buf.addVertex(x3, y3, z3).setColor(r, g, b, aOut);
        buf.addVertex(x4, y4, z4).setColor(r, g, b, aIn);

        buf.addVertex(x4, y4, z4).setColor(r, g, b, aIn);
        buf.addVertex(x3, y3, z3).setColor(r, g, b, aOut);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, aOut);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, aIn);
    }

    private static void drawTriDoubleSided(VertexConsumer buf,
                                           float cx, float cy, float cz,
                                           float x1, float y1, float z1,
                                           float x2, float y2, float z2,
                                           int r, int g, int b, int aCenter, int aEdge) {
        buf.addVertex(cx, cy, cz).setColor(r, g, b, aCenter);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, aEdge);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, aEdge);
        buf.addVertex(cx, cy, cz).setColor(r, g, b, aCenter);

        buf.addVertex(cx, cy, cz).setColor(r, g, b, aCenter);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, aEdge);
        buf.addVertex(x1, y1, z1).setColor(r, g, b, aEdge);
        buf.addVertex(cx, cy, cz).setColor(r, g, b, aCenter);
    }
}
