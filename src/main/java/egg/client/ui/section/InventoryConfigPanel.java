package egg.client.ui.section;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.config.ConfigManager;
import egg.client.inventory.InventoryLayoutManager;
import egg.client.inventory.InventoryPreset;
import egg.client.inventory.InventorySlotRule;
import egg.client.module.Category;
import egg.client.module.ModuleManager;
import egg.client.module.player.InventorySorter;
import egg.client.render.GuiOverlays;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.font.ClientFont;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.FrostedSurface;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.GuiSoundManager;


import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public class InventoryConfigPanel {
    private static final Identifier ICON_EYE = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_eye.png");
    private static final Identifier ICON_DOWNLOAD = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_download.png");
    private static final Identifier ICON_EDIT = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_edit.png");
    private static final Identifier ICON_TRASH = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_trash.png");

    private static final float COL_GAP = 8.0f;
    private static final float BOTTOM_H = 24.0f;
    private static final float BOTTOM_GAP = 8.0f;
    private static final float ROW_H = 33.0f;
    private static final float ROW_GAP = 4.0f;

    private static InventoryPreset previewPreset;
    private static InventoryPreset renamingPreset;
    private static StringBuilder renameBuffer = new StringBuilder();
    private static final StringBuilder nameInputBuffer = new StringBuilder();
    private static boolean nameInputFocused = false;
    private static long lastCaretBlink = 0L;

    private static float scrollOffset;
    private static float targetScroll;
    private static float maxScroll;

    private record Bounds(float x, float y, float w, float h) {
        float centerX() { return x + w * 0.5f; }
        float centerY() { return y + h * 0.5f; }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void clip(GuiGraphicsExtractor context) {
            Render2D.enableScissor(context, x, y, x + w, y + h);
        }
    }

    private record Layout(
            Bounds leftCard,
            Bounds leftList,
            Bounds rightCard,
            float slotSize,
            float slotGap,
            Bounds[] slots,
            Bounds inputBox,
            Bounds saveBtn,
            Bounds toggleBtn
    ) {}

    private record RowBounds(Bounds row, Bounds loadBtn, Bounds editBtn, Bounds deleteBtn) {}

    private InventoryConfigPanel() {}

    public static void setDetailedPreset(InventoryPreset preset) {
        previewPreset = preset;
    }

    public static InventoryPreset getDetailedPreset() {
        return previewPreset;
    }

    public static boolean isTyping() {
        return nameInputFocused || renamingPreset != null;
    }

    public static void render(GuiGraphicsExtractor context, float x, float y, float w, float h,
                              float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds area = new Bounds(x, y, w, h);
        if (!area.contains(mouseX, mouseY)) {
            mouseX = Float.NaN;
            mouseY = Float.NaN;
        }

        InventoryLayoutManager manager = InventoryLayoutManager.getInstance();
        List<InventoryPreset> presets = manager.getPresets();
        if (previewPreset == null || !presets.contains(previewPreset)) {
            previewPreset = manager.getActivePreset();
        }
        if (renamingPreset != null && !presets.contains(renamingPreset)) {
            renamingPreset = null;
        }

        Layout layout = computeLayout(area);
        renderLeftCard(context, layout, manager, presets, mouseX, mouseY, alpha, blurred);
        renderRightCard(context, layout, manager, mouseX, mouseY, alpha, blurred);
        renderBottomBar(context, layout, mouseX, mouseY, alpha);
    }

    private static void renderLeftCard(GuiGraphicsExtractor context, Layout layout, InventoryLayoutManager manager,
                                       List<InventoryPreset> presets, float mouseX, float mouseY,
                                       float alpha, boolean blurred) {
        Bounds card = layout.leftCard;
        float hdrCy = card.y + 11;
        drawTextCenteredY(context, Fonts.b, "Наборы", card.x + 5, hdrCy, 11,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        String countLabel = Integer.toString(presets.size());
        drawTextCenteredY(context, Fonts.sfRegular, countLabel, card.x + card.w - 6 - Fonts.sfRegular.a(countLabel, 10), hdrCy, 10,
                ColorUtil.withAlphaFloat(Theme.TEXT_SUB, alpha));
        Bounds list = layout.leftList;
        float contentH = Math.max(0.0f, presets.size() * (ROW_H + ROW_GAP) - ROW_GAP);
        maxScroll = Math.max(0.0f, contentH - list.h);
        targetScroll = Math.clamp(targetScroll, 0.0f, maxScroll);
        scrollOffset += (targetScroll - scrollOffset) * 0.25f;
        scrollOffset = Math.clamp(scrollOffset, 0.0f, maxScroll);

        if (presets.isEmpty()) {
            drawTextCentered(context, Fonts.sfRegular, "Сохраните первый набор", list.centerX(), list.centerY(), 10.5f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
            return;
        }

        float rowMouseX = list.contains(mouseX, mouseY) ? mouseX : Float.NaN;
        float rowMouseY = list.contains(mouseX, mouseY) ? mouseY : Float.NaN;

        InventoryPreset active = manager.getActivePreset();
        list.clip(context);
        try {
            for (int i = 0; i < presets.size(); i++) {
                float ry = list.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < list.y || ry > list.y + list.h) continue;
                RowBounds rb = rowBounds(list, ry);
                renderPresetRow(context, rb, presets.get(i), presets.get(i) == previewPreset,
                        presets.get(i) == active, rowMouseX, rowMouseY, alpha);
            }
        } finally {
            Render2D.disableScissor(context);
        }
    }

    private static void renderPresetRow(GuiGraphicsExtractor context, RowBounds rb, InventoryPreset preset,
                                        boolean selected, boolean active, float mouseX, float mouseY, float alpha) {
        Bounds row = rb.row;
        boolean hovered = row.contains(mouseX, mouseY);
        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, .25f);
        int start = selected ? ColorUtil.withAlpha(accent, 38) : hovered ? 0x19FFFFFF : 0x09FFFFFF;
        int end = selected ? ColorUtil.withAlpha(accent, 12) : hovered ? 0x0FFFFFFF : 0x05FFFFFF;
        int left = ColorUtil.withAlphaFloat(start, alpha), right = ColorUtil.withAlphaFloat(end, alpha);
        Render2D.drawGradientRect(context, row.x, row.y, row.w, row.h, 7, left, right, right, left);
        if (selected) Render2D.drawRoundedRect(context, row.x, row.y + 7, 2, row.h - 14, 1, ColorUtil.withAlphaFloat(accent, alpha));
        int dot = active ? 0xFF76E6B9 : 0x50687993;
        Render2D.drawRoundedRect(context, row.x + 8, row.centerY() - 2, 4, 4, 2, ColorUtil.withAlphaFloat(dot, alpha));
        float textX = row.x + 18;
        float maxTextW = Math.max(12, rb.loadBtn.x - textX - 3);
        float titleCy = row.y + 10.5f;
        float subCy = row.y + 22.5f;

        if (renamingPreset == preset) {
            String editStr = renameBuffer.toString();
            String disp = trimMsdf(editStr, Fonts.b, 10.5f, maxTextW - 4.0f);
            drawTextCenteredY(context, Fonts.b, disp, textX, titleCy, 10.5f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = Fonts.b.a(disp, 10.5f);
                Render2D.drawRoundedRect(context, textX + cw + 1.0f, titleCy - 4.5f, 1.0f, 9.0f, 0.5f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        } else {
            String displayName = trimMsdf(cleanPresetName(preset.getName()), Fonts.b, 10.5f, maxTextW);
            drawTextCenteredY(context, Fonts.b, displayName, textX, titleCy, 10.5f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        }

        int count = countItems(preset);
        String itemsLabel = active ? "Активен  ·  " + count + "/41" : formatItemCount(count);
        drawTextCenteredY(context, Fonts.sfRegular, trimMsdf(itemsLabel, Fonts.sfRegular, 8.8f, maxTextW),
                textX, subCy, 8.8f, ColorUtil.withAlphaFloat(active ? 0xFF88DCC0 : Theme.TEXT_SUB, alpha));

        boolean loadHov = rb.loadBtn.contains(mouseX, mouseY);
        int loadBg = loadHov
                ? ColorUtil.rgba(255, 255, 255, Math.round(32 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(14 * alpha));
        int loadBorder = loadHov
                ? ColorUtil.rgba(255, 255, 255, Math.round(50 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, rb.loadBtn.x, rb.loadBtn.y, rb.loadBtn.w, rb.loadBtn.h, 4.5f, loadBg);
        Render2D.drawRoundedOutline(context, rb.loadBtn.x, rb.loadBtn.y, rb.loadBtn.w, rb.loadBtn.h, 4.5f, 0.7f, loadBorder);
        int loadCol = ColorUtil.withAlphaFloat(loadHov ? 0xFFFFFFFF : Theme.TEXT_SUB, alpha);
        IconRenderer.drawTextureCentered(context, ICON_DOWNLOAD, rb.loadBtn.centerX(), rb.loadBtn.centerY(), 8.5f, loadCol);

        boolean editHov = rb.editBtn.contains(mouseX, mouseY);
        if (editHov || renamingPreset == preset) {
            Render2D.drawRoundedRect(context, rb.editBtn.x, rb.editBtn.y, rb.editBtn.w, rb.editBtn.h, 4.5f,
                    ColorUtil.rgba(255, 255, 255, Math.round((renamingPreset == preset ? 32 : 22) * alpha)));
        }
        int editCol = ColorUtil.withAlphaFloat((editHov || renamingPreset == preset) ? Theme.TEXT_TITLE : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_EDIT, rb.editBtn.centerX(), rb.editBtn.centerY(), 8.5f, editCol);

        boolean delHov = rb.deleteBtn.contains(mouseX, mouseY);
        if (delHov) {
            Render2D.drawRoundedRect(context, rb.deleteBtn.x, rb.deleteBtn.y, rb.deleteBtn.w, rb.deleteBtn.h, 4.5f,
                    ColorUtil.rgba(235, 85, 95, Math.round(48 * alpha)));
        }
        int delCol = ColorUtil.withAlphaFloat(delHov ? 0xFFFF8890 : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_TRASH, rb.deleteBtn.centerX(), rb.deleteBtn.centerY(), 8.5f, delCol);
    }

    private static void renderRightCard(GuiGraphicsExtractor context, Layout layout, InventoryLayoutManager manager,
                                        float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds card = layout.rightCard;
        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, .28f);
        int top = ColorUtil.withAlphaFloat(ColorUtil.lerp(0xFF111721, accent, .045f), alpha);
        int bottom = ColorUtil.withAlphaFloat(0xFF0D1119, alpha);
        Render2D.drawGradientRect(context, card.x, card.y, card.w, card.h, 10, top, top, bottom, bottom);
        Render2D.drawRoundedOutline(context, card.x, card.y, card.w, card.h, 10, .6f, ColorUtil.withAlphaFloat(0x19FFFFFF, alpha));
        String title = previewPreset == null ? "Раскладка" : cleanPresetName(previewPreset.getName());
        String status = previewPreset == null ? "" : (previewPreset == manager.getActivePreset() ? "Активен" : "Просмотр");
        drawTextCenteredY(context, Fonts.b, trimMsdf(title, Fonts.b, 11, card.w - 90), layout.slots[39].x, card.y + 14, 11,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        drawTextCenteredY(context, Fonts.sfRegular, status, card.x + card.w - 11 - Fonts.sfRegular.a(status, 9.5f),
                card.y + 14, 9.5f, ColorUtil.withAlphaFloat(previewPreset == manager.getActivePreset() ? 0xFF88DCC0 : Theme.TEXT_SUB, alpha));
        Bounds off = layout.slots[40];
        String hand = "Вторая рука";
        drawTextCenteredY(context, Fonts.sfRegular, hand, off.x - 6 - Fonts.sfRegular.a(hand, 8.5f),
                off.centerY(), 8.5f, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
        Minecraft client = Minecraft.getInstance();
        Inventory playerInv = client.player == null ? null : client.player.getInventory();
        int hoveredSlot = -1;
        boolean hoveredAvailable = false;

        card.clip(context);
        try {
            for (int id = 0; id < layout.slots.length; id++) {
                Bounds slot = layout.slots[id];
                boolean hovered = slot.contains(mouseX, mouseY);
                InventorySlotRule rule = previewPreset == null ? null : previewPreset.getRule(id);
                ItemStack stack = rule == null ? ItemStack.EMPTY : rule.getDisplayStack();
                boolean occupied = !stack.isEmpty();

                boolean hotbar = id < 9;
                int fill = hovered ? ColorUtil.withAlpha(accent, 62) : hotbar ? ColorUtil.withAlpha(accent, 23)
                        : occupied ? 0x16FFFFFF : 0x09000000;
                int outline = hovered ? ColorUtil.withAlpha(accent, 190) : hotbar ? ColorUtil.withAlpha(accent, 54)
                        : occupied ? 0x1BFFFFFF : 0x12FFFFFF;
                Render2D.drawRoundedRect(context, slot.x, slot.y, slot.w, slot.h, 5, ColorUtil.withAlphaFloat(fill, alpha));
                Render2D.drawRoundedOutline(context, slot.x, slot.y, slot.w, slot.h, 5, .65f, ColorUtil.withAlphaFloat(outline, alpha));
                if (!occupied && hotbar) drawTextCentered(context, Fonts.sfRegular, Integer.toString(id + 1),
                        slot.centerX(), slot.centerY(), 9, ColorUtil.withAlphaFloat(0x709CA9C0, alpha));
                if (occupied) {
                    int ix = Math.round(slot.centerX() - 8.0f);
                    int iy = Math.round(slot.centerY() - 8.0f);
                    context.item(stack, ix, iy);
                    context.itemDecorations(client.font, stack, ix, iy);
                    if (hovered) {
                        hoveredSlot = id;
                        hoveredAvailable = hasItem(playerInv, rule);
                    }
                }
            }
        } finally {
            Render2D.disableScissor(context);
        }

        if (hoveredSlot >= 0 && previewPreset != null) {
            int slotId = hoveredSlot;
            boolean available = hoveredAvailable;
            InventorySlotRule rule = previewPreset.getRule(slotId);
            GuiOverlays.defer(context, () -> renderTooltip(context, rule, slotId, available, mouseX, mouseY, alpha));
        }
    }

    private static void renderBottomBar(GuiGraphicsExtractor context, Layout layout, float mouseX, float mouseY, float alpha) {
        Bounds input = layout.inputBox;
        boolean inputHov = input.contains(mouseX, mouseY);
        int inBg = nameInputFocused
                ? ColorUtil.rgba(28, 32, 44, Math.round(185 * alpha))
                : ColorUtil.rgba(19, 22, 31, Math.round(160 * alpha));
        int inBorder = nameInputFocused
                ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.72f * alpha)
                : inputHov
                        ? ColorUtil.rgba(210, 218, 234, Math.round(42 * alpha))
                        : ColorUtil.rgba(210, 218, 234, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, input.x, input.y, input.w, input.h, 6.0f, inBg);
        Render2D.drawRoundedOutline(context, input.x, input.y, input.w, input.h, 6.0f, 0.8f, inBorder);

        String raw = nameInputBuffer.toString();
        float maxInW = input.w - 16.0f;
        if (raw.isEmpty() && !nameInputFocused) {
            drawTextCenteredY(context, Fonts.sfRegular, "Название набора", input.x + 9.0f, input.centerY(), 10.0f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
        } else {
            String vis = trimMsdf(raw, Fonts.sfRegular, 10.2f, maxInW);
            drawTextCenteredY(context, Fonts.sfRegular, vis, input.x + 9.0f, input.centerY(), 10.2f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (nameInputFocused && ((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = Fonts.sfRegular.a(vis, 10.2f);
                Render2D.drawRoundedRect(context, input.x + 9.0f + cw + 1.0f, input.centerY() - 5.5f, 1.0f, 11.0f, 0.5f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        }

        Bounds save = layout.saveBtn;
        boolean saveHov = save.contains(mouseX, mouseY);
        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, saveHov ? .58f : .38f);
        Render2D.drawRoundedRect(context, save.x, save.y, save.w, save.h, 7, ColorUtil.withAlphaFloat(accent, alpha));
        drawTextCentered(context, Fonts.b, "Сохранить", save.centerX(), save.centerY(), 10,
                ColorUtil.withAlphaFloat(0xFF080D17, alpha));

        InventorySorter sorter = ModuleManager.getInstance().getModule(InventorySorter.class);
        boolean enabled = sorter != null && sorter.isEnabled();
        Bounds toggle = layout.toggleBtn;
        if (toggle.contains(mouseX, mouseY)) Render2D.drawRoundedRect(context, toggle.x, toggle.y, toggle.w, toggle.h,
                6, ColorUtil.withAlphaFloat(0x10FFFFFF, alpha));
        drawTextCenteredY(context, Fonts.b, "Сортировка", toggle.x + 6, toggle.centerY(), 10, ColorUtil.withAlphaFloat(Theme.TEXT_SUB, alpha));
        float tx = toggle.x + toggle.w - 30;
        Render2D.drawRoundedRect(context, tx, toggle.centerY()-6, 24, 12, 6, ColorUtil.withAlphaFloat(enabled ? accent : 0xFF323947, alpha));
        Render2D.drawRoundedRect(context, tx + (enabled ? 14 : 2), toggle.centerY()-4, 8, 8, 4,
                ColorUtil.withAlphaFloat(enabled ? 0xFF101722 : 0xFFADB7C8, alpha));
    }

    public static boolean mouseClicked(float x, float y, float w, float h, double mouseX, double mouseY, int button) {
        Bounds area = new Bounds(x, y, w, h);
        if ((button != 0 && button != 1) || !area.contains(mouseX, mouseY)) {
            nameInputFocused = false;
            commitRenameIfActive();
            return false;
        }

        Layout layout = computeLayout(area);
        InventoryLayoutManager manager = InventoryLayoutManager.getInstance();
        Minecraft client = Minecraft.getInstance();

        if (button == 0) {
            if (layout.inputBox.contains(mouseX, mouseY)) {
                commitRenameIfActive();
                nameInputFocused = true;
                lastCaretBlink = System.currentTimeMillis();
                GuiSoundManager.playSelect();
                return true;
            }
            nameInputFocused = false;

            if (layout.saveBtn.contains(mouseX, mouseY)) {
                commitRenameIfActive();
                saveCurrentWithName(manager, client);
                GuiSoundManager.playSelect();
                return true;
            }

            if (layout.toggleBtn.contains(mouseX, mouseY)) {
                commitRenameIfActive();
                InventorySorter sorter = ModuleManager.getInstance().getModule(InventorySorter.class);
                if (sorter != null) {
                    sorter.toggle();
                    ConfigManager.save();
                }
                GuiSoundManager.playSelect();
                return true;
            }
        }

        if (layout.leftList.contains(mouseX, mouseY) && button == 0) {
            List<InventoryPreset> presets = manager.getPresets();
            for (int i = 0; i < presets.size(); i++) {
                float ry = layout.leftList.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < layout.leftList.y || ry > layout.leftList.y + layout.leftList.h) continue;
                RowBounds rb = rowBounds(layout.leftList, ry);
                if (!rb.row.contains(mouseX, mouseY)) continue;

                InventoryPreset preset = presets.get(i);
                if (rb.deleteBtn.contains(mouseX, mouseY)) {
                    if (renamingPreset == preset) renamingPreset = null;
                    manager.setActivePreset(preset.getName());
                    manager.deleteCurrentPreset();
                    previewPreset = manager.getActivePreset();
                    updateSorter(false);
                } else if (rb.editBtn.contains(mouseX, mouseY)) {
                    if (renamingPreset == preset) {
                        commitRenameIfActive();
                    } else {
                        commitRenameIfActive();
                        renamingPreset = preset;
                        renameBuffer = new StringBuilder(cleanPresetName(preset.getName()));
                        lastCaretBlink = System.currentTimeMillis();
                    }
                    previewPreset = preset;
                } else if (rb.loadBtn.contains(mouseX, mouseY)) {
                    commitRenameIfActive();
                    previewPreset = preset;
                    manager.setActivePreset(preset.getName());
                    updateSorter(true);
                } else {
                    commitRenameIfActive();
                    previewPreset = preset;
                }
                GuiSoundManager.playSelect();
                return true;
            }
        }

        if (layout.rightCard.contains(mouseX, mouseY) && previewPreset != null) {
            commitRenameIfActive();
            for (int id = 0; id < layout.slots.length; id++) {
                if (!layout.slots[id].contains(mouseX, mouseY)) continue;
                if (button == 1) {
                    previewPreset.clearSlot(id);
                } else {
                    if (client.player == null) return false;
                    ItemStack cursor = client.player.containerMenu != null
                            ? client.player.containerMenu.getCarried() : ItemStack.EMPTY;
                    ItemStack stack = cursor.isEmpty() ? client.player.getMainHandItem() : cursor;
                    if (stack.isEmpty()) return false;
                    previewPreset.setRule(id, InventorySlotRule.fromStack(id, stack));
                }
                manager.save();
                GuiSoundManager.playSelect();
                return true;
            }
        }

        commitRenameIfActive();
        return false;
    }

    public static void finishEditing() {
        nameInputFocused = false;
        commitRenameIfActive();
    }

    public static boolean keyPressed(int key) {
        if (!nameInputFocused && renamingPreset == null) {
            return false;
        }
        lastCaretBlink = System.currentTimeMillis();
        if (key == InputConstants.KEY_ESCAPE) {
            nameInputFocused = false;
            renamingPreset = null;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (renamingPreset != null) {
                commitRenameIfActive();
            } else if (nameInputFocused) {
                saveCurrentWithName(InventoryLayoutManager.getInstance(), Minecraft.getInstance());
                nameInputFocused = false;
            }
            return true;
        }
        StringBuilder target = renamingPreset != null ? renameBuffer : nameInputBuffer;
        if (key == InputConstants.KEY_BACKSPACE && !target.isEmpty()) {
            target.setLength(target.offsetByCodePoints(target.length(), -1));
        } else if (key == InputConstants.KEY_V && (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL))) {
            appendNameText(Minecraft.getInstance().keyboardHandler.getClipboard());
        }
        return true;
    }

    public static boolean charTyped(String text) {
        if (!isTyping() || text == null || text.isEmpty()) {
            return false;
        }
        appendNameText(text);
        return true;
    }

    private static void appendNameText(String text) {
        StringBuilder target = renamingPreset != null ? renameBuffer : nameInputBuffer;
        int remaining = Math.max(0, 20 - target.codePointCount(0, target.length()));
        text.codePoints().filter(codePoint -> !Character.isISOControl(codePoint))
                .limit(remaining).forEach(target::appendCodePoint);
        lastCaretBlink = System.currentTimeMillis();
    }

    private static void saveCurrentWithName(InventoryLayoutManager manager, Minecraft client) {
        String name = nameInputBuffer.toString().trim();
        if (name.isEmpty()) {
            List<String> existing = manager.getPresetNames();
            int n = existing.size() + 1;
            while (existing.contains(Integer.toString(n))) n++;
            name = Integer.toString(n);
        }
        if (client.player != null) {
            manager.saveCurrentAsPreset(name, client.player.getInventory());
        } else {
            manager.createNewPreset(name);
        }
        previewPreset = manager.getActivePreset();
        nameInputBuffer.setLength(0);
        updateSorter(false);
    }

    private static void commitRenameIfActive() {
        if (renamingPreset == null) return;
        String nextName = renameBuffer.toString().trim();
        if (!nextName.isEmpty()) {
            InventoryLayoutManager manager = InventoryLayoutManager.getInstance();
            boolean conflict = false;
            for (InventoryPreset p : manager.getPresets()) {
                if (p != renamingPreset && p.getName().equalsIgnoreCase(nextName)) {
                    conflict = true;
                    break;
                }
            }
            if (!conflict) {
                renamingPreset.setName(nextName);
                manager.save();
                updateSorter(false);
            }
        }
        renamingPreset = null;
    }

    private static void updateSorter(boolean sort) {
        InventorySorter sorter = ModuleManager.getInstance().getModule(InventorySorter.class);
        if (sorter == null) return;
        sorter.updatePresetModes();
        if (sort) sorter.startSort();
    }

    private static Layout computeLayout(Bounds area) {
        float slotGap = area.w >= 410 ? 3f : 2f;
        float cardsH = area.h - BOTTOM_H - BOTTOM_GAP;
        float slotSize = Math.clamp(Math.min((area.w - 164 - 8*slotGap)/9, (cardsH - 51 - 2*slotGap)/5), 16f, 24f);
        float rightW = 9*slotSize + 8*slotGap + 20;
        float leftW = area.w - COL_GAP - rightW;
        Bounds leftCard = new Bounds(area.x, area.y, leftW, cardsH);
        Bounds leftList = new Bounds(area.x, area.y + 24, leftW, cardsH - 24);
        Bounds rightCard = new Bounds(area.x + leftW + COL_GAP, area.y, rightW, cardsH);
        float gridX = rightCard.x + 10;
        float armorY = rightCard.y + 27 + Math.max(0, cardsH - (51 + 5*slotSize + 2*slotGap)) / 2;
        float mainY = armorY + slotSize + 7;
        float hotbarY = mainY + 3*slotSize + 2*slotGap + 8;
        Bounds[] slots = new Bounds[41];
        float step = slotSize + slotGap;
        for (int col = 0; col < 9; col++) {
            float sx = gridX + col * step;
            for (int row = 0; row < 3; row++) {
                slots[9 + row * 9 + col] = new Bounds(sx, mainY + row * step, slotSize, slotSize);
            }
            slots[col] = new Bounds(sx, hotbarY, slotSize, slotSize);
        }
        slots[39] = new Bounds(gridX + 0 * step, armorY, slotSize, slotSize);
        slots[38] = new Bounds(gridX + 1 * step, armorY, slotSize, slotSize);
        slots[37] = new Bounds(gridX + 2 * step, armorY, slotSize, slotSize);
        slots[36] = new Bounds(gridX + 3 * step, armorY, slotSize, slotSize);
        slots[40] = new Bounds(gridX + 8 * step, armorY, slotSize, slotSize);

        float barY = area.y + cardsH + BOTTOM_GAP;
        Bounds toggleBtn = new Bounds(leftCard.x, barY, leftCard.w, BOTTOM_H);
        Bounds inputBox = new Bounds(rightCard.x, barY, rightW - 84, BOTTOM_H);
        Bounds saveBtn = new Bounds(rightCard.x + rightW - 78, barY, 78, BOTTOM_H);
        return new Layout(leftCard, leftList, rightCard, slotSize, slotGap, slots, inputBox, saveBtn, toggleBtn);
    }

    private static RowBounds rowBounds(Bounds list, float ry) {
        float btnH = 18.0f;
        float by = ry + (ROW_H - btnH) * 0.5f;
        float iconBtnW = 18.0f;
        float gap = 1.0f;
        float delX = list.x + list.w - 6.0f - iconBtnW;
        float editX = delX - gap - iconBtnW;
        float loadX = editX - gap - iconBtnW;
        return new RowBounds(
                new Bounds(list.x, ry, list.w, ROW_H),
                new Bounds(loadX, by, iconBtnW, btnH),
                new Bounds(editX, by, iconBtnW, btnH),
                new Bounds(delX, by, iconBtnW, btnH)
        );
    }

    private static int countItems(InventoryPreset preset) {
        int count = 0;
        for (int i = 0; i <= 40; i++) {
            InventorySlotRule r = preset.getRule(i);
            if (r != null && !r.isEmpty()) count++;
        }
        return count;
    }

    private static String formatItemCount(int count) {
        if (count == 0) return "Пусто";
        int m100 = count % 100;
        int m10 = count % 10;
        if (m100 >= 11 && m100 <= 14) return count + " предметов";
        if (m10 == 1) return count + " предмет";
        if (m10 >= 2 && m10 <= 4) return count + " предмета";
        return count + " предметов";
    }

    private static String cleanPresetName(String name) {
        if (name == null) return "";
        if (name.startsWith("КФГ ")) return name.substring(4);
        if (name.startsWith("Профиль ")) return name.substring(8);
        return name;
    }

    private static String trimText(String text, net.minecraft.network.chat.FontDescription.Resource font, float scale, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (ClientFont.getWidth(text, font) * scale <= maxWidth) return text;
        int end = text.length();
        while (end > 0 && ClientFont.getWidth(text.substring(0, end) + "…", font) * scale > maxWidth) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, Math.max(0, end)) + "…";
    }

    private static boolean hasItem(Inventory inventory, InventorySlotRule rule) {
        if (inventory == null || rule == null || rule.isEmpty()) return false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && rule.matches(stack)) return true;
        }
        return false;
    }

    private static void drawTextCenteredY(GuiGraphicsExtractor context, Font font, String text, float x, float centerY, float size, int color) {
        font.a(Render2D.getMatrix(context), text, x, font.a(text, size, centerY), size, color);
    }

    private static void drawTextCentered(GuiGraphicsExtractor context, Font font, String text, float centerX, float centerY, float size, int color) {
        float tw = font.a(text, size);
        font.a(Render2D.getMatrix(context), text, centerX - tw * 0.5f, font.a(text, size, centerY), size, color);
    }

    private static String trimMsdf(String text, Font font, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (font.a(text, size) <= maxWidth) return text;
        int end = text.length();
        while (end > 0 && font.a(text.substring(0, end) + "…", size) > maxWidth) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, Math.max(0, end)) + "…";
    }

    private static void renderTooltip(GuiGraphicsExtractor context, InventorySlotRule rule, int slotId, boolean available,
                                      float mouseX, float mouseY, float alpha) {
        Minecraft client = Minecraft.getInstance();
        String title = rule.getCustomName();
        if (title == null) title = rule.getDisplayStack().getHoverName().getString();
        String category = getSlotCategoryName(slotId);
        String status = available ? "В наличии" : "Нет в инвентаре";
        float width = Math.max(ClientFont.getWidth(title, ClientFont.SF_BOLD),
                Math.max(ClientFont.getWidth(category, ClientFont.SF_REGULAR), ClientFont.getWidth(status, ClientFont.SF_REGULAR))) + 16.0f;
        float height = 42.0f;
        float tx = mouseX + 10.0f;
        float ty = mouseY + 10.0f;
        if (tx + width > client.getWindow().getGuiScaledWidth() - 4.0f) tx = mouseX - width - 8.0f;
        if (ty + height > client.getWindow().getGuiScaledHeight() - 4.0f) ty = mouseY - height - 8.0f;

        Render2D.drawRoundedRect(context, tx, ty, width, height, 6.0f, ColorUtil.withAlphaFloat(0xFF16181E, alpha));
        ClientFont.draw(context, title, tx + 8.0f, ty + 5.0f, ClientFont.SF_BOLD, ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        ClientFont.draw(context, category, tx + 8.0f, ty + 17.0f, ClientFont.SF_REGULAR, ColorUtil.withAlphaFloat(Theme.TEXT_SUB, alpha));
        ClientFont.draw(context, status, tx + 8.0f, ty + 29.0f, ClientFont.SF_REGULAR,
                ColorUtil.withAlphaFloat(available ? 0xFF8FCCA9 : 0xFFE1A09D, alpha));
    }

    private static String getSlotCategoryName(int slotId) {
        return switch (slotId) {
            case 39 -> "Броня · Шлем";
            case 38 -> "Броня · Нагрудник";
            case 37 -> "Броня · Поножи";
            case 36 -> "Броня · Ботинки";
            case 40 -> "Вторая рука";
            default -> slotId <= 8 ? "Хотбар · Слот " + (slotId + 1) : "Инвентарь · Слот " + (slotId - 8);
        };
    }

    public static void mouseScrolled(double amount) {
        targetScroll = Math.clamp(targetScroll - (float) amount * 24.0f, 0.0f, maxScroll);
    }

    public static void mouseReleased() {
    }
}
