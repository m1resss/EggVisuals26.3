package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.render.world.PearlRiftRenderer;
import egg.client.render.world.TrajectoryLines;
import egg.client.ui.theme.Theme;
import egg.client.util.EntityUtil;
import egg.client.util.ColorUtil;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class Trajectories extends Module {

    private final ModeSetting colorMode = new ModeSetting("Режим цвета", "Кастом", "Выбор источника цвета", "Кастом", "Акцент", "Радуга");
    private final ColorSetting customColor = new ColorSetting("Цвет", 0xFFFF6B81, "Цвет траектории и круга");
    private final SliderSetting circleRadius = new SliderSetting("Радиус круга", 0.45, 0.20, 1.20, 0.05, "Радиус светящегося круга приземления");
    private final SliderSetting lineWidth = new SliderSetting("Толщина линии", 1.55, 0.75, 2.50, 0.05, "Толщина линии в пикселях при 1080p") {
        @Override
        public void set(double value) {
            super.set(value > 0.0 && value <= 0.060
                    ? Mth.clampedMap(value, 0.010, 0.060, 1.10, 2.20) : value);
        }
    };
    private final BooleanSetting showLine = new BooleanSetting("Линия полета", true, "Отображать траекторию полета снаряда");
    private final BooleanSetting verticalRay = new BooleanSetting("Вертикальный луч", true, "Световой луч вверх от точки приземления");
    private final SliderSetting rayHeight = new SliderSetting("Высота луча", 1.0, 0.3, 3.0, 0.1, "Высота вертикального светового луча");
    private final BooleanSetting glowEffect = new BooleanSetting("Неоновое свечение", true, "Мягкое неоновое свечение линии и круга");
    private final BooleanSetting handOffset = new BooleanSetting("От руки (1-е лицо)", true, "Начало траектории из руки игрока");
    private final SliderSetting smoothSpeed = new SliderSetting("Плавность", 22.0, 5.0, 40.0, 1.0, "Скорость плавного следования круга");
    private final SliderSetting pullThreshold = new SliderSetting("При натяжении", 0.0, 0.0, 1.0, 0.05, "Порог натяжения лука (0 - всегда)");
    private final BooleanSetting inFlightPrediction = new BooleanSetting("Линия летящих снарядов", true, "Прогноз полёта уже запущенных снарядов");
    private final BooleanSetting pearlPortal = new BooleanSetting("3D-портал жемчуга", true, "Раскрывать 3D-разлом с частицами в точке падения жемчуга");
    private final BooleanSetting thematicMarkers = new BooleanSetting("Тематика лука и зелий", true, "3D-прицел для лука/арбалета/трезубца и алхимические круги с пузырьками для зелий");
    private final BooleanSetting potionRadius = new BooleanSetting("Радиус зелий", true, "Круглая зона на земле, где вы получите эффект от зелья");
    private final BooleanSetting potionEffectColor = new BooleanSetting("Цвет эффекта зелья", true, "Цвет зоны по эффекту зелья (зелёный — вы в зоне)");

    private ByteBufferBuilder lineAllocator;
    private ByteBufferBuilder potionAllocator;

    public Trajectories() {
        super("Trajectories", "Показывает линию полета стрел, зелий и жемчуга края", Category.ESP);
        customColor.setVisible(() -> "Кастом".equals(colorMode.get()));
        rayHeight.setVisible(() -> verticalRay.get());
        pullThreshold.setVisible(() -> showLine.get());
        potionEffectColor.setVisible(() -> potionRadius.isEnabled());
        addSettings(colorMode, customColor, circleRadius, lineWidth, showLine, verticalRay, rayHeight, glowEffect, handOffset, smoothSpeed, pullThreshold, inFlightPrediction, pearlPortal, thematicMarkers, potionRadius, potionEffectColor);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        if (lineAllocator != null) {
            lineAllocator.close();
            lineAllocator = null;
        }
        if (potionAllocator != null) {
            potionAllocator.close();
            potionAllocator = null;
        }
    }

    public void render(WorldMeshBuffer consumers, Vec3 camPos) {
        Minecraft mc = Minecraft.getInstance();
        float tickDelta = mc.getDeltaTracker() != null ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 1.0f;
        render(consumers, camPos, tickDelta);
    }

    public void render(WorldMeshBuffer consumers, Vec3 camPos, float tickDelta) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        if (lineAllocator == null) lineAllocator = new ByteBufferBuilder(48 * 1024);
        try {
            BufferBuilder mesh = new BufferBuilder(lineAllocator, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            Vector3f forward = new Vector3f(0, 0, -1).rotate(mc.gameRenderer.mainCamera().rotation());
            float pixelScale = Mth.clamp(mc.gameRenderer.mainRenderTarget().height / 1080.0f, 0.78f, 1.75f);
            var lines = new TrajectoryLines(mesh, camPos, new Vec3(forward.x, forward.y, forward.z),
                    lineWidth.getValueFloat(), pixelScale, glowEffect.isEnabled());
            renderEffects(mc, consumers, camPos, tickDelta, lines);
            var built = mesh.build();
            if (built != null) MeshDrawUtil.drawLabeled(Pipelines.TRAJECTORY_LINE, built, "Egg trajectory line");
        } finally {
            lineAllocator.discard();
        }
    }

    private void renderEffects(Minecraft mc, WorldMeshBuffer consumers, Vec3 camPos, float tickDelta, TrajectoryLines lines) {
        int col = resolveColor();

        VertexConsumer quadBuffer = consumers.getBuffer(RenderTypes.debugQuads());
        VertexConsumer glowBuffer = glowEffect.isEnabled() ? consumers.getBuffer(RenderTypes.lightning()) : null;
        List<PotionZone> potionZones = potionRadius.isEnabled() ? new ArrayList<>(4) : null;

        if (inFlightPrediction.isEnabled() || pearlPortal.isEnabled() || thematicMarkers.isEnabled()) {
            AABB viewRange = mc.player.getBoundingBox().inflate(80.0);
            for (Entity entity : mc.level.getEntities(mc.player, viewRange)) {
                if (entity instanceof Projectile projectile && projectile.isAlive()
                        && projectile.getDeltaMovement().lengthSqr() >= 0.0001) {
                    TrajectoryResult flyRes = simulateInFlight(mc, projectile, tickDelta);
                    if (showLine.isEnabled() && inFlightPrediction.isEnabled()) {
                        lines.path(flyRes.path, Vec3.ZERO, col);
                    }
                    if (pearlPortal.isEnabled() && projectile instanceof ThrownEnderpearl pearlEntity && flyRes.path.size() >= 2) {
                        Entity owner = pearlEntity.getOwner();
                        boolean isEnemy = owner != null && owner != mc.player;
                        int portalColor = isEnemy && "Акцент".equals(colorMode.get()) ? 0xFFFF4D8D : col;
                        int timeMs = Math.max(0, Math.round(flyRes.impactTicks * 50.0f));
                        PearlRiftRenderer.getInstance().submitPortal(
                                pearlEntity.getId(), flyRes.impactPoint, flyRes.impactSide,
                                timeMs, true, portalColor, circleRadius.getValueFloat()
                        );
                    } else if (thematicMarkers.isEnabled() && flyRes.path.size() >= 2 && flyRes.hitEntity == null) {
                        if (projectile instanceof AbstractThrownPotion potionEntity) {
                            ItemStack potStack = potionEntity.getItem();
                            int potCol = resolvePotionImpactColor(potStack, col);
                            PearlRiftRenderer.getInstance().submitThematicImpact(
                                    projectile.getId(), PearlRiftRenderer.ImpactKind.POTION,
                                    flyRes.impactPoint, flyRes.impactSide, 1.0f, potCol, circleRadius.getValueFloat()
                            );
                        } else if (!(projectile instanceof ThrowableProjectile)) {
                            PearlRiftRenderer.getInstance().submitThematicImpact(
                                    projectile.getId(), PearlRiftRenderer.ImpactKind.ARCHERY,
                                    flyRes.impactPoint, flyRes.impactSide, 1.0f, col, circleRadius.getValueFloat()
                            );
                        }
                    }
                    if (potionZones != null && projectile instanceof AbstractThrownPotion potionEntity && flyRes.path.size() >= 2) {
                        ItemStack potStack = potionEntity.getItem();
                        if (isAreaPotion(potStack.getItem())) {
                            potionZones.add(new PotionZone(flyRes.impactPoint, potStack));
                        }
                    }
                }
            }
        }

        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        if (isThrowableOrWeapon(main.getItem())) {
            renderItemPrediction(mc, main, InteractionHand.MAIN_HAND, quadBuffer, glowBuffer, camPos, col, tickDelta, lines, potionZones);
        } else if (isThrowableOrWeapon(off.getItem())) {
            renderItemPrediction(mc, off, InteractionHand.OFF_HAND, quadBuffer, glowBuffer, camPos, col, tickDelta, lines, potionZones);
        }

        if (potionZones != null && !potionZones.isEmpty()) {
            renderPotionZones(mc, potionZones, camPos, col);
        }
    }

    private int resolveColor() {
        String mode = colorMode.get();
        if ("Акцент".equals(mode)) {
            return Theme.getAccent();
        } else if ("Радуга".equals(mode)) {
            float hue = (System.currentTimeMillis() % 4500L) / 4500.0f;
            return java.awt.Color.HSBtoRGB(hue, 0.80f, 1.0f);
        }
        return customColor.get();
    }

    private boolean isThrowableOrWeapon(Item item) {
        return item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem
                || item == Items.ENDER_PEARL || item == Items.SNOWBALL || item == Items.EGG
                || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION
                || item == Items.EXPERIENCE_BOTTLE || item == Items.WIND_CHARGE;
    }

    private void renderItemPrediction(Minecraft mc, ItemStack stack, InteractionHand hand,
                                      VertexConsumer quadBuffer, VertexConsumer glowBuffer, Vec3 camPos,
                                      int color, float tickDelta, TrajectoryLines lines, List<PotionZone> potionZones) {
        if (stack == null || stack.isEmpty()) return;
        Item item = stack.getItem();

        float speed = 0.0f;
        boolean isThrowable = false;
        float pitchOffset = 0.0f;
        double gravity = 0.03;

        if (item instanceof BowItem) {
            float pull = getBowPull(mc.player);
            if (pull <= 0.0f) {
                speed = 3.0f;
            } else {
                speed = pull * 3.0f;
            }
            gravity = 0.05;
        } else if (item instanceof CrossbowItem) {
            speed = 3.15f;
            gravity = 0.05;
        } else if (item instanceof TridentItem) {
            speed = 2.5f;
            gravity = 0.05;
        } else if (item == Items.ENDER_PEARL || item == Items.SNOWBALL || item == Items.EGG) {
            speed = 1.5f;
            isThrowable = true;
            gravity = 0.03;
        } else if (item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            speed = 0.5f;
            isThrowable = true;
            pitchOffset = -20.0f;
            gravity = 0.05;
        } else if (item == Items.EXPERIENCE_BOTTLE) {
            speed = 0.7f;
            isThrowable = true;
            pitchOffset = -20.0f;
            gravity = 0.07;
        } else if (item == Items.WIND_CHARGE) {
            speed = 1.5f;
            isThrowable = true;
            gravity = 0.005;
        }

        if (speed <= 0.0f) return;

        if (pullThreshold.get() > 0.0) {
            if (item instanceof BowItem) {
                if (getBowPull(mc.player) < pullThreshold.get()) return;
            } else if (item instanceof CrossbowItem) {
                if (!CrossbowItem.isCharged(stack) && !mc.player.isUsingItem()) return;
            } else if (item instanceof TridentItem) {
                if (!mc.player.isUsingItem()) return;
            }
        }

        boolean isMulti = (item instanceof CrossbowItem) && hasMultishot(stack);
        float[] yawSpreads = isMulti ? new float[]{-10.0f, 0.0f, 10.0f} : new float[]{0.0f};

        Vec3 eyePos;
        if (mc.options.getCameraType().isFirstPerson()) {
            eyePos = camPos;
        } else {
            double px = Mth.lerp(tickDelta, mc.player.xOld, mc.player.getX());
            double py = Mth.lerp(tickDelta, mc.player.yOld, mc.player.getY()) + mc.player.getEyeHeight(mc.player.getPose());
            double pz = Mth.lerp(tickDelta, mc.player.zOld, mc.player.getZ());
            eyePos = new Vec3(px, py, pz);
        }

        Vec3 offset = Vec3.ZERO;
        if (handOffset.isEnabled() && mc.options.getCameraType().isFirstPerson()) {
            HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
            float side = arm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
            Vector3f local = new Vector3f(side * 0.25f, -0.19f, -0.34f).rotate(mc.gameRenderer.mainCamera().rotation());
            offset = new Vec3(local.x, local.y, local.z);
        }

        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        for (int i = 0; i < yawSpreads.length; i++) {
            float yawSpread = yawSpreads[i];
            TrajectoryResult res = simulateTrajectory(mc, eyePos, speed, isThrowable, pitchOffset, gravity, yawSpread, tickDelta);
            if (res.path.size() >= 2) {
                if (showLine.isEnabled()) {
                    lines.path(res.path, offset, color);
                }

                if (res.hitEntity instanceof LivingEntity target && target.isAlive() && target != mc.player) {
                    AABB targetBox = CustomHitbox.getInterpolatedBoundingBox(target, tickDelta);
                    CustomHitbox.renderHitbox(quadBuffer, targetBox, camPos,
                            true, r, g, b, 45,
                            true, r, g, b, 240,
                            1.2f);
                } else if (item == Items.ENDER_PEARL && pearlPortal.isEnabled()) {
                    int timeMs = Math.max(0, Math.round(res.impactTicks * 50.0f));
                    PearlRiftRenderer.getInstance().submitPortal(
                            -1, res.impactPoint, res.impactSide,
                            timeMs, false, color, circleRadius.getValueFloat()
                    );
                } else if (thematicMarkers.isEnabled() && (item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem)) {
                    float tension = item instanceof BowItem ? getBowPull(mc.player)
                            : item instanceof CrossbowItem ? (CrossbowItem.isCharged(stack) ? 1.0f : 0.45f)
                            : (mc.player.isUsingItem() ? 1.0f : 0.55f);
                    PearlRiftRenderer.getInstance().submitThematicImpact(
                            -10 - i, PearlRiftRenderer.ImpactKind.ARCHERY,
                            res.impactPoint, res.impactSide, tension, color, circleRadius.getValueFloat()
                    );
                } else if (thematicMarkers.isEnabled() && (isAreaPotion(item) || item == Items.EXPERIENCE_BOTTLE)) {
                    int potCol = item == Items.EXPERIENCE_BOTTLE ? 0xFF9BF542 : resolvePotionImpactColor(stack, color);
                    PearlRiftRenderer.getInstance().submitThematicImpact(
                            -20 - i, PearlRiftRenderer.ImpactKind.POTION,
                            res.impactPoint, res.impactSide, 0.85f, potCol, circleRadius.getValueFloat()
                    );
                } else {
                    renderLandingCircle(quadBuffer, glowBuffer, res.impactPoint, camPos, res.impactSide, r, g, b, lines);
                }
                if (potionZones != null && isAreaPotion(item)) {
                    potionZones.add(new PotionZone(res.impactPoint, stack));
                }
            }
        }
    }

    private boolean hasMultishot(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ItemEnchantments enchants = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : enchants.keySet()) {
            if (entry.getRegisteredName().contains("multishot")) return true;
        }
        return false;
    }

    private float getBowPull(LivingEntity player) {
        if (!player.isUsingItem()) return 0.0f;
        ItemStack active = player.getUseItem();
        if (!(active.getItem() instanceof BowItem)) return 0.0f;
        int useTicks = active.getItem().getUseDuration(active, player) - player.getUseItemRemainingTicks();
        float f = useTicks / 20.0f;
        return Math.min(((f * f) + (f * 2.0f)) / 3.0f, 1.0f);
    }

    private TrajectoryResult simulateTrajectory(Minecraft mc, Vec3 startPos, float speed, boolean isThrowable,
                                                float pitchOffset, double gravity, float yawSpreadDegrees, float tickDelta) {
        float playerPitch = mc.player.getViewXRot(tickDelta) + pitchOffset;
        float playerYaw = mc.player.getViewYRot(tickDelta) + yawSpreadDegrees;

        float f = playerPitch * ((float) Math.PI / 180F);
        float g = -playerYaw * ((float) Math.PI / 180F);
        float h = Mth.cos(g);
        float i = Mth.sin(g);
        float j = Mth.cos(f);
        float k = Mth.sin(f);
        Vec3 look = new Vec3((double) (i * j), (double) (-k), (double) (h * j)).normalize();

        Vec3 vel = look.scale(speed);
        Vec3 pVel = mc.player.getDeltaMovement();
        vel = vel.add(pVel.x, mc.player.onGround() ? 0.0 : pVel.y, pVel.z);

        Vec3 pos = startPos;
        List<Vec3> path = new ArrayList<>();
        path.add(pos);
        Vec3 impactPoint = pos;

        for (int step = 0; step < 160 && vel.lengthSqr() >= 1e-6; step++) {
            Vec3 next = pos.add(vel);
            BlockHitResult hitBlock = mc.level.clip(new ClipContext(
                    pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));

            Vec3 end = hitBlock.getType() != HitResult.Type.MISS ? hitBlock.getLocation() : next;

            Entity hitEntity = raycastEntity(mc, pos, end, mc.player);
            if (hitEntity != null) {
                impactPoint = hitEntity.getBoundingBox().inflate(0.3).clip(pos, end).orElse(end);
                float frac = (float) Math.clamp(pos.distanceTo(impactPoint) / Math.max(1e-5, pos.distanceTo(next)), 0.0, 1.0);
                path.add(impactPoint);
                return new TrajectoryResult(path, impactPoint, Direction.UP, hitEntity, step + frac);
            }

            if (hitBlock.getType() != HitResult.Type.MISS) {
                impactPoint = hitBlock.getLocation();
                float frac = (float) Math.clamp(pos.distanceTo(impactPoint) / Math.max(1e-5, pos.distanceTo(next)), 0.0, 1.0);
                path.add(impactPoint);
                return new TrajectoryResult(path, impactPoint, hitBlock.getDirection(), null, step + frac);
            }

            pos = next;
            double drag = 0.99;
            BlockPos bpos = BlockPos.containing(pos);
            if (mc.level.getFluidState(bpos).is(FluidTags.WATER)) {
                drag = isThrowable ? 0.80 : 0.60;
            }

            if (isThrowable) {
                vel = new Vec3(vel.x * drag, (vel.y - gravity) * drag, vel.z * drag);
            } else {
                vel = new Vec3(vel.x * drag, (vel.y * drag) - gravity, vel.z * drag);
            }
            path.add(pos);
            impactPoint = pos;
        }

        return new TrajectoryResult(path, impactPoint, Direction.UP, null, 160.0f);
    }

    private TrajectoryResult simulateInFlight(Minecraft mc, Entity entity, float tickDelta) {
        Vec3 vel = entity.getDeltaMovement();
        double ix = Mth.lerp(tickDelta, entity.xOld, entity.getX());
        double iy = Mth.lerp(tickDelta, entity.yOld, entity.getY());
        double iz = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
        // Simulate physics strictly from tick-aligned entity.position() so impact doesn't jitter between frames
        Vec3 pos = entity.position();

        boolean isThrowable = entity instanceof ThrowableProjectile;
        double gravity = entity instanceof AbstractThrownPotion ? 0.05 : 0.03;

        List<Vec3> path = new ArrayList<>();
        path.add(new Vec3(ix, iy, iz));

        for (int step = 0; step < 140 && vel.lengthSqr() >= 1e-6; step++) {
            Vec3 next = pos.add(vel);
            BlockHitResult hit = mc.level.clip(new ClipContext(
                    pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));

            Vec3 end = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : next;
            Entity hitEntity = raycastEntity(mc, pos, end, entity);
            if (hitEntity != null) {
                Vec3 entImpact = hitEntity.getBoundingBox().inflate(0.3).clip(pos, end).orElse(end);
                float frac = (float) Math.clamp(pos.distanceTo(entImpact) / Math.max(1e-5, pos.distanceTo(next)), 0.0, 1.0);
                path.add(entImpact);
                return new TrajectoryResult(path, entImpact, Direction.UP, hitEntity, Math.max(0.0f, step + frac - tickDelta));
            }

            if (hit.getType() != HitResult.Type.MISS) {
                float frac = (float) Math.clamp(pos.distanceTo(hit.getLocation()) / Math.max(1e-5, pos.distanceTo(next)), 0.0, 1.0);
                path.add(hit.getLocation());
                return new TrajectoryResult(path, hit.getLocation(), hit.getDirection(), null, Math.max(0.0f, step + frac - tickDelta));
            }

            pos = next;
            double drag = 0.99;
            BlockPos bpos = BlockPos.containing(pos);
            if (mc.level.getFluidState(bpos).is(FluidTags.WATER)) {
                drag = isThrowable ? 0.80 : 0.60;
            }

            if (isThrowable) {
                vel = new Vec3(vel.x * drag, (vel.y - gravity) * drag, vel.z * drag);
            } else {
                vel = new Vec3(vel.x * drag, (vel.y * drag) - 0.05, vel.z * drag);
            }
            path.add(pos);
        }
        return new TrajectoryResult(path, pos, Direction.UP, null, 140.0f);
    }

    private Entity raycastEntity(Minecraft mc, Vec3 start, Vec3 end, Entity ignoreEntity) {
        Entity closest = null;
        double closestDist = Double.MAX_VALUE;
        AABB range = new AABB(start, end).inflate(1.0);

        for (Entity candidate : mc.level.getEntities(ignoreEntity, range)) {
            if (candidate.isAlive() && !candidate.isSpectator() && (candidate instanceof LivingEntity) && !EntityUtil.isNakedInvisible(candidate)) {
                Optional<Vec3> hit = candidate.getBoundingBox().inflate(0.3).clip(start, end);
                if (hit.isPresent()) {
                    double dist = start.distanceToSqr(hit.get());
                    if (dist < closestDist) {
                        closestDist = dist;
                        closest = candidate;
                    }
                }
            }
        }
        return closest;
    }

    private void renderLandingCircle(VertexConsumer quadBuf, VertexConsumer glowBuf, Vec3 center, Vec3 camPos,
                                     Direction side, int cr, int cg, int cb, TrajectoryLines lines) {
        if (side == null) side = Direction.UP;

        Vec3 normOffset = new Vec3(side.getStepX() * 0.012, side.getStepY() * 0.012, side.getStepZ() * 0.012);
        Vec3 drawPos = center.add(normOffset);

        float cx = (float) (drawPos.x - camPos.x);
        float cy = (float) (drawPos.y - camPos.y);
        float cz = (float) (drawPos.z - camPos.z);

        Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        Vector3f u;
        if (Math.abs(normal.y) > 0.9f) {
            u = new Vector3f(1.0f, 0.0f, 0.0f);
        } else {
            u = new Vector3f(0.0f, 1.0f, 0.0f).cross(normal).normalize();
        }
        Vector3f v = new Vector3f(normal).cross(u).normalize();

        float baseR = (float) circleRadius.get();
        long now = System.currentTimeMillis();
        float pulse = (float) Math.sin(now * 0.005) * 0.02f;
        float R = baseR * (1.0f + pulse);

        int segments = 40;
        float[] cos = new float[segments + 1];
        float[] sin = new float[segments + 1];
        for (int i = 0; i <= segments; i++) {
            double angle = 2.0 * Math.PI * i / segments;
            cos[i] = (float) Math.cos(angle);
            sin[i] = (float) Math.sin(angle);
        }

        int fillCenterA = 75;
        int fillEdgeA = 40;
        for (int i = 0; i < segments; i++) {
            Vector3f p1 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * R)).add(new Vector3f(v).mul(sin[i] * R));
            Vector3f p2 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * R)).add(new Vector3f(v).mul(sin[i + 1] * R));

            quadBuf.addVertex(cx, cy, cz).setColor(cr, cg, cb, fillCenterA);
            quadBuf.addVertex(p1.x, p1.y, p1.z).setColor(cr, cg, cb, fillEdgeA);
            quadBuf.addVertex(p2.x, p2.y, p2.z).setColor(cr, cg, cb, fillEdgeA);
            quadBuf.addVertex(cx, cy, cz).setColor(cr, cg, cb, fillCenterA);

            quadBuf.addVertex(cx, cy, cz).setColor(cr, cg, cb, fillCenterA);
            quadBuf.addVertex(p2.x, p2.y, p2.z).setColor(cr, cg, cb, fillEdgeA);
            quadBuf.addVertex(p1.x, p1.y, p1.z).setColor(cr, cg, cb, fillEdgeA);
            quadBuf.addVertex(cx, cy, cz).setColor(cr, cg, cb, fillCenterA);
        }

        float rIn = R * 0.94f;
        float rOut = R * 1.04f;
        int ringA = 255;
        for (int i = 0; i < segments; i++) {
            Vector3f p11 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * rIn)).add(new Vector3f(v).mul(sin[i] * rIn));
            Vector3f p12 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * rIn)).add(new Vector3f(v).mul(sin[i + 1] * rIn));
            Vector3f p22 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * rOut)).add(new Vector3f(v).mul(sin[i + 1] * rOut));
            Vector3f p21 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * rOut)).add(new Vector3f(v).mul(sin[i] * rOut));

            drawQuadDoubleSided(quadBuf, p11.x, p11.y, p11.z, p12.x, p12.y, p12.z, p22.x, p22.y, p22.z, p21.x, p21.y, p21.z, cr, cg, cb, ringA);
        }

        if (glowBuf != null) {
            float gIn = R * 0.85f;
            float gOut = R * 1.15f;
            int gMidA = 150;
            for (int i = 0; i < segments; i++) {
                Vector3f piIn = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * gIn)).add(new Vector3f(v).mul(sin[i] * gIn));
                Vector3f piMid = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * R)).add(new Vector3f(v).mul(sin[i] * R));
                Vector3f piOut = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * gOut)).add(new Vector3f(v).mul(sin[i] * gOut));

                Vector3f pjIn = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * gIn)).add(new Vector3f(v).mul(sin[i + 1] * gIn));
                Vector3f pjMid = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * R)).add(new Vector3f(v).mul(sin[i + 1] * R));
                Vector3f pjOut = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * gOut)).add(new Vector3f(v).mul(sin[i + 1] * gOut));

                glowBuf.addVertex(piIn.x, piIn.y, piIn.z).setColor(cr, cg, cb, 0);
                glowBuf.addVertex(pjIn.x, pjIn.y, pjIn.z).setColor(cr, cg, cb, 0);
                glowBuf.addVertex(pjMid.x, pjMid.y, pjMid.z).setColor(cr, cg, cb, gMidA);
                glowBuf.addVertex(piMid.x, piMid.y, piMid.z).setColor(cr, cg, cb, gMidA);

                glowBuf.addVertex(piMid.x, piMid.y, piMid.z).setColor(cr, cg, cb, gMidA);
                glowBuf.addVertex(pjMid.x, pjMid.y, pjMid.z).setColor(cr, cg, cb, gMidA);
                glowBuf.addVertex(pjOut.x, pjOut.y, pjOut.z).setColor(cr, cg, cb, 0);
                glowBuf.addVertex(piOut.x, piOut.y, piOut.z).setColor(cr, cg, cb, 0);
            }
        }

        float dotR = R * 0.11f;
        int dotWr = Math.min(255, cr + 45);
        int dotWg = Math.min(255, cg + 45);
        int dotWb = Math.min(255, cb + 45);
        for (int i = 0; i < segments; i++) {
            Vector3f p1 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * dotR)).add(new Vector3f(v).mul(sin[i] * dotR));
            Vector3f p2 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * dotR)).add(new Vector3f(v).mul(sin[i + 1] * dotR));

            quadBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(p1.x, p1.y, p1.z).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(p2.x, p2.y, p2.z).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 255);

            quadBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(p2.x, p2.y, p2.z).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(p1.x, p1.y, p1.z).setColor(dotWr, dotWg, dotWb, 255);
            quadBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 255);
        }

        if (glowBuf != null) {
            float dotGlowR = R * 0.28f;
            for (int i = 0; i < segments; i++) {
                Vector3f p1 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i] * dotGlowR)).add(new Vector3f(v).mul(sin[i] * dotGlowR));
                Vector3f p2 = new Vector3f(cx, cy, cz).add(new Vector3f(u).mul(cos[i + 1] * dotGlowR)).add(new Vector3f(v).mul(sin[i + 1] * dotGlowR));

                glowBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 210);
                glowBuf.addVertex(p1.x, p1.y, p1.z).setColor(cr, cg, cb, 0);
                glowBuf.addVertex(p2.x, p2.y, p2.z).setColor(cr, cg, cb, 0);
                glowBuf.addVertex(cx, cy, cz).setColor(dotWr, dotWg, dotWb, 210);
            }
        }

        if (verticalRay.isEnabled()) {
            Vec3 tip = drawPos.add(side.getStepX() * rayHeight.get(), side.getStepY() * rayHeight.get(),
                    side.getStepZ() * rayHeight.get());
            lines.impactRay(drawPos, tip, (cr << 16) | (cg << 8) | cb);
        }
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

    private int resolvePotionImpactColor(ItemStack stack, int fallbackCol) {
        if (potionEffectColor.isEnabled() && stack != null && !stack.isEmpty()) {
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null) {
                int c = contents.getColor();
                if ((c & 0x00FFFFFF) != 0) {
                    return 0xFF000000 | (c & 0xFFFFFF);
                }
            }
        }
        return fallbackCol;
    }

    private static boolean isAreaPotion(Item item) {
        return item == Items.SPLASH_POTION || item == Items.LINGERING_POTION;
    }

    private void renderPotionZones(Minecraft mc, List<PotionZone> zones, Vec3 camPos, int fallbackCol) {
        if (potionAllocator == null) {
            potionAllocator = new ByteBufferBuilder(16 * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }
        try {
            BufferBuilder mesh = new BufferBuilder(potionAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (PotionZone zone : zones) {
                Vec3 impact = zone.impactPoint;
                boolean lingering = zone.stack.getItem() == Items.LINGERING_POTION;
                double groundY = findPotionFloorY(mc, impact);
                float dy = (float) Math.abs(impact.y - groundY);
                float maxR = lingering ? 3.0f : 4.0f;
                if (dy > (lingering ? 1.8f : 2.2f)) continue;

                float effectiveR = lingering
                        ? maxR
                        : Math.max(0.45f, (float) Math.sqrt(Math.max(0.0, 16.0 - dy * dy)));

                boolean inside = isPlayerReceivingPotion(mc.player, impact, lingering);

                int potCol = fallbackCol;
                if (potionEffectColor.isEnabled()) {
                    PotionContents contents = zone.stack.get(DataComponents.POTION_CONTENTS);
                    if (contents != null) {
                        int c = contents.getColor();
                        if ((c & 0x00FFFFFF) != 0) {
                            potCol = 0xFF000000 | (c & 0xFFFFFF);
                        }
                    }
                }

                int drawCol = inside ? ColorUtil.interpolate(potCol, 0xFF22C55E, 0.72f) : potCol;
                float uOffset = inside ? 0.0f : 4.0f;
                float alpha = inside ? 0.94f : 0.78f;

                float uv = 1.04f;
                float halfQuad = (effectiveR / 0.90f) * uv;
                float cx = (float) (impact.x - camPos.x);
                float cy = (float) (groundY - camPos.y);
                float cz = (float) (impact.z - camPos.z);

                int cr = (drawCol >> 16) & 0xFF;
                int cg = (drawCol >> 8) & 0xFF;
                int cb = drawCol & 0xFF;
                int ca = Math.round(alpha * 255.0f);

                mesh.addVertex(cx - halfQuad, cy, cz - halfQuad).setUv(uOffset - uv, -uv).setColor(cr, cg, cb, ca);
                mesh.addVertex(cx + halfQuad, cy, cz - halfQuad).setUv(uOffset + uv, -uv).setColor(cr, cg, cb, ca);
                mesh.addVertex(cx + halfQuad, cy, cz + halfQuad).setUv(uOffset + uv, uv).setColor(cr, cg, cb, ca);
                mesh.addVertex(cx - halfQuad, cy, cz + halfQuad).setUv(uOffset - uv, uv).setColor(cr, cg, cb, ca);
            }
            var built = mesh.build();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.REACH_CIRCLE, built, "egg potion radius");
            }
        } finally {
            potionAllocator.discard();
        }
    }

    private static double findPotionFloorY(Minecraft mc, Vec3 impact) {
        Vec3 start = new Vec3(impact.x, impact.y + 0.15, impact.z);
        BlockHitResult hit = mc.level.clip(new ClipContext(
                start, new Vec3(impact.x, impact.y - 2.3, impact.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y + 0.025;
        }
        return impact.y + 0.025;
    }

    private static boolean isPlayerReceivingPotion(LivingEntity player, Vec3 impact, boolean lingering) {
        if (lingering) {
            double dx = player.getX() - impact.x;
            double dz = player.getZ() - impact.z;
            double dy = Math.abs(player.getY() - impact.y);
            double r = 3.0 + player.getBbWidth() * 0.5;
            return dx * dx + dz * dz <= r * r && dy <= 1.8;
        }
        AABB impactBox = new AABB(impact, impact).inflate(4.0, 2.0, 4.0);
        return player.getBoundingBox().intersects(impactBox) && player.position().distanceToSqr(impact) < 16.0;
    }

    private record PotionZone(Vec3 impactPoint, ItemStack stack) {}

    private static class TrajectoryResult {
        final List<Vec3> path;
        final Vec3 impactPoint;
        final Direction impactSide;
        final Entity hitEntity;
        final float impactTicks;

        TrajectoryResult(List<Vec3> path, Vec3 impactPoint, Direction impactSide, Entity hitEntity, float impactTicks) {
            this.path = path;
            this.impactPoint = impactPoint;
            this.impactSide = impactSide != null ? impactSide : Direction.UP;
            this.hitEntity = hitEntity;
            this.impactTicks = impactTicks;
        }
    }
}
