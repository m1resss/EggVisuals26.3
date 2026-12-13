package egg.client.module.render;

import com.mojang.blaze3d.vertex.QuadInstance;
import net.minecraft.util.ARGB;

import egg.client.mixin.ItemLayerQuadsAccessor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.mixin.ItemRenderStateAccessor;
import egg.client.mixin.LayerRenderStateAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.player.ImportantItems;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.world.ItemFootprintRenderer;
import egg.client.render.world.ItemExhibitRenderer;
import egg.client.render.world.ItemGroundPose;
import egg.client.render.world.LootPillarRenderer;
import egg.client.ui.theme.Theme;
import org.joml.Vector3fc;
import org.joml.Vector3f;
import net.minecraft.client.model.geom.builders.UVPair;
import java.util.ArrayList;

import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class ItemESP extends Module {

    private static final String HOLOGRAM = "Голограмма";
    private static final String FOOTPRINT = "Отпечаток";
    private static final String EXHIBIT = "Экспонат";
    private static final String PILLARS = "Лучи";

    private final ModeSetting style = new ModeSetting("Вид", HOLOGRAM, "Тип подсветки лежащего предмета", HOLOGRAM, FOOTPRINT, EXHIBIT, PILLARS);
    private final ModeSetting colorMode = new ModeSetting("Режим цвета", "Тема", "Источник цвета голограммы", "Тема", "Кастомный");
    private final ColorSetting color = new ColorSetting("Цвет голограммы", 0xFF8B5CF6, "Пользовательский цвет подсветки предмета");
    private final BooleanSetting shell = new BooleanSetting("Оболочка", true, "Объемная внешняя оболочка, обтягивающая форму предмета");
    private final BooleanSetting scanlines = new BooleanSetting("Сканлинии", true, "Горизонтальные линии цифровой проекции");
    private final BooleanSetting glitch = new BooleanSetting("Глитч эффект", true, "Бегущий импульс рассекает голограмму на светящиеся полосы");
    private final BooleanSetting box = new BooleanSetting("3D Бокс", false, "3D рамка вокруг контура предмета");
    private final BooleanSetting tracer = new BooleanSetting("Трейсер", true, "Световой луч вверх от центра предмета");
    private final SliderSetting glowIntensity = new SliderSetting("Яркость", 1.0, 0.2, 2.0, 0.1, "Интенсивность свечения голограммы");

    private final BooleanSetting lootPillars = new BooleanSetting("Лучи редкого лута", true, "Тонкий шейдерный луч и парящая мини-иконка над ценным дропом");
    private final BooleanSetting onlyRareEsp = new BooleanSetting("Обычные стандартно", true, "Обычные вещи рендерятся ванильно, подсветка только на ценном луте");
    private final BooleanSetting pillarIcon = new BooleanSetting("Мини-иконка", true, "Парящая мини-иконка предмета над вершиной луча");
    private final BooleanSetting syncImportant = new BooleanSetting("Фильтр Important Items", true, "Учитывать категории редкого лута из модуля Important Items");
    private final BooleanSetting iconThroughWalls = new BooleanSetting("Иконки сквозь стены", false, "Показывать мини-иконку редкого лута за блоками");
    private final SliderSetting pillarHeight = new SliderSetting("Высота луча", 1.35, 0.75, 2.60, 0.05, "Высота луча света над редким предметом");
    private final SliderSetting pillarOpacity = new SliderSetting("Прозрачность луча", 72, 25, 100, 5, "Яркость луча и мини-иконки (%)");

    private final LootPillarRenderer lootPillarRenderer = new LootPillarRenderer();

    public ItemESP() {
        super("ItemESP", "Подсвечивает лежащие на земле предметы", Category.ESP);
        colorMode.setVisible(() -> !style.is(PILLARS));
        color.setVisible(() -> !style.is(PILLARS) && colorMode.is("Кастомный"));
        glowIntensity.setVisible(() -> !style.is(PILLARS));
        for (BooleanSetting option : List.of(shell, scanlines, glitch, box, tracer)) {
            option.setVisible(() -> style.is(HOLOGRAM));
        }
        lootPillars.setVisible(() -> !style.is(PILLARS));
        onlyRareEsp.setVisible(() -> !style.is(PILLARS));
        pillarIcon.setVisible(this::arePillarsActive);
        syncImportant.setVisible(this::arePillarsActive);
        iconThroughWalls.setVisible(() -> arePillarsActive() && pillarIcon.isEnabled());
        pillarHeight.setVisible(this::arePillarsActive);
        pillarOpacity.setVisible(this::arePillarsActive);
        addSettings(style, lootPillars, onlyRareEsp, pillarIcon, syncImportant, iconThroughWalls,
                pillarHeight, pillarOpacity, colorMode, color, shell, scanlines, glitch, box, tracer, glowIntensity);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        lootPillarRenderer.clear();
    }

    public boolean arePillarsActive() {
        return isEnabled() && (style.is(PILLARS) || lootPillars.isEnabled());
    }

    public int resolveRareColor(ItemStack stack) {
        return ImportantItems.classifyLoot(stack, syncImportant.isEnabled());
    }

    public void renderWorld3D(Camera camera, float tickDelta, Vec3 camPos) {
        if (!arePillarsActive()) {
            lootPillarRenderer.clear();
            return;
        }
        lootPillarRenderer.renderWorld3D(
                camera,
                tickDelta,
                camPos,
                pillarHeight.getValueFloat(),
                pillarOpacity.getValueFloat(),
                pillarIcon.isEnabled(),
                iconThroughWalls.isEnabled(),
                this::resolveRareColor
        );
    }

    public void render2D(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!arePillarsActive() || !pillarIcon.isEnabled()) return;
        float tickDelta = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(false) : 1.0f;
        lootPillarRenderer.render2D(context, tickDelta, pillarOpacity.getValueFloat());
    }

    public void renderFootprint(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        if (!isEnabled() || style.is(PILLARS)) return;
        int rare = ((ItemGroundPose.Carrier) state).egg$getRareColor();
        if (onlyRareEsp.isEnabled() && rare == 0) return;
        if (style.is(FOOTPRINT) && ItemFootprintRenderer.isInRange(state) && !isOccluded(state, camera)) {
            int accent = onlyRareEsp.isEnabled() && rare != 0 && colorMode.is("Тема")
                    ? rare
                    : (colorMode.is("Тема") ? Theme.getAccent() : color.get());
            ItemFootprintRenderer.render(state, matrices, queue, accent, glowIntensity.getValueFloat());
        }
    }

    public boolean isExhibit() {
        return isEnabled() && style.is(EXHIBIT);
    }

    public void renderExhibit(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue,
                              CameraRenderState camera, AABB bounds, ItemGroundPose pose) {
        if (!isExhibit() || pose.settled() <= 0f || !ItemFootprintRenderer.isInRange(state) || isOccluded(state, camera)) return;
        int rare = ((ItemGroundPose.Carrier) state).egg$getRareColor();
        if (onlyRareEsp.isEnabled() && rare == 0) return;
        float fade = Mth.clamp((24f - (float) Math.sqrt(state.distanceToCameraSq)) / 7f, 0f, 1f);
        int accent = onlyRareEsp.isEnabled() && rare != 0 && colorMode.is("Тема")
                ? rare
                : (colorMode.is("Тема") ? Theme.getAccent() : color.get());
        ItemExhibitRenderer.render(matrices, queue, bounds, pose, state.ageInTicks + state.bobOffset * 14f,
                accent, fade * glowIntensity.getValueFloat());
    }

    public boolean isOccluded(ItemEntityRenderState state, CameraRenderState camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return true;

        Vec3 eyePos = mc.player.getEyePosition();
        double itemY = state.y + Math.max(0.08, state.boundingBoxHeight * 0.5);
        Vec3 itemPos = new Vec3(state.x, itemY, state.z);

        BlockHitResult hit = mc.level.clip(new ClipContext(
                eyePos,
                itemPos,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                mc.player
        ));

        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            double distHitSq = hit.getLocation().distanceToSqr(eyePos);
            double distItemSq = itemPos.distanceToSqr(eyePos);
            if (distHitSq < distItemSq - 0.25) {
                return true;
            }
        }
        return false;
    }

    public boolean renderItem(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera, int light) {
        if (!isEnabled() || !style.is(HOLOGRAM)) return false;
        int rare = ((ItemGroundPose.Carrier) state).egg$getRareColor();
        if (onlyRareEsp.isEnabled() && rare == 0) return false;

        if (isOccluded(state, camera)) {
            return false;
        }

        ItemStackRenderState itemRenderState = state.item;
        if (itemRenderState == null || itemRenderState.isEmpty()) return false;

        ItemRenderStateAccessor stateAcc = (ItemRenderStateAccessor) itemRenderState;
        ItemStackRenderState.LayerRenderState[] layers = stateAcc.getLayers();
        int layerCount = stateAcc.getLayerCount();
        if (layers == null || layerCount <= 0) return false;

        int baseCol = onlyRareEsp.isEnabled() && rare != 0 && colorMode.is("Тема")
                ? rare
                : (colorMode.is("Тема") ? Theme.getAccent() : color.get());
        int r = (baseCol >> 16) & 0xFF;
        int g = (baseCol >> 8) & 0xFF;
        int b = baseCol & 0xFF;
        float intensity = (float) glowIntensity.get();

        // Use the dropped item clock, so a pile of items never flashes in unison.
        float phase = (state.ageInTicks + state.bobOffset * 7f) % 46f;
        float pulse = glitch.get() && phase < 11f ? phase / 11f : -1f;
        for (int i = 0; i < layerCount; i++) {
            ItemStackRenderState.LayerRenderState layer = layers[i];
            if (layer == null) continue;
            List<BakedQuad> quads = ((ItemLayerQuadsAccessor) (Object) layer).egg$getQuads().all();
            if (quads == null || quads.isEmpty()) continue;

            LayerRenderStateAccessor layerAcc = (LayerRenderStateAccessor) (Object) layer;
            RenderType renderLayer = quads.getFirst().materialInfo().itemRenderType();
            ItemTransform transform = layerAcc.getTransform();

            float sMinX = 1.0f, sMaxX = 0.0f;
            float sMinY = 1.0f, sMaxY = 0.0f;
            float sMinZ = 0.5f, sMaxZ = -0.5f;
            boolean hasPerimeter = false;

            for (BakedQuad quad : quads) {
                Direction face = quad.direction();
                if (face != Direction.NORTH && face != Direction.SOUTH) {
                    hasPerimeter = true;
                    for (int v = 0; v < 4; v++) {
                        Vector3fc pos = quad.position(v);
                        if (pos.x() < sMinX) sMinX = pos.x();
                        if (pos.x() > sMaxX) sMaxX = pos.x();
                        if (pos.y() < sMinY) sMinY = pos.y();
                        if (pos.y() > sMaxY) sMaxY = pos.y();
                        if (pos.z() < sMinZ) sMinZ = pos.z();
                        if (pos.z() > sMaxZ) sMaxZ = pos.z();
                    }
                }
            }

            if (!hasPerimeter || sMinX >= sMaxX) {
                sMinX = 0.2f; sMaxX = 0.8f;
                sMinY = 0.2f; sMaxY = 0.8f;
                sMinZ = -0.05f; sMaxZ = 0.05f;
            }

            float cx = (sMinX + sMaxX) * 0.5f;
            float cy = (sMinY + sMaxY) * 0.5f;
            float cz = (sMinZ + sMaxZ) * 0.5f;
            float heightSpan = Math.max(0.1f, sMaxY - sMinY);

            matrices.pushPose();
            if (transform != null) {
                transform.apply(false, matrices.last());
            }

            SlicePulse sweep = pulse >= 0 ? new SlicePulse(pulse, sMinY, heightSpan) : null;
            List<BakedQuad> geometry = sweep == null ? quads : sweep.split(quads);
            if (shell.get() && renderLayer != null) {
                matrices.pushPose();
                matrices.translate(cx, cy, cz);
                matrices.scale(1.08f, 1.08f, 1.08f);
                matrices.translate(-cx, -cy, -cz);

                queue.submitCustomGeometry(matrices, renderLayer, (entry, consumer) -> {
                    float shR = Math.min(1.0f, r / 255.0f * 0.6f + 0.4f);
                    float shG = Math.min(1.0f, g / 255.0f * 0.6f + 0.4f);
                    float shB = b / 255f * .6f + .4f;
                    float shA = .28f * intensity;

                    for (BakedQuad quad : geometry) {
                        putBakedQuad(consumer, entry, quad, shR, shG, shB, shA, 15728880, OverlayTexture.NO_OVERLAY);
                    }
                });

                matrices.popPose();
            }

            if (renderLayer != null) {
                queue.submitCustomGeometry(matrices, renderLayer, (entry, consumer) -> {
                    float bodyR = r / 255.0f;
                    float bodyG = g / 255.0f;
                    float bodyB = b / 255.0f;
                    float bodyA = Math.min(1f, .92f * intensity);

                    for (BakedQuad quad : geometry) {
                        float flash = sweep == null ? 0f : sweep.highlight(quad);
                        putBakedQuad(consumer, entry, quad, Mth.lerp(flash, bodyR, 1f),
                                Mth.lerp(flash, bodyG, 1f), Mth.lerp(flash, bodyB, 1f),
                                bodyA, 15728880, OverlayTexture.NO_OVERLAY);
                    }
                });
            }

            queue.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (entry, consumer) ->
                    renderPerimeterVoxelPass(entry, consumer, geometry, r, g, b, intensity));

            if (box.get() || tracer.get()) {
                final AABB tightBox = new AABB(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
                queue.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (entry, consumer) -> {
                    if (box.get()) {
                        renderTightBox(entry, consumer, tightBox, r, g, b, intensity);
                    }
                    if (tracer.get()) {
                        renderTracer(entry, consumer, tightBox, r, g, b, intensity);
                    }
                });
            }

            matrices.popPose();
        }

        return true;
    }

    private void renderPerimeterVoxelPass(PoseStack.Pose entry, VertexConsumer consumer,
                                          List<BakedQuad> quads, int r, int g, int b, float intensity) {
        int bodyA = (int) Mth.clamp(200.0f * intensity, 20.0f, 255.0f);
        int shellR = Math.min(255, (int) (r * 0.65f + 255 * 0.35f));
        int shellG = Math.min(255, (int) (g * 0.65f + 235 * 0.35f));
        int shellB = (int)(b * .65f + 255 * .35f);
        int shellEdgeA = (int) Mth.clamp(140.0f * intensity, 20.0f, 255.0f);

        int scanR = (int) (r * 0.30f);
        int scanG = (int) (g * 0.30f);
        int scanB = (int) (b * 0.30f);
        int scanA = (int) Mth.clamp(150.0f * intensity, 25.0f, 240.0f);

        boolean doShell = shell.get();
        boolean doScanlines = scanlines.get();

        for (BakedQuad quad : quads) {
            Direction face = quad.direction();
            if (face == Direction.NORTH || face == Direction.SOUTH) {
                continue;
            }

            Vector3fc p0 = quad.position(0);
            Vector3fc p1 = quad.position(1);
            Vector3fc p2 = quad.position(2);
            Vector3fc p3 = quad.position(3);

            float x0 = p0.x(), y0 = p0.y(), z0 = p0.z();
            float x1 = p1.x(), y1 = p1.y(), z1 = p1.z();
            float x2 = p2.x(), y2 = p2.y(), z2 = p2.z();
            float x3 = p3.x(), y3 = p3.y(), z3 = p3.z();

            drawQuadDoubleSided(consumer, entry,
                    x0, y0, z0,
                    x1, y1, z1,
                    x2, y2, z2,
                    x3, y3, z3,
                    r, g, b, bodyA);

            if (doShell) {
                float nx = 0.0f, ny = 0.0f, nz = 0.0f;
                if (face != null) {
                    nx = face.getStepX();
                    ny = face.getStepY();
                    nz = face.getStepZ();
                }

                float inflate = 0.014f;
                float sx0 = x0 + nx * inflate;
                float sy0 = y0 + ny * inflate;
                float sz0 = z0 + nz * inflate;

                float sx1 = x1 + nx * inflate;
                float sy1 = y1 + ny * inflate;
                float sz1 = z1 + nz * inflate;

                float sx2 = x2 + nx * inflate;
                float sy2 = y2 + ny * inflate;
                float sz2 = z2 + nz * inflate;

                float sx3 = x3 + nx * inflate;
                float sy3 = y3 + ny * inflate;
                float sz3 = z3 + nz * inflate;

                float lineThick = 0.0022f;
                drawLineQuad(consumer, entry, sx0, sy0, sz0, sx1, sy1, sz1, lineThick, shellR, shellG, shellB, shellEdgeA);
                drawLineQuad(consumer, entry, sx1, sy1, sz1, sx2, sy2, sz2, lineThick, shellR, shellG, shellB, shellEdgeA);
                drawLineQuad(consumer, entry, sx2, sy2, sz2, sx3, sy3, sz3, lineThick, shellR, shellG, shellB, shellEdgeA);
                drawLineQuad(consumer, entry, sx3, sy3, sz3, sx0, sy0, sz0, lineThick, shellR, shellG, shellB, shellEdgeA);
            }

            if (doScanlines) {
                float qMinY = Math.min(Math.min(y0, y1), Math.min(y2, y3));
                float qMaxY = Math.max(Math.max(y0, y1), Math.max(y2, y3));
                float dy = 0.024f;

                if (qMaxY - qMinY > 0.006f) {
                    float startY = (float) (Math.ceil(qMinY / dy) * dy);
                    for (float curY = startY; curY <= qMaxY; curY += dy) {
                        // Perimeter faces may run in either direction and along either axis.
                        float lineH = .002f;
                        float ax = x0, az = z0, bx = x2, bz = z2;
                        if (Math.abs(ax - bx) + Math.abs(az - bz) < .001f) continue;
                        drawQuadDoubleSided(consumer, entry, ax,curY-lineH,az, bx,curY-lineH,bz,
                                bx,curY+lineH,bz, ax,curY+lineH,az, scanR,scanG,scanB,scanA);
                    }
                }
            }
        }
    }

    private void renderTightBox(PoseStack.Pose entry, VertexConsumer consumer, AABB b, int r, int g, int bCol, float intensity) {
        float pad = 0.02f;
        float x1 = (float) b.minX - pad;
        float y1 = (float) b.minY - pad;
        float z1 = (float) b.minZ - pad;
        float x2 = (float) b.maxX + pad;
        float y2 = (float) b.maxY + pad;
        float z2 = (float) b.maxZ + pad;

        int outA = (int) Mth.clamp(120.0f * intensity, 25.0f, 220.0f);
        float t = 0.0022f;

        drawSolidBox(consumer, entry, x1 - t, y1 - t, z1 - t, x2 + t, y1 + t, z1 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x1 - t, y1 - t, z2 - t, x2 + t, y1 + t, z2 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x1 - t, y2 - t, z1 - t, x2 + t, y2 + t, z1 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x1 - t, y2 - t, z2 - t, x2 + t, y2 + t, z2 + t, r, g, bCol, outA);

        drawSolidBox(consumer, entry, x1 - t, y1, z1 - t, x1 + t, y2, z1 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x2 - t, y1, z1 - t, x2 + t, y2, z1 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x1 - t, y1, z2 - t, x1 + t, y2, z2 + t, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x2 - t, y1, z2 - t, x2 + t, y2, z2 + t, r, g, bCol, outA);

        drawSolidBox(consumer, entry, x1 - t, y1 - t, z1, x1 + t, y1 + t, z2, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x2 - t, y1 - t, z1, x2 + t, y1 + t, z2, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x1 - t, y2 - t, z1, x1 + t, y2 + t, z2, r, g, bCol, outA);
        drawSolidBox(consumer, entry, x2 - t, y2 - t, z1, x2 + t, y2 + t, z2, r, g, bCol, outA);
    }

    private void renderTracer(PoseStack.Pose entry, VertexConsumer consumer, AABB b, int r, int g, int bCol, float intensity) {
        float cx = (float) ((b.minX + b.maxX) * 0.5);
        float cz = (float) ((b.minZ + b.maxZ) * 0.5);
        float topY = (float) b.maxY + 0.02f;
        float beamHeight = 2.4f;
        float halfW = 0.0025f;

        int baseA = (int) Mth.clamp(160.0f * intensity, 30.0f, 240.0f);

        drawFadingQuad(consumer, entry,
                cx - halfW, topY, cz,
                cx + halfW, topY, cz,
                cx + halfW, topY + beamHeight, cz,
                cx - halfW, topY + beamHeight, cz,
                r, g, bCol, baseA, 0);

        drawFadingQuad(consumer, entry,
                cx, topY, cz - halfW,
                cx, topY, cz + halfW,
                cx, topY + beamHeight, cz + halfW,
                cx, topY + beamHeight, cz - halfW,
                r, g, bCol, baseA, 0);
    }

    private static void drawLineQuad(VertexConsumer buf, PoseStack.Pose entry,
                                     float x1, float y1, float z1,
                                     float x2, float y2, float z2,
                                     float thickness, int r, int g, int b, int a) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.0001f) return;

        float nx = -dy / len * thickness;
        float ny = dx / len * thickness;

        drawQuadDoubleSided(buf, entry,
                x1 - nx, y1 - ny, z1,
                x1 + nx, y1 + ny, z1,
                x2 + nx, y2 + ny, z2,
                x2 - nx, y2 - ny, z2,
                r, g, b, a);
    }

    private static void drawFadingQuad(VertexConsumer buf, PoseStack.Pose entry,
                                       float x1, float y1, float z1,
                                       float x2, float y2, float z2,
                                       float x3, float y3, float z3,
                                       float x4, float y4, float z4,
                                       int r, int g, int b, int aBottom, int aTop) {
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, aBottom);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, aBottom);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, aTop);
        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, aTop);

        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, aTop);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, aTop);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, aBottom);
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, aBottom);
    }

    private static void drawSolidBox(VertexConsumer buf, PoseStack.Pose entry,
                                     float x1, float y1, float z1,
                                     float x2, float y2, float z2,
                                     int r, int g, int b, int a) {
        drawQuadDoubleSided(buf, entry, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, a);
        drawQuadDoubleSided(buf, entry, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, a);
        drawQuadDoubleSided(buf, entry, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, r, g, b, a);
        drawQuadDoubleSided(buf, entry, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, a);
        drawQuadDoubleSided(buf, entry, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, a);
        drawQuadDoubleSided(buf, entry, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, r, g, b, a);
    }

    private static void drawQuadDoubleSided(VertexConsumer buf, PoseStack.Pose entry,
                                            float x1, float y1, float z1,
                                            float x2, float y2, float z2,
                                            float x3, float y3, float z3,
                                            float x4, float y4, float z4,
                                            int r, int g, int b, int a) {
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, a);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, a);

        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, a);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, a);
    }
    // Cut only rectangular faces. Keep the original vertex winding, UVs and material on every strip.
    private static final class SlicePulse {
        private static final int BANDS = 14;
        private final float bottom, step;
        private final float[] shift = new float[BANDS];

        SlicePulse(float phase, float bottom, float span) {
            this.bottom = bottom;
            step = span / BANDS;
            float peak = phase * (BANDS + 4) - 2;
            for (int i = 0; i < BANDS; i++) {
                float f = Math.max(0, 1 - Math.abs(i - peak) / 2.15f);
                float weight = f*f*(3 - 2*f);
                shift[i] = span * weight * ((i & 1) == 0 ? .086f : -.058f);
            }
        }

        private int band(float y) {
            return Math.clamp((int)((y-bottom)/step), 0, BANDS-1);
        }

        float highlight(BakedQuad q) {
            return Math.min(.78f, Math.abs(shift[band((q.position0().y()+q.position2().y())*.5f)]) / step * .69f);
        }

        List<BakedQuad> split(List<BakedQuad> source) {
            List<BakedQuad> result = new ArrayList<>(source.size()+32);
            for (BakedQuad q : source) {
                int a = Math.abs(q.position0().y()-q.position1().y()) < .00001f ? 0 : 1;
                float lo = q.position(a).y(), hi = q.position(a+2).y();
                if (Math.abs(lo-q.position(a+1).y()) > .00001f || Math.abs(hi-q.position((a+3)&3).y()) > .00001f) {
                    result.add(q);
                    continue;
                }
                if (hi < lo) {
                    a += 2;
                    float tmp = hi; hi = lo; lo = tmp;
                }
                if (hi-lo < .00001f) {
                    float d = shift[band(lo)];
                    result.add(d == 0 ? q : strip(q,a,0,1,d));
                    continue;
                }
                int first = band(lo), last = band(hi-.000001f);
                float start = lo;
                for (int i = first; i <= last; i++) {
                    if (i < last && shift[i] == shift[i+1]) continue;
                    float end = i == last ? hi : bottom + step * (i+1);
                    if (start == lo && end == hi && shift[i] == 0) result.add(q);
                    else result.add(strip(q,a,(start-lo)/(hi-lo),(end-lo)/(hi-lo),shift[i]));
                    start = end;
                }
            }
            return result;
        }

        private static BakedQuad strip(BakedQuad q, int a, float lo, float hi, float dx) {
            int b=(a+1)&3, c=(a+2)&3, d=(a+3)&3;
            return new BakedQuad(point(q,a,d,lo,dx),point(q,b,c,lo,dx),point(q,b,c,hi,dx),point(q,a,d,hi,dx),
                    uv(q,a,d,lo),uv(q,b,c,lo),uv(q,b,c,hi),uv(q,a,d,hi),q.direction(),q.materialInfo());
        }

        private static Vector3f point(BakedQuad q, int a, int b, float t, float dx) {
            return new Vector3f(q.position(a)).lerp(q.position(b),t).add(dx,0,dx*.22f);
        }

        private static long uv(BakedQuad q, int a, int b, float t) {
            long l = q.packedUV(a), h = q.packedUV(b);
            return UVPair.pack(Mth.lerp(t,UVPair.unpackU(l),UVPair.unpackU(h)),
                    Mth.lerp(t,UVPair.unpackV(l),UVPair.unpackV(h)));
        }
    }
    private static void putBakedQuad(VertexConsumer consumer, PoseStack.Pose pose, BakedQuad quad,
                                     float red, float green, float blue, float alpha, int light, int overlay) {
        QuadInstance instance = new QuadInstance();
        instance.setColor(ARGB.colorFromFloat(alpha, red, green, blue));
        instance.setLightCoords(light);
        instance.setOverlayCoords(overlay);
        consumer.putBakedQuad(pose, quad, instance);
    }

}
