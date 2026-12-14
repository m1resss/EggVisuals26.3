package egg.client.ui.section;

import egg.client.cosmetic.CosmeticsManager;
import egg.client.cosmetic.sword.SwordStyle;
import egg.client.cosmetic.watch.WatchClockDriver;
import egg.client.cosmetic.watch.WatchStyle;
import egg.client.module.cosmetic.CosmeticsModule;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.font.ClientFont;
import egg.client.render.DynamicGuiTextures;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.util.ColorUtil;
import egg.client.ui.theme.Theme;
import egg.client.util.GuiSoundManager;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.renderer.RenderPipelines;

public class CosmeticsPanel {
    private static final String[] CAT_NAMES = {"Все", "Шляпы", "Крылья", "Рюкзаки", "Маски", "Питомцы", "Часы", "Мечи"};
    private static final String[] CAT_KEYS = {"all", "hats", "wings", "backpacks", "masks", "pets", "watches", "swords"};
    private static final float TAB_H = 18;
    private static final float GAP = 5;
    private static final float CARD_H = 70;
    private static final float SECTION_H = 20;
    private static int activeFilter;
    private static float scrollOffset;
    private static float targetScroll;
    private static float maxScroll;

    private static float playerYaw = 0.0f;
    private static float playerPitch = 0.0f;
    private static float yawFrom, yawTo;
    private static long turnStart;

    private static void faceCategory() {
        float target = "backpacks".equals(CAT_KEYS[activeFilter]) ? 180f : 0f;
        yawFrom = playerYaw;
        yawTo = target + 360f * Math.round((yawFrom - target) / 360f);
        turnStart = System.nanoTime();
        playerPitch = 0f;
        isDraggingPlayer = false;
    }

    private static void updateTurn() {
        if (turnStart == 0) return;
        float t = Math.clamp((System.nanoTime() - turnStart) / 420_000_000f, 0f, 1f);
        playerYaw = yawFrom + (yawTo - yawFrom) * t * t * (3 - 2 * t);
        if (t >= 1f) {
            playerYaw %= 360f;
            turnStart = 0;
        }
    }
    private static boolean isDraggingPlayer = false;
    private static float lastDragMouseX = 0.0f;
    private static float lastDragMouseY = 0.0f;

    private record Card(String id, String title, Object preview) {}
    private record Section(String key, String name, List<Card> cards) {}
    private record Area(float x, float y, float w, float h, boolean rail) {
        Area(float x, float y, float w, float h) { this(x,y,w,h,false); }
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public static void render(GuiGraphicsExtractor context, float x, float y, float w, float h, float mouseX, float mouseY, float alpha, boolean blurred) {
        Minecraft mc = Minecraft.getInstance();
        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null) return;

        float rightPaneW = previewWidth(w);
        float mainW = w - rightPaneW - 10f;
        Area preview = new Area(x + w - rightPaneW, y, rightPaneW, h);

        Area catalog = catalogArea(x, y, mainW, h);
        List<Section> sections = sections();
        float gridTop = gridTop(catalog);
        float gridBottom = gridBottom(catalog);
        float gridHeight = gridBottom - gridTop;
        if (gridHeight <= 0 || mainW < 64) return;
        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, 0.24f);
        float contentHeight = 0;
        for (Section section : sections) contentHeight += sectionHeight(catalog, section);
        maxScroll = Math.max(0, contentHeight - gridHeight);
        targetScroll = Math.clamp(targetScroll, 0, maxScroll);
        scrollOffset = Math.clamp(scrollOffset + (targetScroll - scrollOffset) * 0.27f, 0, maxScroll);

        boolean rail = catalog.rail;
        if (rail) {
            ClientFont.drawScaled(context, "Каталог", x + 7, y + 6, .9f, ClientFont.SF_BOLD, fade(0xFFABB6CA, alpha));
            Render2D.drawRoundedRect(context, catalog.x - 6, y + 2, .6f, h - 4, .3f, fade(0x16FFFFFF, alpha));
        }
        for (int i = 0; i < CAT_NAMES.length; i++) {
            Area tab = tab(catalog, i);
            boolean chosen = activeFilter == i;
            boolean hovered = tab.contains(mouseX, mouseY);
            if (chosen || hovered) {
                int fill = chosen ? ColorUtil.withAlpha(accent, 36) : 0x10FFFFFF;
                Render2D.drawRoundedRect(context, tab.x, tab.y, tab.w, tab.h, 6, fade(fill, alpha));
            }
            if (rail) {
                if (chosen) Render2D.drawRoundedRect(context, tab.x, tab.y + 6, 1.8f, tab.h - 12, .9f, fade(accent, alpha));
                ClientFont.drawScaled(context, CAT_NAMES[i], tab.x + 8, tab.y + tab.h / 2 - 5, .96f,
                        ClientFont.SF_MEDIUM, fade(chosen || hovered ? 0xFFFFFFFF : 0xFFACB6C7, alpha));
                if (i > 0 && equipped(mod.selected(CAT_KEYS[i]))) {
                    Render2D.drawRoundedRect(context, tab.x + tab.w - 9, tab.y + tab.h/2 - 1.6f, 3.2f, 3.2f, 1.6f, fade(accent, alpha));
                }
                continue;
            }
            float size = Math.min(1f, (tab.w - 4f) / ClientFont.getWidth(CAT_NAMES[i], ClientFont.SF_MEDIUM));
            ClientFont.drawCenteredScaled(context, CAT_NAMES[i], tab.x + tab.w / 2, tab.y + tab.h / 2, size,
                    ClientFont.SF_MEDIUM, fade(chosen || hovered ? 0xFFFFFFFF : 0xFFB5BECB, alpha));
        }
        Render2D.enableScissor(context, catalog.x, gridTop, catalog.x + catalog.w, gridBottom);
        ScreenRectangle clip = new ScreenRectangle((int) catalog.x, (int) gridTop, (int) catalog.w, (int) gridHeight).transformAxisAligned(context.pose());
        float sectionY = gridTop - scrollOffset;
        for (Section section : sections) {
            float sectionBottom = sectionY + sectionHeight(catalog, section);
            if (sectionBottom > gridTop && sectionY < gridBottom) {
                ClientFont.draw(context, section.name, catalog.x + 2, sectionY + 7, ClientFont.SF_BOLD, fade(0xFFF3F5FC, alpha));
                float countX = catalog.x + 8 + ClientFont.getWidth(section.name, ClientFont.SF_BOLD);
                ClientFont.drawScaled(context, Integer.toString(section.cards.size()), countX, sectionY + 8,
                        0.9f, ClientFont.SF_MEDIUM, fade(0xFFA8B2C4, alpha));
                String selected = mod.selected(section.key);
                if (equipped(selected)) {
                    Area remove = remove(catalog, sectionY);
                    var color = remove.contains(mouseX, mouseY) && mouseY >= gridTop && mouseY < gridBottom ? Theme.TEXT_TITLE : Theme.TEXT_SUB;
                    ClientFont.drawCenteredScaled(context, "Снять", remove.x + remove.w / 2, remove.y + remove.h / 2, 0.93f, ClientFont.SF_MEDIUM, fade(color, alpha));
                }

                for (int i = 0; i < section.cards.size(); i++) {
                    Area bounds = card(catalog, sectionY, i);
                    if (bounds.y + bounds.h < gridTop || bounds.y > gridBottom) continue;
                    Card item = section.cards.get(i);
                    drawCard(context, item, bounds, clip, item.id.equalsIgnoreCase(selected),
                            mouseY >= gridTop && mouseY < gridBottom && bounds.contains(mouseX, mouseY), alpha, accent);
                }
            }
            sectionY = sectionBottom;
        }
        Render2D.disableScissor(context);

        if (maxScroll > 0) {
            float thumb = Math.max(13, gridHeight * gridHeight / contentHeight);
            float thumbY = gridTop + (gridHeight - thumb) * scrollOffset / maxScroll;
            Render2D.drawRoundedRect(context, x + mainW - 1.5f, thumbY, 1.5f, thumb, 0.75f, 0x38FFFFFF);
        }

        Area reset = resetAll(catalog);
        int equippedCount = equippedCount(mod);
        ClientFont.drawScaled(context, "Надето  " + equippedCount + " / " + (CAT_KEYS.length - 1),
                catalog.x + 2, reset.y + 5, 0.95f, ClientFont.SF_MEDIUM, fade(0xFFBAC4D3, alpha));
        if (equippedCount > 0) {
            button(context, reset, "Снять всё", mouseX, mouseY, alpha);
        }

        float cx = preview.x + preview.w / 2;
        float cy = preview.y + preview.h / 2;
        int top = fade(ColorUtil.lerp(0xFF101522, accent, 0.085f), alpha);
        int bottom = fade(0xFF090C13, alpha);
        Render2D.drawGradientRect(context, preview.x, y, preview.w, h, 12, top, top, bottom, bottom);
        Render2D.drawRoundedOutline(context, preview.x, y, preview.w, h, 12, 0.65f, fade(0x21FFFFFF, alpha));
        Area resetView = resetView(preview);
        if (preview.w >= 130) {
            ClientFont.draw(context, "Примерка", preview.x + 10, y + 11, ClientFont.SF_BOLD, fade(0xFFF5F7FF, alpha));
        }
        button(context, resetView, "Сброс", mouseX, mouseY, alpha);
        float boxH = h - 58;
        float boxW = preview.w - 12;
        float centerX = cx;
        float centerY = cy + 3;
        float baseSize = Math.min(boxH * 0.395f, boxW * 0.60f);
        if (equipped(mod.selected("wings"))) baseSize = Math.min(baseSize, boxW * 0.39f);
        if (mc.player != null && baseSize > 4f) {
            Render2D.drawCircleShadow(context, cx, centerY, baseSize * 0.32f, baseSize * 0.55f,
                    fade(ColorUtil.withAlpha(accent, 38), alpha));
            float floor = centerY + baseSize * .94f;
            Render2D.drawRoundedRect(context, cx - baseSize * .56f, floor - 3, baseSize * 1.12f, 6, 3, fade(0x7004070B, alpha));
            Render2D.drawRoundedOutline(context, cx - baseSize * .56f, floor - 3, baseSize * 1.12f, 6, 3, .65f,
                    fade(ColorUtil.withAlpha(accent, 84), alpha));
            Render2D.enableScissor(context, cx - boxW / 2, centerY - boxH / 2, cx + boxW / 2, centerY + boxH / 2);

            Matrix3x2f mat = Render2D.getMatrix(context);
            float actualCenterX = centerX;
            float actualCenterY = centerY;
            float matrixScale = 1.0f;
            if (mat != null) {
                actualCenterX = (mat.m00 * centerX) + (mat.m10 * centerY) + mat.m20;
                actualCenterY = (mat.m01 * centerX) + (mat.m11 * centerY) + mat.m21;
                matrixScale = (float) Math.hypot(mat.m00, mat.m01);
            }
            int scaledBaseSize = (int) Math.round(baseSize * matrixScale);

            int x1 = Math.round(actualCenterX - boxW * matrixScale * 0.5f);
            int y1 = Math.round(actualCenterY - boxH * matrixScale * 0.5f);
            int x2 = Math.round(actualCenterX + boxW * matrixScale * 0.5f);
            int y2 = Math.round(actualCenterY + boxH * matrixScale * 0.5f);

            updateTurn();
            // Rotate the preview state only. The inventory mouse helper limits body yaw to ~31 degrees.
            var renderer = mc.getEntityRenderDispatcher().getRenderer(mc.player);
            var state = renderer.createRenderState(mc.player, 1f);
            state.shadowPieces.clear();
            state.outlineColor = 0;
            if (state instanceof LivingEntityRenderState living) {
                living.bodyRot = 180f + playerYaw;
                living.yRot = 0f;
                living.xRot = -playerPitch * .45f;
                living.boundingBoxHeight /= living.scale;
                living.boundingBoxWidth /= living.scale;
                living.scale = 1f;
            }
            Quaternionf pitch = new Quaternionf().rotateX((float) Math.toRadians(playerPitch * .45f));
            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI).mul(pitch);
            Vector3f offset = new Vector3f(0, state.boundingBoxHeight * .5f + .0625f, 0);
            context.entity(state, scaledBaseSize, offset, pose, pitch, x1, y1, x2, y2);

            Render2D.disableScissor(context);
        }

        else if (mc.player == null) {
            ClientFont.drawCenteredScaled(context, "Войдите в мир", cx, cy, 0.9f, ClientFont.SF_MEDIUM, fade(0xFFBBC6D7, alpha));
        }
        String hint = "ЛКМ  ·  Вращать модель";
        ClientFont.drawCenteredScaled(context, hint, cx, y + h - 13, 0.88f, ClientFont.SF_MEDIUM, fade(0xFFB6C0D3, alpha));
    }

    private static int fade(int color, float alpha) {
        return ColorUtil.withAlphaFloat(color, alpha);
    }

    private static void button(GuiGraphicsExtractor context, Area a, String label, float mx, float my, float alpha) {
        boolean hover = a.contains(mx, my);
        Render2D.drawRoundedRect(context, a.x, a.y, a.w, a.h, 5, fade(hover ? 0x30FFFFFF : 0x14FFFFFF, alpha));
        ClientFont.drawCenteredScaled(context, label, a.x + a.w / 2, a.y + a.h / 2, 0.92f,
                ClientFont.SF_MEDIUM, fade(hover ? 0xFFFFFFFF : 0xFFD8DFED, alpha));
    }

    public static boolean mouseClicked(float x, float y, float w, float h, double mouseX, double mouseY, int button) {
        if (button != 0) return false;

        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null) return false;

        float rightPaneW = previewWidth(w);
        float mainW = w - rightPaneW - 10f;
        Area preview = new Area(x + w - rightPaneW, y, rightPaneW, h);

        if (preview.contains(mouseX, mouseY)) {
            if (resetView(preview).contains(mouseX, mouseY)) {
                faceCategory();
                GuiSoundManager.playClick();
                return true;
            }

            isDraggingPlayer = true;
            lastDragMouseX = (float) mouseX;
            lastDragMouseY = (float) mouseY;
            return true;
        }


        Area catalog = catalogArea(x, y, mainW, h);

        for (int i = 0; i < CAT_NAMES.length; i++) {
            if (tab(catalog, i).contains(mouseX, mouseY)) {
                boolean wasBack = "backpacks".equals(CAT_KEYS[activeFilter]);
                activeFilter = i;
                if (wasBack || "backpacks".equals(CAT_KEYS[i])) faceCategory();
                scrollOffset = targetScroll = 0;
                GuiSoundManager.playClick();
                return true;
            }
        }

        if (!catalog.contains(mouseX, mouseY)) return false;
        if (resetAll(catalog).contains(mouseX, mouseY) && equippedCount(mod) > 0) {
            mod.clearAll();
            GuiSoundManager.playClick();
            return true;
        }

        float gridTop = gridTop(catalog);
        if (mouseY < gridTop || mouseY >= gridBottom(catalog)) return false;
        float sectionY = gridTop - scrollOffset;
        for (Section section : sections()) {
            String selected = mod.selected(section.key);
            if (equipped(selected) && remove(catalog, sectionY).contains(mouseX, mouseY)) {
                mod.clearSlot(section.key);
                GuiSoundManager.playClick();
                return true;
            }

            for (int i = 0; i < section.cards.size(); i++) {
                if (!card(catalog, sectionY, i).contains(mouseX, mouseY)) continue;
                Card item = section.cards.get(i);
                if (item.id.equalsIgnoreCase(selected)) {
                    mod.clearSlot(section.key);
                } else {
                    mod.select(section.key, item.id);
                }
                GuiSoundManager.playClick();
                return true;
            }
            sectionY += sectionHeight(catalog, section);
        }

        return false;
    }

    private static List<Section> sections() {
        CosmeticsManager manager = CosmeticsManager.getInstance();
        manager.ensureIndex();
        List<Section> result = new ArrayList<>();
        int start = activeFilter == 0 ? 1 : activeFilter;
        int end = activeFilter == 0 ? CAT_KEYS.length : activeFilter + 1;
        for (int i = start; i < end; i++) {
            String key = CAT_KEYS[i];
            List<Card> cards = new ArrayList<>();
            switch (key) {
                case "swords" -> {
                    for (SwordStyle style : SwordStyle.values()) {
                        if (style != SwordStyle.NONE) cards.add(new Card(style.getName(), style.getName(), style));
                    }
                }
                case "watches" -> {
                    for (WatchStyle style : WatchStyle.values()) {
                        if (style != WatchStyle.NONE) cards.add(new Card(style.getName(), style.getName(), style));
                    }
                }
                default -> {
                    for (CosmeticsManager.Asset asset : manager.getCategoryAssets(key, "")) {
                        cards.add(new Card(asset.id(), asset.displayName(), asset));
                    }
                }
            }
            if (!cards.isEmpty()) result.add(new Section(key, CAT_NAMES[i], cards));
        }
        return result;
    }

    private static void drawCard(GuiGraphicsExtractor context, Card item, Area bounds, ScreenRectangle clip, boolean selected,
                                 boolean hovered, float alpha, int accent) {
        float x = bounds.x, y = bounds.y, w = bounds.w;
        float cx = x + w / 2f, cy = y + 24f;
        int fill = selected ? ColorUtil.lerp(0xFF141A24, accent, 0.16f) : hovered ? 0xFF252D39 : 0xFF181E27;
        int bottom = selected ? ColorUtil.lerp(0xFF0F131B, accent, .06f) : 0xFF0F141C;
        Render2D.drawGradientRect(context, x, y, w, bounds.h, 9, fade(fill,alpha), fade(fill,alpha), fade(bottom,alpha), fade(bottom,alpha));
        int border = selected ? ColorUtil.withAlpha(accent,180) : hovered ? 0x45FFFFFF : 0x10FFFFFF;
        Render2D.drawRoundedOutline(context, x, y, w, bounds.h, 9, selected ? .9f : .5f, fade(border, alpha));
        if (selected) {
            Render2D.drawRoundedRect(context, x + w - 16, y + 4, 12, 12, 6, fade(accent, alpha));
            Draw2DProcessor.INSTANCE.a(Render2D.getMatrix(context), DynamicGuiTextures.getCheckmark(10),
                    x + w - 15, y + 5, 10, 10, 0f, fade(0xFF0C1119, alpha));
        }
        float size = Math.min(hovered ? 40f : 37f, w - 12);
        float iconX = cx - size / 2, iconY = cy - size / 2;
        switch (item.preview) {
            case SwordStyle sword -> {
                if (sword.getIcon() != null) {
                    IconRenderer.drawTextureScaled(context, sword.getIcon(), iconX, iconY, size, size, 64, 64, fade(0xFFFFFFFF, alpha));
                }
            }
            case WatchStyle watch -> renderWatchCardPreview(context, watch, cx, cy, selected);
            case CosmeticsManager.Asset asset -> CosmeticsManager.getInstance()
                    .renderGuiPreview(context, asset.id(), iconX, iconY, size, alpha, clip);
            default -> throw new IllegalStateException("Unknown cosmetic preview");
        }
        float textWidth = w - 8;
        String name = item.title;
        int textColor = fade(selected || hovered ? 0xFFFFFFFF : 0xFFE0E6F0, alpha);
        if (ClientFont.getWidth(name, ClientFont.SF_MEDIUM) * 0.94f > textWidth && name.contains(" ")) {
            int split = name.indexOf(' ', name.length() / 2);
            if (split < 0) split = name.lastIndexOf(' ');
            drawName(context, name.substring(0, split), cx, y + 51, textWidth, textColor);
            drawName(context, name.substring(split + 1), cx, y + 61, textWidth, textColor);
        } else {
            drawName(context, name, cx, y + 56, textWidth, textColor);
        }
    }

    private static void drawName(GuiGraphicsExtractor context, String text, float cx, float cy, float width, int color) {
        float scale = Math.min(0.9f, width / Math.max(1, ClientFont.getWidth(text, ClientFont.SF_MEDIUM)));
        ClientFont.drawCenteredScaled(context, text, cx, cy, scale, ClientFont.SF_MEDIUM, color);
    }

    private static float previewWidth(float w) {
        return Math.min(170f, Math.min(w * .40f, Math.max(128f, w * .295f)));
    }

    private static Area resetView(Area preview) {
        return new Area(preview.x + preview.w - 53, preview.y + 7, 46, 18);
    }

    private static Area catalogArea(float x, float y, float w, float h) {
        return w >= 346 && h >= 212 ? new Area(x + 84, y, w - 84, h, true) : new Area(x,y,w,h);
    }

    private static boolean hasRail(Area catalog) {
        return catalog.rail;
    }

    private static int tabsPerRow(Area catalog) {
        return catalog.w >= 350 ? 8 : 4;
    }

    private static Area tab(Area catalog, int index) {
        if (hasRail(catalog)) {
            float step = Math.min(27, (catalog.h - 22) / CAT_NAMES.length);
            return new Area(catalog.x - 84, catalog.y + 21 + index * step, 72, step - 3);
        }
        int n = tabsPerRow(catalog);
        float width = (catalog.w - 2 * (n - 1)) / n;
        return new Area(catalog.x + index % n * (width + 2), catalog.y + index / n * (TAB_H + 2), width, TAB_H);
    }

    private static float gridTop(Area catalog) {
        if (hasRail(catalog)) return catalog.y;
        return catalog.y + (CAT_NAMES.length / tabsPerRow(catalog)) * (TAB_H + 2) + 2;
    }

    private static float gridBottom(Area catalog) {
        return catalog.y + catalog.h - 24;
    }

    private static Area resetAll(Area catalog) {
        return new Area(catalog.x + catalog.w - 60, gridBottom(catalog) + 5, 60, 19);
    }

    private static Area remove(Area catalog, float sectionY) {
        return new Area(catalog.x + catalog.w - 45, sectionY, 41, SECTION_H);
    }

    private static int columns(Area catalog) {
        return Math.clamp((int) ((catalog.w - 5 + GAP) / (65 + GAP)), 1, 6);
    }

    private static Area card(Area catalog, float sectionY, int index) {
        int n = columns(catalog);
        float width = (catalog.w - 5 - (n - 1) * GAP) / n;
        return new Area(catalog.x + index % n * (width + GAP), sectionY + SECTION_H + index / n * (CARD_H + GAP), width, CARD_H);
    }

    private static float sectionHeight(Area catalog, Section section) {
        int n = columns(catalog);
        return SECTION_H + ((section.cards.size() + n - 1) / n) * (CARD_H + GAP);
    }

    private static boolean equipped(String id) {
        return id != null && !id.isEmpty() && !"None".equalsIgnoreCase(id);
    }

    private static int equippedCount(CosmeticsModule mod) {
        int count = 0;
        for (int i = 1; i < CAT_KEYS.length; i++) {
            if (equipped(mod.selected(CAT_KEYS[i]))) count++;
        }
        return count;
    }

    public static void mouseReleased() {
        isDraggingPlayer = false;
    }

    public static boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && isDraggingPlayer) {
            isDraggingPlayer = false;
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mouseX, double mouseY) {
        if (isDraggingPlayer) {
            float dx = (float) mouseX - lastDragMouseX;
            float dy = (float) mouseY - lastDragMouseY;
            turnStart = 0;
            playerYaw = (playerYaw + dx * 1.5f) % 360f;
            playerPitch = Math.clamp(playerPitch + dy * 1.5f, -45.0f, 45.0f);
            lastDragMouseX = (float) mouseX;
            lastDragMouseY = (float) mouseY;
            return true;
        }
        return false;
    }

    public static boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return mouseDragged(mouseX, mouseY);
    }

    public static boolean mouseScrolled(double mouseX, double mouseY, double amount, float contentX, float contentY, float contentW, float contentH) {
        Area catalog = catalogArea(contentX, contentY, contentW - previewWidth(contentW) - 10, contentH);
        if (!catalog.contains(mouseX, mouseY) || mouseY < gridTop(catalog) || mouseY >= gridBottom(catalog)) return false;
        targetScroll -= (float) (amount * (CARD_H + GAP) * 0.65f);
        targetScroll = Math.clamp(targetScroll, 0.0f, maxScroll);
        return true;
    }

    private static void renderWatchCardPreview(GuiGraphicsExtractor context, WatchStyle watch, float cx, float cy, boolean isSelected) {
        float strapW = 10.0f;
        float strapH = 34.0f;
        float strapX = cx - strapW * 0.5f;
        float strapY = cy - strapH * 0.5f;

        Render2D.drawRoundedRect(context, strapX, strapY, strapW, strapH, 3.5f, 0xFF353945);
        if (watch.getTexture() != null) {
            context.pose().pushMatrix();
            context.pose().translate(cx, cy);
            context.pose().rotate((float) (Math.PI * 0.5));
            context.blit(RenderPipelines.GUI_TEXTURED, watch.getTexture(), (int) (-strapH * 0.5f), (int) (-strapW * 0.5f), 0.0f, 64.0f, (int) strapH, (int) strapW, 64, 32, 128, 128, 0xEEFFFFFF);
            context.pose().popMatrix();
        }
        Render2D.drawRoundedOutline(context, strapX, strapY, strapW, strapH, 3.5f, 0.6f, isSelected ? Theme.ACCENT : 0x33FFFFFF);

        float dialSize = 26.0f;
        float dialX = cx - dialSize * 0.5f;
        float dialY = cy - dialSize * 0.5f;

        Render2D.drawCircleShadow(context, cx, cy, dialSize * 0.44f, 6.0f, 0x55000000);
        if (watch.getTexture() != null) {
            context.blit(RenderPipelines.GUI_TEXTURED, watch.getTexture(), (int) dialX, (int) dialY, 0.0f, 0.0f, (int) dialSize, (int) dialSize, 64, 64, 128, 128, 0xFFFFFFFF);
        }

        float hrAngle = (float) Math.toRadians(WatchClockDriver.getHourAngle() - 90.0f);
        float minAngle = (float) Math.toRadians(WatchClockDriver.getMinuteAngle() - 90.0f);
        float secAngle = (float) Math.toRadians(WatchClockDriver.getSecondAngle() - 90.0f);

        Render2D.drawCircle(context, cx, cy, 1.8f, 0xFFE0E0E0);
        float hrLen = 5.4f;
        float minLen = 7.2f;
        float secLen = 14.0f;
        Render2D.drawLine(context, cx, cy, cx + (float) Math.cos(hrAngle) * hrLen, cy + (float) Math.sin(hrAngle) * hrLen, 0xFFFFFFFF, 1.4f);
        Render2D.drawLine(context, cx, cy, cx + (float) Math.cos(minAngle) * minLen, cy + (float) Math.sin(minAngle) * minLen, 0xFFFFFFFF, 1.0f);
        Render2D.drawLine(context, cx, cy, cx + (float) Math.cos(secAngle) * secLen, cy + (float) Math.sin(secAngle) * secLen, 0xFFFF4444, 0.8f);
    }

}
