package egg.client.module.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.ui.theme.Theme;
import egg.client.util.EntityUtil;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class CustomHitbox extends Module {

    private final ModeSetting colorMode = new ModeSetting("Режим цвета", "Тема", "Источник цвета хитбоксов", "Тема", "Кастомный");

    private final BooleanSetting fill = new BooleanSetting("Заливка", true, "Отображать сплошные грани хитбокса");
    private final SliderSetting fillAlpha = new SliderSetting("Прозрачность заливки", 0.35, 0.05, 1.00, 0.05, "Степень прозрачности заливки граней");
    private final ColorSetting fillColor = new ColorSetting("Цвет заливки", 0xFFFFFFFF, "Пользовательский цвет заливки граней");

    private final BooleanSetting outline = new BooleanSetting("Обводка", true, "Отображать контурные линии хитбокса");
    private final SliderSetting outlineAlpha = new SliderSetting("Прозрачность обводки", 1.00, 0.05, 1.00, 0.05, "Степень прозрачности контурных линий");
    private final ColorSetting outlineColor = new ColorSetting("Цвет обводки", 0xFFFFFFFF, "Пользовательский цвет контура");
    private final SliderSetting outlineWidth = new SliderSetting("Толщина обводки", 1.5, 0.5, 4.0, 0.5, "Толщина линий контура");

    private final BooleanSetting onlyHover = new BooleanSetting("Только при наведении", false, "Отображать хитбокс только при наведении прицела на цель");

    private final BooleanSetting players = new BooleanSetting("Игроки", true, "Отображать хитбоксы других игроков");
    private final BooleanSetting mobs = new BooleanSetting("Мобы", false, "Отображать хитбоксы мобов и существ");
    private final BooleanSetting self = new BooleanSetting("Себя", false, "Отображать свой хитбокс при виде от третьего лица");

    public CustomHitbox() {
        super("CustomHitbox", "Отображает границы моделей игроков и существ", Category.ESP);

        fillAlpha.setVisible(() -> fill.get());
        fillColor.setVisible(() -> fill.get() && colorMode.is("Кастомный"));

        outlineAlpha.setVisible(() -> outline.get());
        outlineColor.setVisible(() -> outline.get() && colorMode.is("Кастомный"));
        outlineWidth.setVisible(() -> outline.get());

        addSettings(colorMode, fill, fillAlpha, fillColor, outline, outlineAlpha, outlineColor, outlineWidth, onlyHover, players, mobs, self);
    }

    public void render(WorldMeshBuffer consumers, Vec3 camPos, float tickDelta) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        VertexConsumer quadBuffer = consumers.getBuffer(RenderTypes.debugQuads());

        boolean isTheme = colorMode.is("Тема");
        int themeCol = Theme.getAccent();

        int fColor = isTheme ? themeCol : fillColor.get();
        int fR = (fColor >> 16) & 0xFF;
        int fG = (fColor >> 8) & 0xFF;
        int fB = fColor & 0xFF;
        int fA = (int) Mth.clamp(fillAlpha.get() * 255.0, 0, 255);

        int oColor = isTheme ? themeCol : outlineColor.get();
        int oR = (oColor >> 16) & 0xFF;
        int oG = (oColor >> 8) & 0xFF;
        int oB = oColor & 0xFF;
        int oA = (int) Mth.clamp(outlineAlpha.get() * 255.0, 0, 255);

        float width = (float) outlineWidth.get();
        boolean doFill = fill.get();
        boolean doOutline = outline.get();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!entity.isAlive() || entity.isSpectator()) continue;
            if (EntityUtil.isInvisible(entity)) continue;
            if (entity.distanceToSqr(mc.player) > 64.0 * 64.0) continue;

            if (entity instanceof Player player) {
                if (player == mc.player) {
                    if (!self.get() || mc.options.getCameraType().isFirstPerson()) continue;
                } else {
                    if (!players.get()) continue;
                }
            } else if (entity instanceof LivingEntity) {
                if (!mobs.get()) continue;
            } else {
                continue;
            }

            if (onlyHover.get() && !isAimingAt(mc, entity, tickDelta)) {
                continue;
            }

            AABB box = getInterpolatedBoundingBox(entity, tickDelta);
            renderHitbox(quadBuffer, box, camPos, doFill, fR, fG, fB, fA, doOutline, oR, oG, oB, oA, width);
        }
    }

    private boolean isAimingAt(Minecraft mc, Entity entity, float tickDelta) {
        if (mc.player == null || entity == null || EntityUtil.isInvisible(entity)) return false;
        if (mc.crosshairPickEntity == entity) return true;

        Vec3 eyePos = mc.player.getEyePosition();
        Vec3 lookVec = mc.player.getViewVector(tickDelta);
        Vec3 endPos = eyePos.add(lookVec.scale(64.0));
        AABB box = getInterpolatedBoundingBox(entity, tickDelta);
        return box.inflate(0.1).clip(eyePos, endPos).isPresent();
    }

    public static AABB getInterpolatedBoundingBox(Entity entity, float tickDelta) {
        if (entity == null) return new AABB(0, 0, 0, 0, 0, 0);
        double dx = Mth.lerp(tickDelta, entity.xOld, entity.getX()) - entity.getX();
        double dy = Mth.lerp(tickDelta, entity.yOld, entity.getY()) - entity.getY();
        double dz = Mth.lerp(tickDelta, entity.zOld, entity.getZ()) - entity.getZ();
        return entity.getBoundingBox().move(dx, dy, dz);
    }

    public static void renderHitbox(VertexConsumer buf, AABB box, Vec3 camPos,
                                    boolean doFill, int fR, int fG, int fB, int fA,
                                    boolean doOutline, int oR, int oG, int oB, int oA,
                                    float outWidth) {
        if (box == null || buf == null) return;
        if (!doFill && !doOutline) return;

        float x1 = (float) (box.minX - camPos.x);
        float y1 = (float) (box.minY - camPos.y);
        float z1 = (float) (box.minZ - camPos.z);
        float x2 = (float) (box.maxX - camPos.x);
        float y2 = (float) (box.maxY - camPos.y);
        float z2 = (float) (box.maxZ - camPos.z);

        if (x1 > x2) { float t = x1; x1 = x2; x2 = t; }
        if (y1 > y2) { float t = y1; y1 = y2; y2 = t; }
        if (z1 > z2) { float t = z1; z1 = z2; z2 = t; }

        if (doFill && fA > 0) {
            drawQuadDoubleSided(buf, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, fR, fG, fB, fA);
            drawQuadDoubleSided(buf, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, fR, fG, fB, fA);
            drawQuadDoubleSided(buf, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, fR, fG, fB, fA);
            drawQuadDoubleSided(buf, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, fR, fG, fB, fA);
            drawQuadDoubleSided(buf, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, fR, fG, fB, fA);
            drawQuadDoubleSided(buf, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, fR, fG, fB, fA);
        }

        if (doOutline && oA > 0) {
            float t = Math.max(0.003f, outWidth * 0.006f);

            drawSolidBox(buf, x1 - t, y1 - t, z1 - t, x2 + t, y1 + t, z1 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x1 - t, y1 - t, z2 - t, x2 + t, y1 + t, z2 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x1 - t, y2 - t, z1 - t, x2 + t, y2 + t, z1 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x1 - t, y2 - t, z2 - t, x2 + t, y2 + t, z2 + t, oR, oG, oB, oA);

            drawSolidBox(buf, x1 - t, y1, z1 - t, x1 + t, y2, z1 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x2 - t, y1, z1 - t, x2 + t, y2, z1 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x1 - t, y1, z2 - t, x1 + t, y2, z2 + t, oR, oG, oB, oA);
            drawSolidBox(buf, x2 - t, y1, z2 - t, x2 + t, y2, z2 + t, oR, oG, oB, oA);

            drawSolidBox(buf, x1 - t, y1 - t, z1, x1 + t, y1 + t, z2, oR, oG, oB, oA);
            drawSolidBox(buf, x2 - t, y1 - t, z1, x2 + t, y1 + t, z2, oR, oG, oB, oA);
            drawSolidBox(buf, x1 - t, y2 - t, z1, x1 + t, y2 + t, z2, oR, oG, oB, oA);
            drawSolidBox(buf, x2 - t, y2 - t, z1, x2 + t, y2 + t, z2, oR, oG, oB, oA);
        }
    }

    private static void drawSolidBox(VertexConsumer buf,
                                     float x1, float y1, float z1,
                                     float x2, float y2, float z2,
                                     int r, int g, int b, int a) {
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
}
