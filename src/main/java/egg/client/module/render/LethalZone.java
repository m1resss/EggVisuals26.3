package egg.client.module.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.ColorUtil;
import egg.client.util.ProjectUtil;
import org.joml.Vector2f;

import java.util.*;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class LethalZone extends Module {

    private static LethalZone instance;

    private final BooleanSetting showCrystals = new BooleanSetting("Кристаллы", true, "Опасные зоны энд-кристаллов");
    private final BooleanSetting showAnchors = new BooleanSetting("Якоря", true, "Опасные зоны заряженных якорей");
    private final BooleanSetting showTnt = new BooleanSetting("ТНТ", true, "Опасные зоны активированного ТНТ");
    private final BooleanSetting damageBadge = new BooleanSetting("Таблички урона", true, "Метки урона над объектами");
    private final ModeSetting renderMode = new ModeSetting("Режим", "Поверхность", "Отображение на блоках", "Поверхность", "Полный блок");
    private final SliderSetting searchRange = new SliderSetting("Дистанция", 20.0, 8.0, 36.0, 2.0, "Дальность обнаружения угроз");
    private final SliderSetting fillOpacity = new SliderSetting("Прозрачность", 45.0, 10.0, 100.0, 5.0, "Прозрачность подсветки блоков");

    public static class HazardSource {
        public final String name;
        public final Vec3 pos;
        public final float power;
        public final float maxRadius;
        public final float currentDamage;
        public final boolean isLethal;
        public final float badgeOffsetY;
        public final String extraInfo;

        public HazardSource(String name, Vec3 pos, float power, float maxRadius,
                            float currentDamage, boolean isLethal, float badgeOffsetY, String extraInfo) {
            this.name = name;
            this.pos = pos;
            this.power = power;
            this.maxRadius = maxRadius;
            this.currentDamage = currentDamage;
            this.isLethal = isLethal;
            this.badgeOffsetY = badgeOffsetY;
            this.extraInfo = extraInfo;
        }
    }

    public static class DangerousBlock {
        public final BlockPos pos;
        public final float damage;
        public final boolean isLethal;

        public DangerousBlock(BlockPos pos, float damage, boolean isLethal) {
            this.pos = pos;
            this.damage = damage;
            this.isLethal = isLethal;
        }
    }

    private final List<HazardSource> activeHazards = new ArrayList<>();
    private final Vector2f scratchScreen = new Vector2f();
    private final Map<BlockPos, DangerousBlock> dangerBlocks = new LinkedHashMap<>();

    public LethalZone() {
        super("LethalZone", "Выделяет цветом опасные блоки в зоне поражения кристаллов, якорей и ТНТ", Category.ESP);
        instance = this;
        addSettings(showCrystals, showAnchors, showTnt, damageBadge, renderMode, searchRange, fillOpacity);
    }

    public static LethalZone getInstance() {
        return instance;
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer consumers, Vec3 camPos) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        updateHazards(mc.player);

        if (dangerBlocks.isEmpty()) return;

        VertexConsumer buf = consumers.getBuffer(RenderTypes.debugQuads());
        float opacity = (float) (fillOpacity.get() / 100.0);
        boolean fullBox = renderMode.is("Полный блок");

        for (DangerousBlock db : dangerBlocks.values()) {
            renderBlockHighlight(buf, db, camPos, opacity, fullBox);
        }
    }

    public void render2D(GuiGraphicsExtractor context) {
        if (!isEnabled() || !damageBadge.isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (activeHazards.isEmpty()) return;

        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        Font font = Fonts.ROCKSTAR_ROUND_BOLD;

        for (HazardSource h : activeHazards) {
            boolean onScreen = ProjectUtil.toScreen(h.pos.x, h.pos.y + h.badgeOffsetY, h.pos.z, scratchScreen);
            if (!onScreen || scratchScreen.x == Float.MAX_VALUE || scratchScreen.y == Float.MAX_VALUE) continue;
            if (scratchScreen.x < -120.0f || scratchScreen.x > screenW + 120.0f || scratchScreen.y < -120.0f || scratchScreen.y > screenH + 120.0f) {
                continue;
            }

            double dist = mc.player.position().distanceTo(h.pos);
            String distStr = String.format(Locale.US, "(%.1fm)", dist);

            String titleStr = h.extraInfo != null && !h.extraInfo.isEmpty() ? h.name + " " + h.extraInfo : h.name;

            String dmgStr;
            int statusCol;
            if (h.isLethal) {
                dmgStr = String.format(Locale.US, "-%.1f HP", h.currentDamage);
                statusCol = 0xFFFF385C;
            } else if (h.currentDamage > 10.0f) {
                dmgStr = String.format(Locale.US, "-%.1f HP", h.currentDamage);
                statusCol = 0xFFFFA800;
            } else if (h.currentDamage > 0.5f) {
                dmgStr = String.format(Locale.US, "-%.1f HP", h.currentDamage);
                statusCol = 0xFFFFD166;
            } else {
                dmgStr = "SAFE";
                statusCol = 0xFF34D399;
            }

            float scale = (float) Mth.clamp(1.0 - (dist - 5.0) / 36.0 * 0.32, 0.72, 1.02);
            float fontSize = 10.0f * scale;
            float padX = 7.0f * scale;
            float badgeH = 16.5f * scale;
            float gap = 5.0f * scale;
            float dotR = 2.4f * scale;

            float wTitle = font.a(titleStr, fontSize);
            float wDmg = font.a(dmgStr, fontSize);
            float wDist = font.a(distStr, fontSize);
            float badgeW = padX + (dotR * 2.0f) + gap + wTitle + gap + wDmg + gap + wDist + padX;

            float bx = scratchScreen.x - badgeW / 2.0f;
            float by = scratchScreen.y - badgeH / 2.0f;

            float cardRadius = 4.5f * scale;

            Draw2DProcessor.INSTANCE.drawGlow(null, bx, by + 1.0f * scale, badgeW, badgeH, cardRadius, ColorUtil.rgba(0, 0, 0, 110), 4.0f * scale);
            Draw2DProcessor.INSTANCE.drawRect(null, bx, by, badgeW, badgeH, cardRadius, ColorUtil.rgba(14, 16, 22, 220));
            Draw2DProcessor.INSTANCE.drawGradient(null, bx, by, badgeW, badgeH * 0.45f, cardRadius, ColorUtil.rgba(255, 255, 255, 14), ColorUtil.rgba(255, 255, 255, 14), 0, 0);

            int outlineCol = h.isLethal ? ColorUtil.rgba(255, 56, 92, 120) : (h.currentDamage > 10.0f ? ColorUtil.rgba(255, 168, 0, 100) : ColorUtil.rgba(255, 255, 255, 28));
            Draw2DProcessor.INSTANCE.drawOutline(null, bx, by, badgeW, badgeH, cardRadius, 0.8f, outlineCol);

            float dotCx = bx + padX + dotR;
            float dotCy = by + badgeH / 2.0f;
            Draw2DProcessor.INSTANCE.drawRect(null, dotCx - dotR, dotCy - dotR, dotR * 2.0f, dotR * 2.0f, dotR, statusCol);

            float ty = by + (badgeH - font.a(fontSize)) / 2.0f - 0.5f;

            float txTitle = dotCx + dotR + gap;
            font.a(null, titleStr, txTitle, ty, fontSize, 0xFFFFFFFF);

            float txDmg = txTitle + wTitle + gap;
            font.a(null, dmgStr, txDmg, ty, fontSize, statusCol);

            float txDist = txDmg + wDmg + gap;
            font.a(null, distStr, txDist, ty, fontSize, ColorUtil.rgba(165, 175, 195, 220));
        }

        DrawBatcher.flushPending();
    }

    private void updateHazards(Player player) {
        activeHazards.clear();
        dangerBlocks.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        double maxDist = searchRange.get();
        double maxDistSq = maxDist * maxDist;
        Vec3 pPos = player.position();

        if (showCrystals.isEnabled()) {
            for (EndCrystal crystal : mc.level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(maxDist), c -> c.isAlive())) {
                Vec3 cPos = crystal.position().add(0.0, 0.5, 0.0);
                if (cPos.distanceToSqr(pPos) > maxDistSq) continue;
                float power = 6.0f;
                float currentDmg = calculateExplosionDamage(player, cPos, power);
                float playerHp = player.getHealth() + player.getAbsorptionAmount();
                boolean lethal = currentDmg >= playerHp;
                activeHazards.add(new HazardSource("Crystal", cPos, power, power * 2.0f, currentDmg, lethal, 1.4f, null));
            }
        }

        if (showTnt.isEnabled()) {
            for (PrimedTnt tnt : mc.level.getEntitiesOfClass(PrimedTnt.class, player.getBoundingBox().inflate(maxDist), t -> t.isAlive())) {
                Vec3 tPos = tnt.position().add(0.0, 0.49, 0.0);
                if (tPos.distanceToSqr(pPos) > maxDistSq) continue;
                float power = 4.0f;
                float currentDmg = calculateExplosionDamage(player, tPos, power);
                float playerHp = player.getHealth() + player.getAbsorptionAmount();
                boolean lethal = currentDmg >= playerHp;
                int fuseTicks = tnt.getFuse();
                String fuseStr = String.format(Locale.US, "%.1fs", fuseTicks / 20.0f);
                activeHazards.add(new HazardSource("TNT", tPos, power, power * 2.0f, currentDmg, lethal, 1.2f, fuseStr));
            }
        }

        if (showAnchors.isEnabled() && mc.level.dimension() != net.minecraft.world.level.Level.NETHER) {
            BlockPos centerBp = BlockPos.containing(pPos);
            int bRadius = (int) Math.min(16.0, maxDist);
            BlockPos.MutableBlockPos mut = new BlockPos.MutableBlockPos();

            for (int dx = -bRadius; dx <= bRadius; dx++) {
                for (int dy = -5; dy <= 5; dy++) {
                    for (int dz = -bRadius; dz <= bRadius; dz++) {
                        mut.set(centerBp.getX() + dx, centerBp.getY() + dy, centerBp.getZ() + dz);
                        BlockState state = mc.level.getBlockState(mut);
                        if (state.is(Blocks.RESPAWN_ANCHOR)) {
                            int charges = state.getValue(RespawnAnchorBlock.CHARGE);
                            if (charges > 0) {
                                Vec3 aPos = new Vec3(mut.getX() + 0.5, mut.getY() + 0.5, mut.getZ() + 0.5);
                                if (aPos.distanceToSqr(pPos) > maxDistSq) continue;
                                float power = 5.0f;
                                float currentDmg = calculateExplosionDamage(player, aPos, power);
                                float playerHp = player.getHealth() + player.getAbsorptionAmount();
                                boolean lethal = currentDmg >= playerHp;
                                String chargeStr = charges + "★";
                                activeHazards.add(new HazardSource("Anchor", aPos, power, power * 2.0f, currentDmg, lethal, 1.1f, chargeStr));
                            }
                        }
                    }
                }
            }
        }

        if (activeHazards.isEmpty()) return;

        float playerHp = player.getHealth() + player.getAbsorptionAmount();

        for (HazardSource h : activeHazards) {
            int blockRadius = (int) Math.min(10, Math.ceil(h.maxRadius));
            BlockPos centerBp = BlockPos.containing(h.pos);
            double maxRSq = h.maxRadius * h.maxRadius;

            for (int dx = -blockRadius; dx <= blockRadius; dx++) {
                for (int dz = -blockRadius; dz <= blockRadius; dz++) {
                    double horizSq = dx * dx + dz * dz;
                    if (horizSq > maxRSq) continue;

                    for (int dy = -3; dy <= 3; dy++) {
                        BlockPos checkPos = new BlockPos(centerBp.getX() + dx, centerBp.getY() + dy, centerBp.getZ() + dz);
                        BlockState state = mc.level.getBlockState(checkPos);
                        if (state.isAir() || state.getCollisionShape(mc.level, checkPos).isEmpty()) continue;

                        BlockState above = mc.level.getBlockState(checkPos.above());
                        if (!above.getCollisionShape(mc.level, checkPos.above()).isEmpty()) continue;

                        Vec3 feetPos = new Vec3(checkPos.getX() + 0.5, checkPos.getY() + 1.0, checkPos.getZ() + 0.5);
                        double dist = feetPos.distanceTo(h.pos);
                        if (dist >= h.maxRadius) continue;

                        double exposure = calculatePointExposure(mc.level, h.pos, feetPos, player);
                        if (exposure <= 0.05) continue;

                        double q = dist / h.maxRadius;
                        double impact = (1.0 - q) * exposure;
                        double rawDmg = ((impact * impact + impact) / 2.0) * 7.0 * h.maxRadius + 1.0;
                        float finalDmg = applyArmorAndEnchants(player, (float) rawDmg);

                        if (finalDmg < 0.5f) continue;

                        boolean lethal = finalDmg >= playerHp;
                        DangerousBlock existing = dangerBlocks.get(checkPos);
                        if (existing == null || finalDmg > existing.damage) {
                            dangerBlocks.put(checkPos, new DangerousBlock(checkPos, finalDmg, lethal));
                        }
                    }
                }
            }
        }
    }

    private double calculatePointExposure(Level world, Vec3 source, Vec3 targetFeet, Player player) {
        Vec3 p1 = new Vec3(targetFeet.x, targetFeet.y + 0.15, targetFeet.z);
        Vec3 p2 = new Vec3(targetFeet.x, targetFeet.y + 0.9, targetFeet.z);
        Vec3 p3 = new Vec3(targetFeet.x, targetFeet.y + 1.7, targetFeet.z);

        double hits = 0.0;
        if (canRayReach(world, source, p1, player)) hits += 1.0;
        if (canRayReach(world, source, p2, player)) hits += 1.0;
        if (canRayReach(world, source, p3, player)) hits += 1.0;

        return hits / 3.0;
    }

    private boolean canRayReach(Level world, Vec3 from, Vec3 to, Player player) {
        BlockHitResult hit = world.clip(new ClipContext(
                from, to,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (hit.getType() == HitResult.Type.MISS) return true;
        double rayDistSq = from.distanceToSqr(to);
        return hit.getLocation().distanceToSqr(from) >= rayDistSq - 0.15;
    }

    private void renderBlockHighlight(VertexConsumer buf, DangerousBlock db, Vec3 camPos, float opacity, boolean fullBox) {
        float x1 = (float) (db.pos.getX() - camPos.x);
        float x2 = x1 + 1.0f;
        float z1 = (float) (db.pos.getZ() - camPos.z);
        float z2 = z1 + 1.0f;
        float yTop = (float) (db.pos.getY() + 1.002 - camPos.y);

        int r, g, b, fillA, borderA;
        if (db.isLethal) {
            r = 255;
            g = 46;
            b = 76;
            fillA = (int) (opacity * 95.0f);
            borderA = (int) (opacity * 235.0f);
        } else {
            r = 255;
            g = 168;
            b = 25;
            fillA = (int) (opacity * 60.0f);
            borderA = (int) (opacity * 190.0f);
        }

        buf.addVertex(x1, yTop, z1).setColor(r, g, b, fillA);
        buf.addVertex(x1, yTop, z2).setColor(r, g, b, fillA);
        buf.addVertex(x2, yTop, z2).setColor(r, g, b, fillA);
        buf.addVertex(x2, yTop, z1).setColor(r, g, b, fillA);

        float bw = 0.045f;
        buf.addVertex(x1, yTop + 0.001f, z1).setColor(r, g, b, borderA);
        buf.addVertex(x1, yTop + 0.001f, z1 + bw).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z1 + bw).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z1).setColor(r, g, b, borderA);

        buf.addVertex(x1, yTop + 0.001f, z2 - bw).setColor(r, g, b, borderA);
        buf.addVertex(x1, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z2 - bw).setColor(r, g, b, borderA);

        buf.addVertex(x1, yTop + 0.001f, z1).setColor(r, g, b, borderA);
        buf.addVertex(x1, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x1 + bw, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x1 + bw, yTop + 0.001f, z1).setColor(r, g, b, borderA);

        buf.addVertex(x2 - bw, yTop + 0.001f, z1).setColor(r, g, b, borderA);
        buf.addVertex(x2 - bw, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z2).setColor(r, g, b, borderA);
        buf.addVertex(x2, yTop + 0.001f, z1).setColor(r, g, b, borderA);

        if (fullBox) {
            float yBottom = (float) (db.pos.getY() - camPos.y);
            int sideA = fillA / 2;

            buf.addVertex(x1, yBottom, z1).setColor(r, g, b, sideA);
            buf.addVertex(x1, yTop, z1).setColor(r, g, b, sideA);
            buf.addVertex(x2, yTop, z1).setColor(r, g, b, sideA);
            buf.addVertex(x2, yBottom, z1).setColor(r, g, b, sideA);

            buf.addVertex(x1, yBottom, z2).setColor(r, g, b, sideA);
            buf.addVertex(x2, yBottom, z2).setColor(r, g, b, sideA);
            buf.addVertex(x2, yTop, z2).setColor(r, g, b, sideA);
            buf.addVertex(x1, yTop, z2).setColor(r, g, b, sideA);

            buf.addVertex(x1, yBottom, z1).setColor(r, g, b, sideA);
            buf.addVertex(x1, yBottom, z2).setColor(r, g, b, sideA);
            buf.addVertex(x1, yTop, z2).setColor(r, g, b, sideA);
            buf.addVertex(x1, yTop, z1).setColor(r, g, b, sideA);

            buf.addVertex(x2, yBottom, z1).setColor(r, g, b, sideA);
            buf.addVertex(x2, yTop, z1).setColor(r, g, b, sideA);
            buf.addVertex(x2, yTop, z2).setColor(r, g, b, sideA);
            buf.addVertex(x2, yBottom, z2).setColor(r, g, b, sideA);
        }
    }

    public static float calculateExplosionDamage(Player player, Vec3 explosionPos, float power) {
        if (player == null || player.level() == null) return 0.0f;
        double maxDist = power * 2.0;
        double dist = Math.sqrt(player.distanceToSqr(explosionPos));
        if (dist >= maxDist) return 0.0f;

        double q = dist / maxDist;
        double exposure = 1.0;
        try {
            exposure = ServerExplosion.getSeenPercent(explosionPos, player);
        } catch (Throwable ignored) {
            exposure = 0.80;
        }

        double impact = (1.0 - q) * exposure;
        double rawDamage = ((impact * impact + impact) / 2.0) * 7.0 * maxDist + 1.0;
        return applyArmorAndEnchants(player, (float) rawDamage);
    }

    private static float applyArmorAndEnchants(Player player, float rawDamage) {
        float armor = (float) player.getArmorValue();
        float toughness = 0.0f;
        try {
            toughness = (float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        } catch (Throwable ignored) {}

        float protPoints = 0.0f;
        EquipmentSlot[] armorSlots = {
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        };
        for (EquipmentSlot slot : armorSlots) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack != null && !stack.isEmpty()) {
                protPoints += 3.5f;
            }
        }

        float f = 2.0f + toughness / 4.0f;
        float g = Mth.clamp(armor - rawDamage / f, armor * 0.2f, 20.0f);
        float damageAfterArmor = rawDamage * (1.0f - g / 25.0f);

        float protClamp = Mth.clamp(protPoints, 0.0f, 20.0f);
        float finalDamage = damageAfterArmor * (1.0f - protClamp / 25.0f);

        if (player.hasEffect(MobEffects.RESISTANCE)) {
            int amp = player.getEffect(MobEffects.RESISTANCE).getAmplifier() + 1;
            finalDamage = finalDamage * Math.max(0.0f, 1.0f - amp * 0.2f);
        }

        return Math.max(0.0f, finalDamage);
    }
}
