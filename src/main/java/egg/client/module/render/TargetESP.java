package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.DischargeEffect;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.render.world.BracketsTargetRenderer;
import egg.client.render.world.ChainsTargetRenderer;
import egg.client.render.world.IronDustTargetRenderer;
import egg.client.render.world.FocusTargetRenderer;
import egg.client.render.world.StarsTargetRenderer;
import egg.client.render.world.SwiftsTargetRenderer;
import egg.client.render.world.LightningTargetRenderer;
import egg.client.module.ModuleManager;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TargetESP extends Module {
    private static TargetESP instance;

    private static final Identifier BLOOM_TEXTURE = Identifier.fromNamespaceAndPath("egg", "textures/target/bloom.png");

    private static final int ORBIT_FLAKES = 16;
    private static final int ORBIT_CRYSTALS = 5;
    private static final float GRAVITY = 2.6F;
    private static final float DRAG = 1.4F;
    private static final float TERMINAL_FALL = 1.15F;
    private static final float GROUND_LIFE = 0.8F;
    private static final float FREE_LIFE = 1.1F;

    private static final String BRACKETS = "Скобы";
    private static final String IRON_DUST = "Железная пыль";
    private static final String FOCUS = "Фокус";
    private static final String STARS = "Звёзды";
    private static final String CHAINS = "Цепи";
    private static final String SWIFTS = "Стрижи";
    private final ModeSetting mode = new ModeSetting("Стиль", "Разряд", "Стиль Target ESP",
            "Разряд", "Молнии", "Снежинки", "Души", "Ромб", "Кубы", BRACKETS, IRON_DUST, FOCUS, STARS, CHAINS, SWIFTS) {
        @Override
        public void set(String value) {
            super.set(("Шёлк".equals(value) || "Прибой".equals(value)) ? BRACKETS : "Муар".equals(value) ? FOCUS : value);
        }
    };
    private final BracketsTargetRenderer bracketsRenderer = new BracketsTargetRenderer();
    private final IronDustTargetRenderer ironDustRenderer = new IronDustTargetRenderer();
    private final FocusTargetRenderer focusRenderer = new FocusTargetRenderer();
    private final StarsTargetRenderer starsRenderer = new StarsTargetRenderer();
    private final ChainsTargetRenderer chainsRenderer = new ChainsTargetRenderer();
    private final LightningTargetRenderer lightning = new LightningTargetRenderer();
    private final SwiftsTargetRenderer swiftsRenderer = new SwiftsTargetRenderer();
    private final ModeSetting swiftPalette = new ModeSetting("Оперение", "Полярное сияние", "Цвет крыльев и шлейфа",
            "Полярное сияние", "Закат", "Тема");

    private final ModeSetting starsColorMode = new ModeSetting("Цвет звёзд", "Оригинал", "Палитра полутоновых звёзд",
            "Оригинал", "Тема", "Кастом");
    private final ColorSetting starsColor = new ColorSetting("Свой цвет звёзд", 0xFFFF2B6F, "Пользовательский цвет звёзд");

    private final ModeSetting chainsColorMode = new ModeSetting("Цвет цепей", "Сталь", "Палитра 3D-цепей вокруг цели",
            "Сталь", "Тема", "Золото", "Кастом");
    private final ColorSetting chainsColor = new ColorSetting("Свой цвет цепей", 0xFF7CE8FF, "Пользовательский цвет цепей");

    private final SliderSetting rhombusHeight = new SliderSetting("Высота ромба", 0.0, -0.8, 1.5, 0.05, "Смещение ромба по высоте");
    private final SliderSetting rhombusSize = new SliderSetting("Размер ромба", 1.25, 0.3, 2.5, 0.05, "Размер ромба");

    private final ModeSetting dischargeColorMode = new ModeSetting("Режим цвета", "Переливание", "Режим окраски цели",
            "Переливание", "Статичный", "Тема");
    private final ColorSetting dischargeColor1 = new ColorSetting("Цвет 1", 0xFF3888FF, "Первый цвет переливания (циановый)");
    private final ColorSetting dischargeColor2 = new ColorSetting("Цвет 2", 0xFFBF55EC, "Второй цвет переливания (фиолетовый)");
    private final ColorSetting dischargeColorStatic = new ColorSetting("Статичный цвет", 0xFF3888FF, "Статичный цвет разряда");
    private final SliderSetting dischargeSpeed = new SliderSetting("Скорость разряда", 2.2, 0.5, 6.0, 0.1, "Частота электрических импульсов");

    private final SliderSetting radius = new SliderSetting("Радиус", 0.95, 0.4, 2.5, 0.05, "Радиус охвата цели");
    private final SliderSetting speed = new SliderSetting("Скорость", 1.8, 0.5, 8.0, 0.1, "Скорость движения частиц");
    private final SliderSetting particleSize = new SliderSetting("Размер частиц", 1.1, 0.3, 2.5, 0.05, "Масштаб частиц");
    private final SliderSetting tailLength = new SliderSetting("Длина хвоста", 16.0, 4.0, 30.0, 1.0, "Длина следа частиц (режим Души)");
    private final BooleanSetting coreGlow = new BooleanSetting("Ядро свечения", true, "Яркое белое ядро частиц");
    private final BooleanSetting hurtColor = new BooleanSetting("Окрас при уроне", true, "Окрашивание в красный цвет при ударе");
    private final SliderSetting maxDistance = new SliderSetting("Дистанция наводки", 30.0, 5.0, 64.0, 1.0, "Максимальная дистанция захвата цели");
    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", true, "Захватывать только игроков");
    private final SliderSetting retainTime = new SliderSetting("Удержание цели", 1.8, 0.2, 5.0, 0.1, "Сколько секунд цель держится при отводе прицела");
    private final BooleanSetting focusSystem = new BooleanSetting("Фокус система", true, "Не переключать цель при случайном сдвиге прицела");

    private LivingEntity target;
    private LivingEntity attachedTarget;
    private float targetRetainTimer = 0.0f;
    private int newTargetHoverTicks = 0;
    private float animProgress = 0.0f;
    private Vec3 lastTargetPos = null;
    private float lastTargetWidth = .6f;
    private double lastTargetHeight = 1.8;

    private final List<SnowflakeParticle> snowflakeParticles = new ArrayList<>();
    private final Random random = new Random();
    private long lastFrameTime = 0L;
    private double ghostsTime;
    private long ghostsLastNanos = 0L;
    private float snowSimTime = 0.0f;

    private int lastTargetHurtTime = 0;
    private int trackedTargetId = -1;
    private final DischargeEffect dischargeEffect = new DischargeEffect();

    private final ByteBufferBuilder allocBloom = createReusableAllocator(32768);
    private final ByteBufferBuilder allocSharp = createReusableAllocator(32768);

    private static ByteBufferBuilder createReusableAllocator(int size) {
        return new ByteBufferBuilder(size) {
            @Override
            public void close() {
                this.discard();
            }
        };
    }

    public TargetESP() {
        super("Target ESP", "Отображает визуальный указатель вокруг выбранной цели", Category.ESP);
        instance = this;

        rhombusHeight.setVisible(() -> "Ромб".equals(mode.get()));
        rhombusSize.setVisible(() -> "Ромб".equals(mode.get()));
        tailLength.setVisible(() -> "Души".equals(mode.get()));
        coreGlow.setVisible(() -> "Души".equals(mode.get()));
        radius.setVisible(() -> !mode.is("Ромб") && !mode.is(IRON_DUST) && !mode.is(FOCUS));
        speed.setVisible(() -> !mode.is("Разряд") && radius.isVisible());
        hurtColor.setVisible(() -> !mode.is(IRON_DUST) && !mode.is(FOCUS));
        particleSize.setVisible(() -> "Снежинки".equals(mode.get()) || "Души".equals(mode.get()) || "Кубы".equals(mode.get()) || mode.is(STARS) || mode.is(CHAINS));
        starsColorMode.setVisible(() -> mode.is(STARS));
        swiftPalette.setVisible(() -> mode.is(SWIFTS));
        starsColor.setVisible(() -> mode.is(STARS) && starsColorMode.is("Кастом"));
        chainsColorMode.setVisible(() -> mode.is(CHAINS));
        chainsColor.setVisible(() -> mode.is(CHAINS) && chainsColorMode.is("Кастом"));

        dischargeColorMode.setVisible(() -> "Разряд".equals(mode.get()));
        dischargeColor1.setVisible(() -> "Разряд".equals(mode.get()) && "Переливание".equals(dischargeColorMode.get()));
        dischargeColor2.setVisible(() -> "Разряд".equals(mode.get()) && "Переливание".equals(dischargeColorMode.get()));
        dischargeColorStatic.setVisible(() -> "Разряд".equals(mode.get()) && "Статичный".equals(dischargeColorMode.get()));
        dischargeSpeed.setVisible(() -> "Разряд".equals(mode.get()));

        addSettings(mode, rhombusHeight, rhombusSize, radius, speed, particleSize, tailLength, coreGlow,
                starsColorMode, starsColor,
                chainsColorMode, chainsColor, swiftPalette,
                dischargeColorMode, dischargeColor1, dischargeColor2, dischargeColorStatic, dischargeSpeed,
                hurtColor, maxDistance, onlyPlayers, retainTime, focusSystem);
    }

    public static TargetESP getInstance() {
        return instance;
    }

    public SliderSetting getRhombusHeight() {

        return this.rhombusHeight;

    }

    public SliderSetting getRhombusSize() {

        return this.rhombusSize;

    }

    public LivingEntity getTarget() {
        return this.target;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.target = null;
        this.attachedTarget = null;
        this.targetRetainTimer = 0.0f;
        this.newTargetHoverTicks = 0;
        this.dischargeEffect.reset();
        this.bracketsRenderer.clear();
        this.ironDustRenderer.clear();
        this.focusRenderer.clear();
        this.starsRenderer.clear();
        this.chainsRenderer.clear();
        this.swiftsRenderer.clear();
        this.animProgress = 0.0f;
        this.snowflakeParticles.clear();
        ghostsLastNanos = lastFrameTime = 0L;
        this.lastTargetHurtTime = 0;
        this.trackedTargetId = -1;
    }

    public void onTick() {
        if (!isEnabled()) {
            this.target = null;
            this.targetRetainTimer = 0.0f;
            this.newTargetHoverTicks = 0;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            this.target = null;
            this.targetRetainTimer = 0.0f;
            this.newTargetHoverTicks = 0;
            return;
        }

        LivingEntity hovered = findCrosshairTarget();

        if (this.target != null) {
            boolean targetValid = this.target.isAlive() && !this.target.isRemoved()
                    && !EntityUtil.isNakedInvisible(this.target)
                    && mc.player.distanceTo(this.target) <= (float) this.maxDistance.get();

            if (!targetValid) {
                this.target = hovered;
                this.targetRetainTimer = (hovered != null) ? (float) this.retainTime.get() : 0.0f;
                this.newTargetHoverTicks = 0;
            } else if (hovered == this.target) {
                this.targetRetainTimer = (float) this.retainTime.get();
                this.newTargetHoverTicks = 0;
            } else if (hovered != null && hovered != this.target) {
                if (!this.focusSystem.get()) {
                    this.target = hovered;
                    this.targetRetainTimer = (float) this.retainTime.get();
                    this.newTargetHoverTicks = 0;
                } else {
                    this.newTargetHoverTicks++;
                    if (this.newTargetHoverTicks >= 6 || this.targetRetainTimer <= 0.0f) {
                        this.target = hovered;
                        this.targetRetainTimer = (float) this.retainTime.get();
                        this.newTargetHoverTicks = 0;
                    }
                }
            } else {
                this.newTargetHoverTicks = 0;
                if (this.targetRetainTimer > 0.0f) {
                    this.targetRetainTimer -= 0.05f;
                }
                if (this.targetRetainTimer <= 0.0f) {
                    this.target = null;
                }
            }
        } else {
            if (hovered != null) {
                this.target = hovered;
                this.targetRetainTimer = (float) this.retainTime.get();
                this.newTargetHoverTicks = 0;
            }
        }

        if (this.target != null) {
            this.lastTargetPos = this.target.position();
            this.lastTargetWidth = this.target.getBbWidth();
            this.lastTargetHeight = this.target.getBbHeight();
            this.animProgress = Math.min(1.0f, this.animProgress + 0.12f);
        } else {
            this.animProgress = Math.max(0.0f, this.animProgress - 0.04f);
        }
    }

    private LivingEntity findCrosshairTarget() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;

        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living) {
            if (isValidTarget(living)) {
                return living;
            }
        }

        Vec3 eyePos = mc.player.getEyePosition();
        Vec3 lookVec = mc.player.getViewVector(1.0f);
        double reach = this.maxDistance.get();
        Vec3 endPos = eyePos.add(lookVec.scale(reach));

        BlockHitResult blockHit = mc.level.clip(new ClipContext(
                eyePos, endPos, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        double maxRayDistSq = reach * reach;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxRayDistSq = eyePos.distanceToSqr(blockHit.getLocation());
            endPos = blockHit.getLocation();
        }

        AABB searchBox = mc.player.getBoundingBox().expandTowards(lookVec.scale(reach)).inflate(1.0);
        LivingEntity closest = null;
        double closestDistSq = maxRayDistSq;

        for (Entity entity : mc.level.getEntities(mc.player, searchBox)) {
            if (entity instanceof LivingEntity living && isValidTarget(living)) {
                AABB box = living.getBoundingBox().inflate(0.35);
                var opt = box.clip(eyePos, endPos);
                if (opt.isPresent()) {
                    double distSq = eyePos.distanceToSqr(opt.get());
                    if (distSq < closestDistSq) {
                        closestDistSq = distSq;
                        closest = living;
                    }
                }
            }
        }

        return closest;
    }

    private boolean isValidTarget(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == null || entity == mc.player || !entity.isAlive() || EntityUtil.isNakedInvisible(entity)) {
            return false;
        }
        if (this.onlyPlayers.get() && !(entity instanceof Player)) {
            return false;
        }
        if (!mc.player.hasLineOfSight(entity)) {
            return false;
        }
        double distLimit = this.maxDistance.get();
        return mc.player.getEyePosition().distanceToSqr(entity.position()) <= distLimit * distLimit;
    }

    private void updateSnow(float tickDelta, float spd, float baseR) {
        long nowNanos = System.nanoTime();
        float dt = lastFrameTime == 0L ? 0.016F : Mth.clamp((nowNanos - lastFrameTime) / 1.0E9F, 0.001F, 0.05F);
        lastFrameTime = nowNanos;
        snowSimTime += dt;

        LivingEntity currentTarget = (this.target != null && this.target.isAlive()) ? this.target : null;
        if (currentTarget != this.attachedTarget) {
            if (this.attachedTarget != null) {
                releaseSnow();
            }
            this.attachedTarget = currentTarget;
            if (currentTarget != null) {
                spawnSnowOrbit();
            }
        }

        Vec3 center = null;
        float height = 1.8F;
        float width = 0.6F;
        if (this.attachedTarget != null) {
            center = new Vec3(
                    Mth.lerp(tickDelta, this.attachedTarget.xOld, this.attachedTarget.getX()),
                    Mth.lerp(tickDelta, this.attachedTarget.yOld, this.attachedTarget.getY()),
                    Mth.lerp(tickDelta, this.attachedTarget.zOld, this.attachedTarget.getZ())
            );
            height = this.attachedTarget.getBbHeight();
            width = this.attachedTarget.getBbWidth();
        }

        for (int i = this.snowflakeParticles.size() - 1; i >= 0; i--) {
            SnowflakeParticle p = this.snowflakeParticles.get(i);
            if (p.orbiting && center != null) {
                orbitSnow(p, center, height, width, dt, spd, baseR);
            } else {
                p.orbiting = false;
                fallSnow(p, dt);
            }
            if (p.dead) {
                this.snowflakeParticles.remove(i);
            }
        }

    }

    private void spawnSnowOrbit() {
        this.snowflakeParticles.removeIf(p -> p.orbiting);
        Random rnd = this.random;
        int total = ORBIT_FLAKES + ORBIT_CRYSTALS;
        for (int i = 0; i < total; i++) {
            SnowflakeParticle p = new SnowflakeParticle();
            p.flower = (i >= ORBIT_FLAKES);
            p.orbiting = true;
            p.angle = i * 2.399963f;
            p.level = (i * .381966f + .1f) % 1f;
            p.angularSpeed = (p.flower ? .58f : .76f) + .18f*rnd.nextFloat();
            p.sink = 0.07F + rnd.nextFloat() * 0.06F;
            p.radiusScale = p.flower ? 1.25F + rnd.nextFloat() * 0.15F : 0.95F + rnd.nextFloat() * 0.3F;
            p.phase = rnd.nextFloat() * Mth.TWO_PI;
            p.size = p.flower ? .225f + rnd.nextFloat()*.06f : .09f + rnd.nextFloat()*.055f;
            p.spinA = rnd.nextFloat() * 360.0F;
            p.spinB = rnd.nextFloat() * 360.0F;
            p.spinSpeedA = (rnd.nextFloat() - 0.5F) * (p.flower ? 90.0F : 155.0F);
            p.spinSpeedB = (rnd.nextFloat() - 0.5F) * (p.flower ? 60.0F : 115.0F);
            p.tint = rnd.nextFloat();
            p.alpha = 0.0F;
            this.snowflakeParticles.add(p);
        }
    }

    private void orbitSnow(SnowflakeParticle p, Vec3 center, float height, float width, float dt, float spd, float baseR) {
        p.angle += p.angularSpeed * dt * spd;
        p.level -= p.sink * dt * spd;
        p.fade = 1.0F;
        if (p.level < 0.0F) {
            p.level += 1.0F;
            p.alpha = 0.0F;
        }
        p.alpha = Math.min(1.0F, p.alpha + dt * 2.2F);
        float edge = Math.min(1.0F, Math.min(p.level / 0.08F, (1.0F - p.level) / 0.08F));
        p.fade = Mth.clamp(edge, 0.0F, 1.0F);
        double radius = Math.max(.61f, width*.91f) * baseR * p.radiusScale * (1.0F + 0.1F * Mth.sin(snowSimTime * 1.7F + p.phase));
        double prevX = p.x;
        double prevY = p.y;
        double prevZ = p.z;
        p.x = center.x + Math.cos(p.angle) * radius;
        p.z = center.z + Math.sin(p.angle) * radius;
        p.y = center.y + (.14f + p.level * .84f) * height + Mth.sin(snowSimTime * 2.3F + p.phase) * 0.05;
        if (p.placed) {
            p.vx = (p.x - prevX) / Math.max(0.001f, dt);
            p.vy = (p.y - prevY) / Math.max(0.001f, dt);
            p.vz = (p.z - prevZ) / Math.max(0.001f, dt);
        }
        p.placed = true;
        p.spinA += p.spinSpeedA * dt;
        p.spinB += p.spinSpeedB * dt;
    }

    private void fallSnow(SnowflakeParticle p, float dt) {
        p.age += dt;
        if (p.grounded) {
            p.groundTime += dt;
            p.fade = 1.0F - Mth.clamp((p.groundTime - GROUND_LIFE) / 0.8F, 0.0F, 1.0F);
            if (p.fade <= 0.0F) p.dead = true;
            return;
        }
        float drag = (float) Math.exp(-DRAG * dt);
        p.vx *= drag;
        p.vz *= drag;
        p.vy = Math.max(-TERMINAL_FALL, p.vy * drag - GRAVITY * dt);
        double sway = Mth.sin(snowSimTime * 3.1F + p.phase) * 0.55;
        p.x += (p.vx + Math.cos(p.phase) * sway) * dt;
        p.y += p.vy * dt;
        p.z += (p.vz + Math.sin(p.phase) * sway) * dt;
        p.spinA += p.spinSpeedA * dt;
        p.spinB += p.spinSpeedB * dt;
        p.alpha = Math.min(1.0F, p.alpha + dt * 3.0F);
        if (p.y <= p.groundY) {
            p.y = p.groundY;
            p.grounded = true;
            p.spinB = 0.0F;
        }
        p.fade = 1.0F - Mth.clamp((p.age - FREE_LIFE) / 0.6F, 0.0F, 1.0F);
        if (p.fade <= 0.0F) p.dead = true;
    }

    private void releaseSnow() {

        for (SnowflakeParticle p : this.snowflakeParticles) {
            if (!p.orbiting) {
                p.fade *= 0.35F;
                p.age = Math.max(p.age, FREE_LIFE * 0.8F);
            }
        }

        double sumX = 0.0;
        double sumZ = 0.0;
        double minY = Double.MAX_VALUE;
        int count = 0;
        for (SnowflakeParticle p : this.snowflakeParticles) {
            if (!p.orbiting) continue;
            sumX += p.x;
            sumZ += p.z;
            minY = Math.min(minY, p.y);
            count++;
        }
        if (count == 0) return;
        double ground = findGround(sumX / count, minY + 0.5, sumZ / count);
        Random rnd = this.random;
        for (SnowflakeParticle p : this.snowflakeParticles) {
            if (!p.orbiting) continue;
            p.orbiting = false;
            p.vx = p.vx * 0.45 + (rnd.nextDouble() - 0.5) * 0.4;
            p.vz = p.vz * 0.45 + (rnd.nextDouble() - 0.5) * 0.4;
            p.vy = 0.18 + rnd.nextDouble() * 0.35;
            p.groundY = ground;
            p.age = 0.0F;
            p.alpha = Math.max(p.alpha * p.fade, 0.4F);
            p.fade = 1.0F;
        }
    }

    private double findGround(double gx, double fromY, double gz) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return fromY - 1.0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int startY = Mth.floor(fromY);
        for (int by = startY; by > startY - 10; by--) {
            pos.set(Mth.floor(gx), by, Mth.floor(gz));
            BlockState state = mc.level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(mc.level, pos);
            if (!shape.isEmpty()) {
                double top = by + shape.max(Direction.Axis.Y);
                if (top <= fromY + 0.05) return top + 0.015;
            }
        }
        return fromY - 1.0;
    }

    private void renderOrbits(Camera camera, float delta, LivingEntity entity, Vec3 eye, String style) {
        Vec3 pos = entity == null ? lastTargetPos : entity.getPosition(delta);
        if (pos == null) return;
        float height = entity == null ? (float)lastTargetHeight : entity.getBbHeight();
        long now = System.nanoTime();
        double dt = ghostsLastNanos == 0 ? 0 : Math.clamp((now - ghostsLastNanos) * 1e-9, 0, .08);
        ghostsLastNanos = now;
        ghostsTime += dt * ("Ромб".equals(style) ? 1f : speed.getValueFloat());
        float fade = animProgress * animProgress * (3 - 2 * animProgress);
        float hurt = entity == null || !hurtColor.get() ? 0f :
                Mth.sin(Mth.clamp((entity.hurtTime - delta) * .1f, 0f, 1f) * Mth.PI);
        int color = ColorUtil.lerp(Theme.getAccent(), 0xFFFF424A, hurt * .91f);
        float r = radius.getValueFloat() * (1f + .22f * (1f - fade) - .07f * hurt);
        float size = particleSize.getValueFloat() * (.65f + .35f * fade);
        float x = (float)(pos.x - eye.x), y = (float)(pos.y - eye.y) + height * .56f, z = (float)(pos.z - eye.z);
        orbitRight.set(1,0,0).rotate(camera.rotation());
        orbitUp.set(0,1,0).rotate(camera.rotation());
        orbitRight.cross(orbitUp, orbitNormal);
        if ("Молнии".equals(style)) {
            try (ByteBufferBuilder memory = allocSharp) {
                BufferBuilder mesh = new BufferBuilder(memory, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                lightning.draw(mesh, orbitRight, orbitUp, x, y, z, height, r, ghostsTime, hurt, color, fade);
                MeshData data = mesh.build();
                if (data != null) MeshDrawUtil.drawLabeled(Pipelines.TARGET_ARC, data, "egg lightning channels");
            }
            return;
        }
        try (ByteBufferBuilder glowMemory = allocBloom; ByteBufferBuilder shapeMemory = allocSharp) {
            BufferBuilder glow = new BufferBuilder(glowMemory, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            BufferBuilder shape = new BufferBuilder(shapeMemory, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            switch (style) {
                case "Кубы" -> drawCrystals(shape, glow, x,y,z,height,r,size,color,fade);
                case "Души" -> drawWisps(shape, glow, x,y,z,height,r,size,color,fade);
                case "Снежинки" -> drawFrost(shape, glow, eye, particleSize.getValueFloat(), color);
                case "Ромб" -> drawDiamond(shape, glow, x,y,z, (float)ghostsTime, hurt, fade, color);
            }
            MeshData solid = shape.build();
            if (solid != null) MeshDrawUtil.drawLabeledTextured(Pipelines.AURA_TEXTURE_DEPTH, solid, "egg orbit facets", BLOOM_TEXTURE);
            MeshData light = glow.build();
            if (light != null) MeshDrawUtil.drawLabeledTextured(Pipelines.AURA_BLOOM_DEPTH, light, "egg orbit light", BLOOM_TEXTURE);
        }
    }

    private final Vector3f orbitRight = new Vector3f(), orbitUp = new Vector3f(), orbitNormal = new Vector3f();
    private final Vector3f[] corners = java.util.stream.IntStream.range(0, 8).mapToObj(i -> new Vector3f()).toArray(Vector3f[]::new);
    private static final int[][] FACES = {{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};

    // Sample the white centre of the falloff texture for solid geometry in the same batch.
    private static void point(BufferBuilder b, Vector3f v, int col) {
        b.addVertex(v.x,v.y,v.z).setUv(.5f,.5f).setColor(col);
    }

    private static void strip(BufferBuilder b, Vector3f p, Vector3f q, Vector3f n0, Vector3f n1,
                              float w0, float w1, int c0, int c1) {
        b.addVertex(p.x-n0.x*w0,p.y-n0.y*w0,p.z-n0.z*w0).setUv(.5f,.5f).setColor(c0);
        b.addVertex(p.x+n0.x*w0,p.y+n0.y*w0,p.z+n0.z*w0).setUv(.5f,.5f).setColor(c0);
        b.addVertex(q.x+n1.x*w1,q.y+n1.y*w1,q.z+n1.z*w1).setUv(.5f,.5f).setColor(c1);
        b.addVertex(q.x-n1.x*w1,q.y-n1.y*w1,q.z-n1.z*w1).setUv(.5f,.5f).setColor(c1);
    }

    private void glowAt(BufferBuilder b, Vector3f p, float size, int color) {
        float s = size * .5f;
        float ax = (orbitRight.x+orbitUp.x)*s, ay = (orbitRight.y+orbitUp.y)*s, az = (orbitRight.z+orbitUp.z)*s;
        float bx = (orbitRight.x-orbitUp.x)*s, by = (orbitRight.y-orbitUp.y)*s, bz = (orbitRight.z-orbitUp.z)*s;
        b.addVertex(p.x-ax,p.y-ay,p.z-az).setUv(0,1).setColor(color);
        b.addVertex(p.x-bx,p.y-by,p.z-bz).setUv(0,0).setColor(color);
        b.addVertex(p.x+ax,p.y+ay,p.z+az).setUv(1,0).setColor(color);
        b.addVertex(p.x+bx,p.y+by,p.z+bz).setUv(1,1).setColor(color);
    }

    private void drawWisps(BufferBuilder shape, BufferBuilder glow, float x,float y,float z,float h,
                           float radius,float size,int color,float fade) {
        int length = (int)tailLength.get();
        int samples = Math.max(22, length*3);
        float span = length * .083f;
        int pearl = ColorUtil.lerp(color,0xFFFFFFFF,coreGlow.get() ? .86f : .26f);
        Vector3f p = new Vector3f(), prev = new Vector3f(), n = new Vector3f(), oldN = new Vector3f();
        Vector3f thread = new Vector3f(), lastThread = new Vector3f();
        for (int k = 0; k < 3; k++) {
            double phase = k * Math.TAU / 3;
            float lastWidth = 0;
            int lastColor = 0, lastInk = 0;
            for (int i=0; i<=samples; i++) {
                float u = i/(float)samples, tail = 1-u;
                double t = ghostsTime * 1.65 + phase - u * span;
                float a = (float)Math.cos(t), b = (float)Math.sin(t);
                float rise = (float)Math.sin(2*t + ghostsTime*.24);
                p.set(x+radius*a, y+h*.14f*rise, z+radius*b);
                n.set(-radius*b, h*.28f*(float)Math.cos(2*t + ghostsTime*.24), radius*a).cross(orbitNormal);
                if (n.lengthSquared() < .00001f) n.set(orbitUp);
                else n.normalize();
                if (i>0 && n.dot(oldN)<0) n.negate();
                float width = size * .038f * tail * (.66f + .34f * tail);
                float wave = (float)Math.sin(8*u-ghostsTime*2+phase);
                thread.set(p).fma(size*.083f*wave*(float)Math.sin(Math.PI*u),n);
                int ink = ColorUtil.withAlphaFloat(ColorUtil.lerp(color,pearl,tail*tail),fade*tail*.92f);
                int light = ColorUtil.withAlphaFloat(color,fade*tail*.58f);
                if (i>0) {
                    strip(shape,prev,p,oldN,n,lastWidth,width,lastInk,ink);
                    strip(glow,lastThread,thread,oldN,n,lastWidth*.24f,width*.24f,lastColor,light);
                }
                if (i==0) {
                    float pulse = size * (1f+.07f*(float)Math.sin(ghostsTime*2+phase));
                    glowAt(glow,p,.57f*pulse,ColorUtil.withAlphaFloat(color,fade*.56f));
                    glowAt(glow,p,.27f*pulse,ColorUtil.withAlphaFloat(color,fade*.9f));
                    glowAt(glow,p,.155f*pulse,ColorUtil.withAlphaFloat(pearl,fade));
                } else if (i%2==0) {
                    glowAt(glow,p,size*(.10f+.19f*tail),ColorUtil.withAlphaFloat(color,fade*tail*.18f));
                }
                prev.set(p); lastThread.set(thread); oldN.set(n);
                lastWidth=width; lastInk=ink; lastColor=light;
            }
        }
    }

    private void drawCrystals(BufferBuilder shape, BufferBuilder glow, float x,float y,float z,float h,
                              float radius,float size,int color,float fade) {
        Vector3f center = new Vector3f(), normal = new Vector3f();
        Quaternionf spin = new Quaternionf();
        int silver = ColorUtil.lerp(color,0xFFFFFFFF,.76f);
        for (int k=0; k<6; k++) {
            double phase = k * Math.TAU / 6;
            double t = ghostsTime * .89 + phase;
            float pulse = .5f + .5f*(float)Math.cos(ghostsTime*2-phase);
            float extent = size * ((k&1)==0 ? .086f : .06f) * (.93f+.13f*pulse);
            center.set(x+radius*(float)Math.cos(t), y+h*.132f*(float)Math.sin(2*t-ghostsTime*.34),
                    z+radius*(float)Math.sin(t));
            spin.rotationXYZ((float)(.65+.38*Math.sin(t)),(float)(ghostsTime*1.52+phase),(float)(.78+.26*Math.cos(t)));
            glowAt(glow,center,extent*5.8f,ColorUtil.withAlphaFloat(color,fade*(.26f+.17f*pulse)));
            for (int layer=0; layer<2; layer++) {
                float s = layer==0 ? extent : extent*.39f;
                if (layer==1) spin.rotateY((float)(-ghostsTime*2)).rotateX(.72f);
                for (int i=0; i<8; i++) {
                    corners[i].set((i&1)==0 ? -s:s,(i&2)==0 ? -s:s,(i&4)==0 ? -s:s).rotate(spin).add(center);
                }
                for (int j=0; j<6; j++) {
                    int[] f = FACES[j];
                    int face = layer==0 ? ColorUtil.lerp(color,0xFFFFFFFF,.055f*j) : ColorUtil.lerp(color,silver,.16f*j);
                    int ink = ColorUtil.withAlphaFloat(face,fade*(layer==0 ? .115f : .63f));
                    for (int index : f) point(shape,corners[index],ink);
                }
                if (layer!=0) continue;
                for (int i=0; i<8; i++) for (int bit=1; bit<=4; bit*=2) {
                    if ((i&bit)!=0) continue;
                    Vector3f from=corners[i], to=corners[i|bit];
                    normal.set(to).sub(from).cross(orbitNormal);
                    if (normal.lengthSquared()<1e-8f) continue;
                    normal.normalize();
                    float line = Math.max(.0023f,extent*.043f);
                    strip(shape,from,to,normal,normal,line,line,
                            ColorUtil.withAlphaFloat(silver,fade*.94f), ColorUtil.withAlphaFloat(color,fade*.74f));
                }
                glowAt(glow,corners[7],extent*1.32f,ColorUtil.withAlphaFloat(silver,fade*.85f));
            }
        }
    }


    public int getActiveDischargeColor(float offsetSec) {
        String cMode = dischargeColorMode.get();
        if ("Статичный".equals(cMode)) {
            return dischargeColorStatic.get();
        } else if ("Тема".equals(cMode)) {
            return Theme.getAccent();
        } else {

            float t = (float) ((System.currentTimeMillis() % 4000L) / 4000.0);
            float factor = 0.5f + 0.5f * (float) Math.sin((t * Math.PI * 2.0) + offsetSec);
            return ColorUtil.interpolate(dischargeColor1.get(), dischargeColor2.get(), factor);
        }
    }


    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;
        String curMode = this.mode.get();
        if (!"Снежинки".equals(curMode) && (attachedTarget != null || !snowflakeParticles.isEmpty())) {
            attachedTarget = null;
            snowflakeParticles.clear();
        }
        if (!BRACKETS.equals(curMode)) bracketsRenderer.clear();
        if (!IRON_DUST.equals(curMode)) ironDustRenderer.clear();
        if (!FOCUS.equals(curMode)) focusRenderer.clear();
        if (!STARS.equals(curMode)) starsRenderer.clear();
        if (!CHAINS.equals(curMode)) chainsRenderer.clear();
        if (SWIFTS.equals(curMode)) {
            int primary = switch (swiftPalette.get()) {
                case "Закат" -> 0xFFFFB64A;
                case "Тема" -> Theme.getAccent();
                default -> 0xFF42FFE0;
            };
            int secondary = switch (swiftPalette.get()) {
                case "Закат" -> 0xFFFF4875;
                case "Тема" -> ColorUtil.lerp(primary, 0xFFFFFFFF, 0.55f);
                default -> 0xFF8972FF;
            };
            swiftsRenderer.render(target, camera, tickDelta, radius.getValueFloat(), speed.getValueFloat(),
                    primary, secondary, hurtColor.get());
            return;
        }
        swiftsRenderer.clear();
        if (FOCUS.equals(curMode)) {
            focusRenderer.render(this.target, matrices, camera, tickDelta);
            return;
        }
        if (CHAINS.equals(curMode)) {
            int baseChainsColor = switch (chainsColorMode.get()) {
                case "Тема" -> Theme.getAccent();
                case "Золото" -> 0xFFFFCF54;
                case "Кастом" -> chainsColor.get();
                default -> 0xFFC8D3E6;
            };
            chainsRenderer.render(this.target, camPos, tickDelta,
                    radius.getValueFloat(), speed.getValueFloat(), particleSize.getValueFloat(),
                    baseChainsColor, hurtColor.get());
            return;
        }
        if (STARS.equals(curMode)) {
            int baseStarsColor = starsColorMode.is("Тема")
                    ? Theme.getAccent()
                    : (starsColorMode.is("Кастом") ? starsColor.get() : 0xFFFF2B6F);
            starsRenderer.render(this.target, camera, camPos, tickDelta,
                    radius.getValueFloat(), speed.getValueFloat(), particleSize.getValueFloat(),
                    baseStarsColor, hurtColor.get());
            return;
        }
        if (BRACKETS.equals(curMode)) {
            bracketsRenderer.render(this.target, camPos, tickDelta, radius.getValueFloat(), speed.getValueFloat(), hurtColor.get());
            return;
        }
        if (IRON_DUST.equals(curMode)) {
            ironDustRenderer.render(this.target, camera, camPos, tickDelta);
            return;
        }
        LivingEntity curTarget = (this.target != null && this.target.isAlive()) ? this.target : null;
        if ("Снежинки".equals(curMode)) {
            updateSnow(tickDelta, speed.getValueFloat(), radius.getValueFloat());
            if (!snowflakeParticles.isEmpty()) renderOrbits(camera, tickDelta, curTarget, camPos, curMode);
            return;
        }

        if ("Разряд".equals(curMode)) {
            if (curTarget != null || this.animProgress > 0.01f) {
                int col = getActiveDischargeColor(0.0f);
                this.dischargeEffect.render(matrices, camera, tickDelta, curTarget, col,
                        dischargeSpeed.getValueFloat(), radius.getValueFloat(), hurtColor.get());
            }
            return;
        }

        if (curTarget == null && this.lastTargetPos == null) {
            return;
        }
        if (this.animProgress <= 0.01f) {
            return;
        }

        if ("Молнии".equals(curMode) || "Души".equals(curMode) || "Кубы".equals(curMode) || "Ромб".equals(curMode)) {
            renderOrbits(camera, tickDelta, curTarget, camPos, curMode);
        }
    }

    // A ribbon in world space with its width perpendicular to the camera.
    private final Vector3f segmentNormal = new Vector3f();

    private void stroke(BufferBuilder buffer, Vector3f a, Vector3f b, float w0, float w1, int c0, int c1) {
        segmentNormal.set(b).sub(a).cross(orbitNormal);
        if (segmentNormal.lengthSquared() < 1e-10f) return;
        segmentNormal.normalize();
        strip(buffer,a,b,segmentNormal,segmentNormal,w0,w1,c0,c1);
    }

    private Vector3f polar(Vector3f out, Vector3f center, float angle, float radius) {
        return out.set(center).fma(radius*Mth.cos(angle),orbitRight).fma(radius*Mth.sin(angle),orbitUp);
    }

    private void drawDiamond(BufferBuilder shape, BufferBuilder light, float x, float y, float z,
                             float time, float hurt, float fade, int tint) {
        float dy = rhombusHeight.getValueFloat() + .022f*Mth.sin(time*2.1f);
        Vector3f center = new Vector3f(x,y+dy,z);
        // Place the entire billboard in front of the projected model bounds.
        // Scale its dimensions with depth to keep its apparent size stable.
        float depth = Math.abs(center.dot(orbitNormal));
        if (depth < .10f) return;
        float reach = (.5f*lastTargetWidth+.17f)*(Math.abs(orbitNormal.x)+Math.abs(orbitNormal.z))
                + (.56f*(float)lastTargetHeight+Math.abs(dy)+.09f)*Math.abs(orbitNormal.y) + .08f;
        float projection = Math.max(.085f,depth-reach)/depth;
        center.mul(projection);
        float size = projection*rhombusSize.getValueFloat()*.49f*(.65f+.35f*fade-.13f*hurt);
        float turn = Mth.PI*.25f + Mth.PI*(1-Mth.cos(time*1.14f)) + .24f*hurt;
        Vector3f axis = new Vector3f(), tangent = new Vector3f(), a = new Vector3f(), b = new Vector3f();
        Vector3f n = new Vector3f(), m = new Vector3f(), spark = new Vector3f();
        int pearl = ColorUtil.lerp(tint,0xFFFFFFFF,.87f);
        int glass = ColorUtil.withAlphaFloat(tint,.095f*fade);
        // Straight edges joined by quarter circles, with a continuous polished bevel.
        for(int i=0;i<4;i++){
            float angle = turn+i*Mth.HALF_PI;
            polar(axis,center,angle,size*.59f);
            polar(tangent,axis,angle+Mth.HALF_PI,size*.59f);
            n.set(orbitRight).mul(Mth.cos(angle)).fma(Mth.sin(angle),orbitUp);
            a.set(axis).mul(2).sub(tangent).fma(.11f*size,n);
            for(int j=0;j<=8;j++){
                float theta = angle + j*Mth.HALF_PI/8;
                m.set(orbitRight).mul(Mth.cos(theta)).fma(Mth.sin(theta),orbitUp);
                b.set(tangent).fma(.11f*size,m);
                float shine = .5f+.5f*Mth.cos(theta*2+time*2.7f);
                int rim = ColorUtil.withAlphaFloat(ColorUtil.lerp(tint,pearl,.18f+.82f*shine),fade);
                point(shape,center,glass); point(shape,a,glass); point(shape,b,glass); point(shape,center,glass);
                strip(shape,a,b,n,m,.052f*size,.052f*size,rim,rim);
                strip(light,a,b,n,m,.012f*size,.012f*size,
                        ColorUtil.withAlphaFloat(pearl,.8f*fade),ColorUtil.withAlphaFloat(pearl,.8f*fade));
                if(j==0){
                    float u=.5f+.5f*Mth.sin(time*2.3f+i*Mth.HALF_PI);
                    a.lerp(b,u,spark);
                    glowAt(light,spark,size*.45f,ColorUtil.withAlphaFloat(pearl,.68f*fade));
                    a.lerp(b,.13f,spark).fma(-.115f*size,n);
                    a.lerp(b,.87f,axis).fma(-.115f*size,n);
                    stroke(shape,spark,axis,size*.014f,0,rim,glass);
                }
                if(j==4) glowAt(light,b,size*.73f,ColorUtil.withAlphaFloat(tint,fade*.58f));
                a.set(b); n.set(m);
            }
        }
    }

    private void drawFrost(BufferBuilder shape, BufferBuilder light, Vec3 eye, float size, int tint) {
        Vector3f center = new Vector3f(), tip = new Vector3f(), joint = new Vector3f(), end = new Vector3f();
        Vector3f axis = new Vector3f(), across = new Vector3f(), vertical = new Vector3f();
        for (SnowflakeParticle flake : snowflakeParticles) {
            float alpha = flake.alpha*flake.fade;
            if (alpha < .01f) continue;
            center.set((float)(flake.x-eye.x),(float)(flake.y-eye.y),(float)(flake.z-eye.z));
            float dist = center.length();
            if (dist < .34f || dist > 70f) continue;
            alpha *= Math.min(1f,(dist-.34f)*1.6f);
            float r = flake.size*size*.5f;
            float twinkle = .5f+.5f*Mth.sin(snowSimTime*3.4f+flake.phase);
            int ice = ColorUtil.lerp(tint,0xFFF2FBFF,.39f+.48f*flake.tint);
            int core = ColorUtil.withAlphaFloat(ice,alpha);
            int outer = ColorUtil.withAlphaFloat(tint,alpha*.85f);
            glowAt(light,center,r*4.3f,ColorUtil.withAlphaFloat(tint,alpha*(.17f+.16f*twinkle)));
            glowAt(light,center,r*.99f,core);
            if (!flake.flower && (flake.tint < .43f || dist>13)) continue;
            float tilt = .75f*Mth.sin(flake.spinB*Mth.DEG_TO_RAD);
            vertical.set(orbitUp).mul(Mth.cos(tilt)).fma(Mth.sin(tilt),orbitNormal);
            float line = Math.max(.003f,Math.min(r*.14f, r*.047f+dist*.00044f));
            for (int j=0; j<6; j++) {
                float angle = flake.spinA*Mth.DEG_TO_RAD + j*Mth.PI/3;
                float c=Mth.cos(angle), s=Mth.sin(angle);
                axis.set(orbitRight).mul(c).fma(s,vertical);
                across.set(vertical).mul(c).fma(-s,orbitRight);
                tip.set(center).fma(r,axis);
                stroke(shape,center,tip,line,line*.48f,core,core);
                joint.set(center).fma(r*.54f,axis);
                for (int side=-1; side<=1; side+=2) {
                    end.set(joint).fma(r*.2f,axis).fma(side*r*.24f,across);
                    stroke(shape,joint,end,line*.83f,line*.25f,core,outer);
                }
                if (flake.flower) {
                    glowAt(light,tip,r*.42f,ColorUtil.withAlphaFloat(ice,alpha*(.4f+.56f*twinkle)));
                    joint.set(center).fma(r*.26f,axis);
                    for (int side=-1; side<=1; side+=2) {
                        end.set(joint).fma(r*.13f,axis).fma(side*r*.22f,across);
                        stroke(light,joint,end,line*.7f,line*.18f,core,core);
                    }
                }
            }
        }
    }

    private static final class SnowflakeParticle {
        double x, y, z;
        double vx, vy, vz;
        double groundY;
        float angle, level, angularSpeed, sink, radiusScale, phase;
        float size, spinA, spinB, spinSpeedA, spinSpeedB, tint;
        float alpha, fade = 1.0F, age, groundTime;
        boolean flower, orbiting, grounded, dead, placed;
    }

}
