package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.EntityUtil;
import egg.client.util.ProjectUtil;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Classic overhead pixel heart health indicator above enemies (and optionally mobs).
 */
public class Hearts extends Module {
    private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    private static final Identifier HEART_ABSORB_FULL = Identifier.withDefaultNamespace("hud/heart/absorbing_full");
    private static final Identifier HEART_ABSORB_HALF = Identifier.withDefaultNamespace("hud/heart/absorbing_half");
    private static final Identifier HEART_POISON_FULL = Identifier.withDefaultNamespace("hud/heart/poisoned_full");
    private static final Identifier HEART_POISON_HALF = Identifier.withDefaultNamespace("hud/heart/poisoned_half");
    private static final Identifier HEART_WITHER_FULL = Identifier.withDefaultNamespace("hud/heart/withered_full");
    private static final Identifier HEART_WITHER_HALF = Identifier.withDefaultNamespace("hud/heart/withered_half");
    private static final Identifier HEART_FROZEN_FULL = Identifier.withDefaultNamespace("hud/heart/frozen_full");
    private static final Identifier HEART_FROZEN_HALF = Identifier.withDefaultNamespace("hud/heart/frozen_half");

    private static final int HEARTS_PER_ROW = 10;
    private static final int HEART_SIZE = 9;
    private static final int HEART_STEP_X = 8;
    private static final int ROW_STEP_Y = 9;

    private final BooleanSetting mobs = new BooleanSetting("Мобы", false, "Показывать сердца не только над игроками, но и над мобами");
    private final BooleanSetting absorption = new BooleanSetting("Золотые сердца", true, "Отображать полоску поглощения (золотые сердца)");
    private final BooleanSetting darkBacking = new BooleanSetting("Подложка", true, "Тёмная полупрозрачная подложка за сердцами");
    private final BooleanSetting statusColors = new BooleanSetting("Эффекты статуса", true, "Менять вид сердец при отравлении, иссушении и заморозке");
    private final BooleanSetting showSelf = new BooleanSetting("Себя от 3-го лица", false, "Отображать сердца над своим персонажем");
    private final SliderSetting scale = new SliderSetting("Размер", 1.0, 0.5, 1.8, 0.05, "Масштаб сердец над головой");
    private final SliderSetting heightOffset = new SliderSetting("Высота", 0.42, 0.0, 1.4, 0.05, "Смещение высоты над головой противника");

    private final Vector2f scratchPos = new Vector2f();
    private final Matrix3x2f bgMat = new Matrix3x2f();
    private final List<LivingEntity> targets = new ArrayList<>();

    public Hearts() {
        super("Hearts", "Отображает классические сердца здоровья над противником как в старых модах", Category.ESP);
        addSettings(mobs, absorption, darkBacking, statusColors, showSelf, scale, heightOffset);
    }

    public void render2D(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return;

        float tickDelta = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(true) : 1.0f;
        boolean inThirdPerson = !mc.options.getCameraType().isFirstPerson();
        NameTags nameTags = NameTags.getInstance();
        boolean nameTagsActive = nameTags != null && nameTags.isEnabled();

        targets.clear();
        if (mobs.get()) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity instanceof LivingEntity living && !(living instanceof ArmorStand)) {
                    targets.add(living);
                }
            }
        } else {
            targets.addAll(mc.level.players());
        }

        double maxDist = mobs.get() ? 48.0 : 64.0;
        double maxDistSq = maxDist * maxDist;

        for (LivingEntity entity : targets) {
            if (entity == null || !entity.isAlive() || entity.isSpectator()) continue;
            if (EntityUtil.isInvisible(entity) || entity.isInvisibleTo(mc.player)) continue;

            if (entity == mc.player) {
                if (!showSelf.get() || !inThirdPerson) continue;
            }

            double distSq = mc.player.distanceToSqr(entity);
            if (distSq > maxDistSq) continue;
            double dist = Math.sqrt(distSq);

            if (entity != mc.player && !isVisible(mc, entity)) {
                continue;
            }

            double wx = Mth.lerp(tickDelta, entity.xOld, entity.getX());
            double extraY = nameTagsActive && entity instanceof Player ? 0.40 : heightOffset.getValueFloat();
            double wy = Mth.lerp(tickDelta, entity.yOld, entity.getY()) + entity.getBbHeight() + extraY;
            double wz = Mth.lerp(tickDelta, entity.zOld, entity.getZ());

            if (!ProjectUtil.toScreen(wx, wy, wz, tickDelta, scratchPos) || !ProjectUtil.isOnScreen(scratchPos)) {
                continue;
            }

            float screenX = scratchPos.x;
            float screenY = scratchPos.y;
            if (nameTagsActive && entity instanceof Player player) {
                screenY -= nameTags.getOverheadHeight(player, (float) dist);
            }

            renderHeartsForEntity(context, entity, screenX, screenY, dist);
        }
    }

    private void renderHeartsForEntity(GuiGraphicsExtractor context, LivingEntity entity, float anchorX, float anchorY, double dist) {
        float maxHpRaw = Math.max(1.0f, entity.getMaxHealth());
        int totalRedHearts;
        int filledRedHalf;
        if (maxHpRaw <= 40.0f) {
            totalRedHearts = Math.max(1, Mth.ceil(maxHpRaw * 0.5f));
            filledRedHalf = Mth.clamp(Mth.ceil(entity.getHealth()), 0, totalRedHearts * 2);
        } else {
            totalRedHearts = HEARTS_PER_ROW;
            filledRedHalf = Mth.clamp(Math.round((entity.getHealth() / maxHpRaw) * 20.0f), 0, 20);
        }

        int totalAbsorbHearts = 0;
        int filledAbsorbHalf = 0;
        if (absorption.get() && entity.getAbsorptionAmount() > 0.01f) {
            filledAbsorbHalf = Mth.clamp(Mth.ceil(entity.getAbsorptionAmount()), 0, 20);
            totalAbsorbHearts = Mth.ceil(filledAbsorbHalf * 0.5f);
        }

        int redRows = Math.max(1, (totalRedHearts + HEARTS_PER_ROW - 1) / HEARTS_PER_ROW);
        int absorbRows = totalAbsorbHearts > 0 ? (totalAbsorbHearts + HEARTS_PER_ROW - 1) / HEARTS_PER_ROW : 0;
        int totalRows = redRows + absorbRows;

        int maxRowHearts = totalRows > 1 ? HEARTS_PER_ROW : Math.max(totalRedHearts, totalAbsorbHearts);
        int contentW = (maxRowHearts - 1) * HEART_STEP_X + HEART_SIZE;
        int contentH = (totalRows - 1) * ROW_STEP_Y + HEART_SIZE;

        float distScale = (float) Mth.clamp(1.0 - (dist - 6.0) * 0.016, 0.58, 1.15);
        float finalScale = scale.getValueFloat() * distScale;

        if (darkBacking.get()) {
            float padX = 3.5f;
            float padY = 2.5f;
            float boxW = contentW + padX * 2.0f;
            float boxH = contentH + padY * 2.0f;
            bgMat.identity().translate(anchorX, anchorY).scale(finalScale, finalScale);
            Draw2DProcessor.INSTANCE.drawRect(bgMat, -boxW / 2.0f, -boxH, boxW, boxH, 3.0f, 0xB80E1016);
            DrawBatcher.flushPending();
        }

        Identifier fullTex = HEART_FULL;
        Identifier halfTex = HEART_HALF;
        if (statusColors.get()) {
            if (entity.hasEffect(MobEffects.WITHER)) {
                fullTex = HEART_WITHER_FULL;
                halfTex = HEART_WITHER_HALF;
            } else if (entity.hasEffect(MobEffects.POISON)) {
                fullTex = HEART_POISON_FULL;
                halfTex = HEART_POISON_HALF;
            } else if (entity.isFullyFrozen()) {
                fullTex = HEART_FROZEN_FULL;
                halfTex = HEART_FROZEN_HALF;
            }
        }

        float originY = -contentH - (darkBacking.get() ? 2.5f : 0.0f);
        int hurtShake = entity.hurtTime > 5 ? -1 : 0;

        var matrices = context.pose();
        matrices.pushMatrix();
        matrices.translate(anchorX, anchorY);
        matrices.scale(finalScale, finalScale);

        // Draw golden absorption rows above red heart rows
        for (int i = 0; i < totalAbsorbHearts; i++) {
            int rowFromBottom = redRows + (i / HEARTS_PER_ROW);
            int col = i % HEARTS_PER_ROW;
            int rowCount = (i / HEARTS_PER_ROW == absorbRows - 1 && totalAbsorbHearts % HEARTS_PER_ROW != 0)
                    ? totalAbsorbHearts % HEARTS_PER_ROW
                    : HEARTS_PER_ROW;
            int rowW = (rowCount - 1) * HEART_STEP_X + HEART_SIZE;
            float rowLeft = -rowW / 2.0f;

            int hx = Math.round(rowLeft + col * HEART_STEP_X);
            int hy = Math.round(originY + (totalRows - 1 - rowFromBottom) * ROW_STEP_Y) + (col % 2 == 0 ? hurtShake : 0);

            context.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            int val = filledAbsorbHalf - i * 2;
            if (val >= 2) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_ABSORB_FULL, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            } else if (val == 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_ABSORB_HALF, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            }
        }

        // Draw standard red (or status-colored) heart rows
        for (int i = 0; i < totalRedHearts; i++) {
            int rowFromBottom = i / HEARTS_PER_ROW;
            int col = i % HEARTS_PER_ROW;
            int rowCount = (rowFromBottom == redRows - 1 && totalRedHearts % HEARTS_PER_ROW != 0)
                    ? totalRedHearts % HEARTS_PER_ROW
                    : HEARTS_PER_ROW;
            int rowW = (rowCount - 1) * HEART_STEP_X + HEART_SIZE;
            float rowLeft = -rowW / 2.0f;

            int hx = Math.round(rowLeft + col * HEART_STEP_X);
            int hy = Math.round(originY + (totalRows - 1 - rowFromBottom) * ROW_STEP_Y) + (col % 2 == 1 ? hurtShake : 0);

            context.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            int val = filledRedHalf - i * 2;
            if (val >= 2) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, fullTex, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            } else if (val == 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, halfTex, hx, hy, HEART_SIZE, HEART_SIZE, 0xFFFFFFFF);
            }
        }

        matrices.popMatrix();
    }

    private static boolean isVisible(Minecraft mc, LivingEntity entity) {
        if (entity instanceof Player player) {
            return NameTags.isPlayerVisible(mc, player);
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 targetEye = entity.getEyePosition();
        if (hasLineOfSight(mc, eye, targetEye)) return true;
        Vec3 targetCenter = entity.getBoundingBox().getCenter();
        return hasLineOfSight(mc, eye, targetCenter);
    }

    private static boolean hasLineOfSight(Minecraft mc, Vec3 eye, Vec3 target) {
        double distSq = eye.distanceToSqr(target);
        var hit = mc.level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(eye) >= distSq - 0.15;
    }
}
