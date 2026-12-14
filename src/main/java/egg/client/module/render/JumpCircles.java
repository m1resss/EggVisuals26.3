package egg.client.module.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.CausticUniforms;
import egg.client.render.shader.CausticUniformStorage;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.ui.theme.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class JumpCircles extends Module {
    private static JumpCircles instance;

    private static final String STYLE_CAUSTIC = "Каустика";
    private static final String STYLE_FROST = "Иней";
    private static final net.minecraft.resources.Identifier FROST_TEXTURE =
            net.minecraft.resources.Identifier.fromNamespaceAndPath("egg", "textures/world/frost_field.png");
    private static final String STYLE_PHASE = "Фаза";

    private final ModeSetting style = new ModeSetting("Стиль", STYLE_FROST, "Визуальный стиль круга при прыжке", STYLE_FROST, STYLE_PHASE, STYLE_CAUSTIC);
    private final SliderSetting maxRadius = new SliderSetting("Размер", 2.2, 1.0, 6.0, 0.1, "Максимальный радиус раскрытия круга");
    private final SliderSetting expandSpeed = new SliderSetting("Скорость", 1.0, 0.4, 3.0, 0.1, "Скорость раскрытия круга");
    private final SliderSetting dispersion = new SliderSetting("Дисперсия", 1.0, 0.0, 2.5, 0.1, "Сила хроматической аберрации и расщепления лучей");
    private final SliderSetting brightness = new SliderSetting("Яркость лучей", 1.4, 0.5, 3.0, 0.1, "Яркость и насыщенность свечения лучей");
    private final ModeSetting palette = new ModeSetting("Палитра", "Акцент темы", "Акцент темы", "Радужная", "Кастомная");
    private final ColorSetting customColor = new ColorSetting("Цвет", 0xFF64B5F6, "Пользовательский цвет свечения");
    private final SliderSetting twist = new SliderSetting("Закручивание", 0.85, -2.0, 2.0, 0.05, "Угол поворота и закручивания эффекта");
    private final SliderSetting iceCount = new SliderSetting("Льдинки", 36, 0, 64, 1, "Количество искр над веточками инея");
    private final SliderSetting lifetime = new SliderSetting("Время жизни", 1.1, 0.5, 3.0, 0.1, "Длительность анимации круга в секундах");

    private final List<CausticCircle> circles = new ArrayList<>();
    private boolean wasOnGround = true;
    private double lastGroundY = 0.0;
    private long lastFrameNanos = 0L;

    private final ByteBufferBuilder allocCaustic = createReusableAllocator(8192);

    private static ByteBufferBuilder createReusableAllocator(int size) {
        return new ByteBufferBuilder(size) {
            @Override
            public void close() {
                this.discard();
            }
        };
    }

    private static class CausticCircle {
        final double x, y, z;
        final float maxLife;
        final float maxRadius;
        final float timeOffset;
        FrostSparkles sparkles;
        float age = 0.0f;

        CausticCircle(double x, double y, double z, float maxLife, float maxRadius, float timeOffset) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.maxLife = maxLife;
            this.maxRadius = maxRadius;
            this.timeOffset = timeOffset;
        }

        boolean update(float dt) {
            age += dt;
            return age < maxLife;
        }
    }

    public JumpCircles() {
        super("Jump Circles", "Световые круги в точке прыжка", Category.ESP);
        instance = this;

        this.customColor.setVisible(() -> "Кастомная".equals(this.palette.get()));
        iceCount.setVisible(() -> style.is(STYLE_FROST));
        this.twist.setVisible(() -> !style.is(STYLE_FROST));
        this.dispersion.setVisible(() -> STYLE_CAUSTIC.equals(this.style.get()));
        this.brightness.setVisible(() -> !STYLE_PHASE.equals(this.style.get()));

        addSettings(
            this.style,
            this.maxRadius,
            this.expandSpeed,
            this.dispersion,
            this.brightness,
            this.palette,
            this.customColor,
            this.twist,
            iceCount,
            this.lifetime
        );
    }

    public static JumpCircles getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.circles.clear();
        this.wasOnGround = true;
        this.lastGroundY = 0.0;
        this.lastFrameNanos = 0L;
    }

    @Override
    public void onTick(Minecraft client) {
        if (!isEnabled() || client.level == null || client.player == null) {
            this.circles.clear();
            this.wasOnGround = true;
            this.lastGroundY = 0.0;
            return;
        }

        Player player = client.player;
        if (player.isSpectator() || player.getAbilities().flying || player.isInWater() || player.onClimbable()) {
            this.wasOnGround = player.onGround();
            this.lastGroundY = player.getY();
            return;
        }

        boolean onGround = player.onGround();
        double curY = player.getY();
        Vec3 vel = player.getDeltaMovement();

        boolean jumped = this.wasOnGround && !onGround && vel.y > 0.05;

        if (jumped) {
            spawnCircle(player.getX(), this.lastGroundY, player.getZ());
        }

        if (onGround) {
            this.lastGroundY = curY;
        }
        this.wasOnGround = onGround;
    }

    private void spawnCircle(double x, double y, double z) {
        float life = Math.max(0.3f, this.lifetime.getValueFloat() / Math.max(0.1f, this.expandSpeed.getValueFloat()));
        float r = this.maxRadius.getValueFloat();
        float timeOffset = (float) (Math.random() * 100.0);
        this.circles.add(new CausticCircle(x, y, z, life, r, timeOffset));
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float rawDt = (float) ((now - lastFrameNanos) * 1e-9);
        lastFrameNanos = now;
        final float dt = (rawDt <= 0.0f || rawDt > 0.1f) ? 0.016f : rawDt;

        this.circles.removeIf(c -> !c.update(dt));
        if (this.circles.isEmpty()) return;

        float accentR = 1.0f;
        float accentG = 1.0f;
        float accentB = 1.0f;
        float accentWeight = 0.0f;
        String pal = this.palette.get();
        if ("Акцент темы".equals(pal)) {
            int acc = Theme.getAccent();
            accentR = ((acc >> 16) & 0xFF) / 255.0f;
            accentG = ((acc >> 8) & 0xFF) / 255.0f;
            accentB = (acc & 0xFF) / 255.0f;
            accentWeight = 1.0f;
        } else if ("Кастомная".equals(pal)) {
            int col = this.customColor.get();
            accentR = ((col >> 16) & 0xFF) / 255.0f;
            accentG = ((col >> 8) & 0xFF) / 255.0f;
            accentB = (col & 0xFF) / 255.0f;
            accentWeight = 1.0f;
        }

        float disp = this.dispersion.getValueFloat();
        float bright = this.brightness.getValueFloat();
        float tw = this.twist.getValueFloat();

        for (CausticCircle c : this.circles) {
            float prog = c.age / c.maxLife;
            if (prog >= 1.0f) continue;

            float alpha = 1.0f;
            if (prog < 0.06f) {
                alpha = prog / 0.06f;
            } else if (prog > 0.65f) {
                alpha = (1.0f - prog) / 0.35f;
            }

            float curR = c.maxRadius;
            float rx = (float) (c.x - camPos.x);
            float ry = (float) (c.y - camPos.y + 0.02);
            float rz = (float) (c.z - camPos.z);

            BufferBuilder buf = new BufferBuilder(this.allocCaustic, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            buf.addVertex(rx - curR, ry, rz - curR).setUv(-1.0f, -1.0f).setColor(0xFFFFFFFF);
            buf.addVertex(rx - curR, ry, rz + curR).setUv(-1.0f,  1.0f).setColor(0xFFFFFFFF);
            buf.addVertex(rx + curR, ry, rz + curR).setUv( 1.0f,  1.0f).setColor(0xFFFFFFFF);
            buf.addVertex(rx + curR, ry, rz - curR).setUv( 1.0f, -1.0f).setColor(0xFFFFFFFF);

            if (style.is(STYLE_FROST) && iceCount.getValueFloat()>0) {
                if (c.sparkles == null) c.sparkles = new FrostSparkles(c.timeOffset,curR,Math.round(iceCount.getValueFloat()));
                c.sparkles.emit(buf,camera,rx,ry,rz,prog);
            }
            MeshData built = buf.build();
            if (built != null) {
                CausticUniforms u = new CausticUniforms(
                    prog,
                    style.is(STYLE_FROST) ? c.timeOffset : c.timeOffset + c.age * 1.2f,
                    disp,
                    bright,
                    accentR, accentG, accentB, accentWeight,
                    alpha,
                    tw,
                    0.0f, 0.0f
                );
                GpuBufferSlice slice = CausticUniformStorage.write(u);
                if (style.is(STYLE_FROST)) {
                    var ice = Minecraft.getInstance().getTextureManager().getTexture(FROST_TEXTURE);
                    MeshDrawUtil.drawWithTextureAndUniform(Pipelines.JUMP_FROST, built, "jump frost",
                            ice.getTextureView(), ice.getSampler(), "CausticUniforms", slice);
                } else {
                    var pipeline = style.is(STYLE_PHASE) ? Pipelines.JUMP_PHASE : Pipelines.JUMP_CAUSTIC;
                    MeshDrawUtil.drawWithUniform(pipeline, built, "jump circle", "CausticUniforms", slice);
                }
            }
            this.allocCaustic.discard();
        }
    }
}
