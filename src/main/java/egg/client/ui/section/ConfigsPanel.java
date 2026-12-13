package egg.client.ui.section;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.config.ConfigManager;
import egg.client.config.ConfigManager.ConfigMeta;
import egg.client.module.Category;
import egg.client.render.GuiOverlays;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.ui.theme.FrostedSurface;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.GuiSoundManager;
import org.joml.Matrix3x2f;


import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

public class ConfigsPanel {
    private static final Identifier ICON_DOWNLOAD = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_download.png");
    private static final Identifier ICON_REFRESH = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_refresh.png");
    private static final Identifier ICON_FOLDER = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_folder.png");
    private static final Identifier ICON_EDIT = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_edit.png");
    private static final Identifier ICON_TRASH = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_trash.png");

    private static final float BOTTOM_H = 24.0f;
    private static final float BOTTOM_GAP = 8.0f;
    private static final float ROW_H = 34.0f;
    private static final float ROW_GAP = 5.0f;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd.MM HH:mm");

    private static List<ConfigMeta> cachedConfigs = Collections.emptyList();
    private static boolean dirty = true;

    private static String renamingConfig = null;
    private static StringBuilder renameBuffer = new StringBuilder();
    private static final StringBuilder nameInputBuffer = new StringBuilder();
    private static boolean nameInputFocused = false;
    private static long lastCaretBlink = 0L;

    private static String lastClickedRow = null;
    private static long lastClickTime = 0L;

    private static String statusText = "";
    private static boolean statusError = false;
    private static long statusUntilMs = 0L;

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
            Bounds card,
            float headerCenterY,
            Bounds refreshBtn,
            Bounds folderBtn,
            Bounds list,
            Bounds inputBox,
            Bounds createBtn,
            Bounds updateActiveBtn
    ) {}

    private record RowBounds(Bounds row, Bounds loadBtn, Bounds updateBtn, Bounds editBtn, Bounds deleteBtn) {}

    private ConfigsPanel() {}

    public static void markDirty() {
        dirty = true;
    }

    public static boolean isTyping() {
        return nameInputFocused || renamingConfig != null;
    }

    private static List<ConfigMeta> getConfigsCached() {
        if (dirty) {
            cachedConfigs = ConfigManager.getConfigMetas();
            dirty = false;
        }
        return cachedConfigs;
    }

    public static void render(GuiGraphicsExtractor context, float x, float y, float w, float h,
                              float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds area = new Bounds(x, y, w, h);
        if (!area.contains(mouseX, mouseY)) {
            mouseX = Float.NaN;
            mouseY = Float.NaN;
        }

        List<ConfigMeta> configs = getConfigsCached();
        if (renamingConfig != null && configs.stream().noneMatch(c -> c.name().equals(renamingConfig))) {
            renamingConfig = null;
        }

        Layout layout = computeLayout(area);
        renderMainCard(context, layout, configs, mouseX, mouseY, alpha, blurred);
        renderBottomBar(context, layout, mouseX, mouseY, alpha);
    }

    private static void renderMainCard(GuiGraphicsExtractor context, Layout layout, List<ConfigMeta> configs,
                                       float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds card = layout.card;
        FrostedSurface.draw(context, card.x, card.y, card.w, card.h, 8.0f,
                Theme.getCardBg(), alpha, 0.61f, blurred);

        float hcy = layout.headerCenterY;
        IconRenderer.drawCategoryIcon(context, Category.CONFIGS, card.x + 11.0f, hcy - 5.0f, 10.0f,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        String title = "Локальные конфиги";
        drawTextLeft(context, Fonts.b, title, card.x + 25.0f, hcy, 10.0f,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));

        float afterTitleX = card.x + 25.0f + Fonts.b.a(title, 10.0f) + 8.0f;
        long now = System.currentTimeMillis();
        String countLabel = formatConfigsCount(configs.size());
        float cw = Fonts.sfRegular.a(countLabel, 8.4f);
        float countX = layout.refreshBtn.x - 8.0f - cw;

        if (!statusText.isEmpty() && now < statusUntilMs && afterTitleX + 40.0f < countX) {
            float fade = Math.min(1.0f, (statusUntilMs - now) / 350.0f);
            int stCol = statusError ? 0xFFFF8890 : 0xFF7BE3A8;
            String trimmedStatus = trimText(statusText, Fonts.sfRegular, 8.0f, countX - afterTitleX - 8.0f);
            drawTextLeft(context, Fonts.sfRegular, trimmedStatus, afterTitleX, hcy, 8.0f,
                    ColorUtil.withAlphaFloat(stCol, alpha * fade));
        }

        drawTextLeft(context, Fonts.sfRegular, countLabel, countX, hcy, 8.4f,
                ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));

        renderHeaderIconBtn(context, layout.refreshBtn, ICON_REFRESH, "Обновить список", mouseX, mouseY, alpha);
        renderHeaderIconBtn(context, layout.folderBtn, ICON_FOLDER, "Открыть папку конфигов", mouseX, mouseY, alpha);

        Bounds list = layout.list;
        float contentH = Math.max(0.0f, configs.size() * (ROW_H + ROW_GAP) - ROW_GAP);
        maxScroll = Math.max(0.0f, contentH - list.h);
        targetScroll = Math.clamp(targetScroll, 0.0f, maxScroll);
        scrollOffset += (targetScroll - scrollOffset) * 0.25f;
        scrollOffset = Math.clamp(scrollOffset, 0.0f, maxScroll);

        if (configs.isEmpty()) {
            drawTextCentered(context, Fonts.b, "Локальных конфигов пока нет", list.centerX(), list.centerY() - 6.0f,
                    9.5f, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
            drawTextCentered(context, Fonts.sfRegular, "Введите имя снизу и нажмите «Создать»", list.centerX(), list.centerY() + 8.0f,
                    8.2f, ColorUtil.withAlphaFloat(Theme.TEXT_DIM, alpha));
            return;
        }

        String activeName = ConfigManager.getCurrentConfig();
        float rowMouseX = list.contains(mouseX, mouseY) ? mouseX : Float.NaN;
        float rowMouseY = list.contains(mouseX, mouseY) ? mouseY : Float.NaN;
        float rowDrawW = maxScroll > 0.5f ? list.w - 6.0f : list.w;

        list.clip(context);
        try {
            for (int i = 0; i < configs.size(); i++) {
                float ry = list.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < list.y || ry > list.y + list.h) continue;
                ConfigMeta meta = configs.get(i);
                RowBounds rb = rowBounds(list.x, ry, rowDrawW);
                boolean active = meta.name().equals(activeName);
                renderConfigRow(context, rb, meta, active, rowMouseX, rowMouseY, alpha);
            }
        } finally {
            Render2D.disableScissor(context);
        }

        if (maxScroll > 0.5f) {
            float barX = list.x + list.w - 3.0f;
            float trackH = list.h;
            float thumbH = Math.max(18.0f, trackH * (list.h / contentH));
            float thumbY = list.y + (scrollOffset / maxScroll) * (trackH - thumbH);
            Render2D.drawRoundedRect(context, barX, list.y, 2.0f, trackH, 1.0f,
                    ColorUtil.rgba(255, 255, 255, Math.round(14 * alpha)));
            Render2D.drawRoundedRect(context, barX, thumbY, 2.0f, thumbH, 1.0f,
                    ColorUtil.rgba(255, 255, 255, Math.round(52 * alpha)));
        }
    }

    private static void renderHeaderIconBtn(GuiGraphicsExtractor context, Bounds btn, Identifier icon, String tooltip,
                                            float mouseX, float mouseY, float alpha) {
        boolean hov = btn.contains(mouseX, mouseY);
        int bg = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(28 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(12 * alpha));
        int border = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(46 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(20 * alpha));
        Render2D.drawRoundedRect(context, btn.x, btn.y, btn.w, btn.h, 4.5f, bg);
        Render2D.drawRoundedOutline(context, btn.x, btn.y, btn.w, btn.h, 4.5f, 0.7f, border);
        IconRenderer.drawTextureCentered(context, icon, btn.centerX(), btn.centerY(), 9.0f,
                ColorUtil.withAlphaFloat(hov ? Theme.TEXT_TITLE : Theme.TEXT_SUB, alpha));
        if (hov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, tooltip, mouseX, mouseY, alpha));
        }
    }

    private static void renderConfigRow(GuiGraphicsExtractor context, RowBounds rb, ConfigMeta meta, boolean active,
                                        float mouseX, float mouseY, float alpha) {
        Bounds row = rb.row;
        boolean hovered = row.contains(mouseX, mouseY);
        int bg = active
                ? ColorUtil.rgba(28, 32, 44, Math.round(190 * alpha))
                : hovered
                        ? ColorUtil.rgba(25, 28, 38, Math.round(168 * alpha))
                        : ColorUtil.rgba(19, 21, 29, Math.round(145 * alpha));
        int border = active
                ? ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFFFFFFFF, Theme.getAccent(), 0.55f), 0.42f * alpha)
                : hovered
                        ? ColorUtil.rgba(255, 255, 255, Math.round(32 * alpha))
                        : ColorUtil.rgba(255, 255, 255, Math.round(16 * alpha));

        Render2D.drawRoundedRect(context, row.x, row.y, row.w, row.h, 6.0f, bg);
        Render2D.drawRoundedOutline(context, row.x, row.y, row.w, row.h, 6.0f, 0.75f, border);

        int iconCol = active
                ? ColorUtil.withAlphaFloat(ColorUtil.interpolate(Theme.getAccent(), Theme.TEXT_TITLE, 0.25f), alpha)
                : ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha);
        IconRenderer.drawCategoryIcon(context, Category.CONFIGS, row.x + 9.0f, row.centerY() - 5.0f, 10.0f, iconCol);

        float textX = row.x + 25.0f;
        float maxTextW = Math.max(24.0f, rb.loadBtn.x - textX - 8.0f);
        float nameCenterY = row.y + 11.2f;
        float subCenterY = row.y + 23.2f;

        if (meta.name().equals(renamingConfig)) {
            String editStr = renameBuffer.toString();
            String disp = trimText(editStr, Fonts.b, 9.5f, maxTextW - 4.0f);
            drawTextLeft(context, Fonts.b, disp, textX, nameCenterY, 9.5f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = Fonts.b.a(disp, 9.5f);
                Render2D.drawRect(context, textX + cw + 1.0f, nameCenterY - 4.8f, 0.9f, 9.6f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        } else {
            float badgeSize = 7.4f;
            float badgeW = active ? Fonts.b.a("активен", badgeSize) + 9.0f : 0.0f;
            float badgeReserve = active ? badgeW + 6.0f : 0.0f;
            String displayName = trimText(meta.name(), Fonts.b, 9.5f, Math.max(20.0f, maxTextW - badgeReserve));
            drawTextLeft(context, Fonts.b, displayName, textX, nameCenterY, 9.5f,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (active) {
                float nameW = Fonts.b.a(displayName, 9.5f);
                float bx = textX + nameW + 6.0f;
                float bh = 12.0f;
                float by = nameCenterY - bh * 0.5f;
                int pillBg = ColorUtil.withAlphaFloat(Theme.getAccent(), 0.22f * alpha);
                int pillBrd = ColorUtil.withAlphaFloat(Theme.getAccent(), 0.46f * alpha);
                Render2D.drawRoundedRect(context, bx, by, badgeW, bh, 3.5f, pillBg);
                Render2D.drawRoundedOutline(context, bx, by, badgeW, bh, 3.5f, 0.65f, pillBrd);
                drawTextCentered(context, Fonts.b, "активен", bx + badgeW * 0.5f, by + bh * 0.5f, badgeSize,
                        ColorUtil.withAlphaFloat(ColorUtil.interpolate(Theme.getAccent(), 0xFFFFFFFF, 0.60f), alpha));
            }
        }

        String dateStr = meta.lastModifiedMillis() > 0L ? DATE_FMT.format(new Date(meta.lastModifiedMillis())) : "локальный";
        String subLabel = formatEnabledModules(meta.enabledModules()) + " · " + dateStr;
        drawTextLeft(context, Fonts.sfRegular, trimText(subLabel, Fonts.sfRegular, 7.8f, maxTextW),
                textX, subCenterY, 7.8f, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));

        renderPillAction(context, rb.loadBtn, ICON_DOWNLOAD, "Загрузить", "Загрузить конфиг", mouseX, mouseY, alpha, active);
        renderPillAction(context, rb.updateBtn, ICON_REFRESH, "Обновить", "Перезаписать текущими настройками", mouseX, mouseY, alpha, false);

        boolean editHov = rb.editBtn.contains(mouseX, mouseY);
        boolean editing = meta.name().equals(renamingConfig);
        if (editHov || editing) {
            Render2D.drawRoundedRect(context, rb.editBtn.x, rb.editBtn.y, rb.editBtn.w, rb.editBtn.h, 4.5f,
                    ColorUtil.rgba(255, 255, 255, Math.round((editing ? 32 : 22) * alpha)));
        }
        int editCol = ColorUtil.withAlphaFloat((editHov || editing) ? Theme.TEXT_TITLE : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_EDIT, rb.editBtn.centerX(), rb.editBtn.centerY(), 9.0f, editCol);
        if (editHov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, "Переименовать", mouseX, mouseY, alpha));
        }

        boolean delHov = rb.deleteBtn.contains(mouseX, mouseY);
        if (delHov) {
            Render2D.drawRoundedRect(context, rb.deleteBtn.x, rb.deleteBtn.y, rb.deleteBtn.w, rb.deleteBtn.h, 4.5f,
                    ColorUtil.rgba(235, 85, 95, Math.round(48 * alpha)));
        }
        int delCol = ColorUtil.withAlphaFloat(delHov ? 0xFFFF8890 : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_TRASH, rb.deleteBtn.centerX(), rb.deleteBtn.centerY(), 9.0f, delCol);
        if (delHov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, "Удалить конфиг", mouseX, mouseY, alpha));
        }
    }

    private static void renderPillAction(GuiGraphicsExtractor context, Bounds btn, Identifier icon, String label, String tooltip,
                                         float mouseX, float mouseY, float alpha, boolean accentTint) {
        boolean hov = btn.contains(mouseX, mouseY);
        int bg = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(30 * alpha))
                : accentTint
                        ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.14f * alpha)
                        : ColorUtil.rgba(255, 255, 255, Math.round(14 * alpha));
        int border = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(48 * alpha))
                : accentTint
                        ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.34f * alpha)
                        : ColorUtil.rgba(255, 255, 255, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, btn.x, btn.y, btn.w, btn.h, 5.0f, bg);
        Render2D.drawRoundedOutline(context, btn.x, btn.y, btn.w, btn.h, 5.0f, 0.7f, border);

        int col = ColorUtil.withAlphaFloat(hov ? 0xFFFFFFFF : Theme.TEXT_SUB, alpha);
        float textSize = 8.0f;
        float iconSize = 8.5f;
        float gap = 4.0f;
        float labelW = Fonts.b.a(label, textSize);
        float totalW = iconSize + gap + labelW;
        float startX = btn.x + (btn.w - totalW) * 0.5f;

        IconRenderer.drawTextureCentered(context, icon, startX + iconSize * 0.5f, btn.centerY(), iconSize, col);
        drawTextLeft(context, Fonts.b, label, startX + iconSize + gap, btn.centerY(), textSize, col);
        if (hov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, tooltip, mouseX, mouseY, alpha));
        }
    }

    private static void renderBottomBar(GuiGraphicsExtractor context, Layout layout, float mouseX, float mouseY, float alpha) {
        Bounds input = layout.inputBox;
        boolean inputHov = input.contains(mouseX, mouseY);
        int inBg = nameInputFocused
                ? ColorUtil.rgba(24, 27, 36, Math.round(230 * alpha))
                : ColorUtil.rgba(16, 18, 25, Math.round(210 * alpha));
        int inBorder = nameInputFocused
                ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.72f * alpha)
                : inputHov
                        ? ColorUtil.rgba(255, 255, 255, Math.round(44 * alpha))
                        : ColorUtil.rgba(255, 255, 255, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, input.x, input.y, input.w, input.h, 6.0f, inBg);
        Render2D.drawRoundedOutline(context, input.x, input.y, input.w, input.h, 6.0f, 0.8f, inBorder);

        String raw = nameInputBuffer.toString();
        float inputSize = 8.6f;
        float maxInW = input.w - 16.0f;
        if (raw.isEmpty() && !nameInputFocused) {
            drawTextLeft(context, Fonts.sfRegular, "Название конфига", input.x + 9.0f, input.centerY(), inputSize,
                    ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
        } else {
            String vis = trimText(raw, Fonts.sfRegular, inputSize, maxInW);
            drawTextLeft(context, Fonts.sfRegular, vis, input.x + 9.0f, input.centerY(), inputSize,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (nameInputFocused && ((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = Fonts.sfRegular.a(vis, inputSize);
                Render2D.drawRect(context, input.x + 9.0f + cw + 1.0f, input.centerY() - 5.0f, 0.9f, 10.0f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        }

        Bounds create = layout.createBtn;
        boolean createHov = create.contains(mouseX, mouseY);
        int createBg = createHov
                ? ColorUtil.rgba(34, 38, 50, Math.round(225 * alpha))
                : ColorUtil.rgba(20, 22, 30, Math.round(210 * alpha));
        int createBorder = createHov
                ? ColorUtil.rgba(255, 255, 255, Math.round(52 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(24 * alpha));
        Render2D.drawRoundedRect(context, create.x, create.y, create.w, create.h, 6.0f, createBg);
        Render2D.drawRoundedOutline(context, create.x, create.y, create.w, create.h, 6.0f, 0.8f, createBorder);
        drawTextCentered(context, Fonts.b, "+ Создать", create.centerX(), create.centerY(), 8.6f,
                ColorUtil.withAlphaFloat(createHov ? 0xFFFFFFFF : Theme.TEXT_SUB, alpha));

        Bounds upd = layout.updateActiveBtn;
        boolean updHov = upd.contains(mouseX, mouseY);
        int updBg = ColorUtil.withAlphaFloat(Theme.getAccent(), (updHov ? 0.28f : 0.18f) * alpha);
        int updBorder = ColorUtil.withAlphaFloat(Theme.getAccent(), (updHov ? 0.65f : 0.42f) * alpha);
        Render2D.drawRoundedRect(context, upd.x, upd.y, upd.w, upd.h, 6.0f, updBg);
        Render2D.drawRoundedOutline(context, upd.x, upd.y, upd.w, upd.h, 6.0f, 0.8f, updBorder);
        drawTextCentered(context, Fonts.b, "Обновить кфг", upd.centerX(), upd.centerY(), 8.6f,
                ColorUtil.withAlphaFloat(updHov ? 0xFFFFFFFF : ColorUtil.interpolate(Theme.getAccent(), 0xFFFFFFFF, 0.65f), alpha));
    }

    public static boolean mouseClicked(float x, float y, float w, float h, double mouseX, double mouseY, int button) {
        Bounds area = new Bounds(x, y, w, h);
        if (button != 0 || !area.contains(mouseX, mouseY)) {
            nameInputFocused = false;
            commitRenameIfActive();
            return false;
        }

        Layout layout = computeLayout(area);

        if (layout.inputBox.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            nameInputFocused = true;
            lastCaretBlink = System.currentTimeMillis();
            GuiSoundManager.playSelect();
            return true;
        }
        nameInputFocused = false;

        if (layout.createBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            createFromInput();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.updateActiveBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            String active = ConfigManager.getCurrentConfig();
            if (ConfigManager.save(active)) {
                setStatus("Обновлён: " + active, false);
            } else {
                setStatus("Ошибка обновления", true);
            }
            markDirty();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.refreshBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            markDirty();
            setStatus("Список обновлён", false);
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.folderBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            ConfigManager.openConfigDir();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.list.contains(mouseX, mouseY)) {
            List<ConfigMeta> configs = getConfigsCached();
            float rowDrawW = maxScroll > 0.5f ? layout.list.w - 6.0f : layout.list.w;
            for (int i = 0; i < configs.size(); i++) {
                float ry = layout.list.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < layout.list.y || ry > layout.list.y + layout.list.h) continue;
                RowBounds rb = rowBounds(layout.list.x, ry, rowDrawW);
                if (!rb.row.contains(mouseX, mouseY)) continue;

                String name = configs.get(i).name();
                if (rb.deleteBtn.contains(mouseX, mouseY)) {
                    if (configs.size() <= 1) {
                        setStatus("Нельзя удалить последний", true);
                    } else {
                        if (name.equals(renamingConfig)) renamingConfig = null;
                        if (ConfigManager.delete(name)) {
                            setStatus("Удалён: " + name, false);
                            markDirty();
                        } else {
                            setStatus("Не удалось удалить", true);
                        }
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.editBtn.contains(mouseX, mouseY)) {
                    if (name.equals(renamingConfig)) {
                        commitRenameIfActive();
                    } else {
                        commitRenameIfActive();
                        renamingConfig = name;
                        renameBuffer = new StringBuilder(name);
                        lastCaretBlink = System.currentTimeMillis();
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.updateBtn.contains(mouseX, mouseY)) {
                    commitRenameIfActive();
                    if (ConfigManager.save(name)) {
                        setStatus("Обновлён: " + name, false);
                        markDirty();
                    } else {
                        setStatus("Ошибка сохранения", true);
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.loadBtn.contains(mouseX, mouseY)) {
                    commitRenameIfActive();
                    loadConfigByName(name);
                    GuiSoundManager.playSelect();
                    return true;
                }

                commitRenameIfActive();
                long now = System.currentTimeMillis();
                if (name.equals(lastClickedRow) && now - lastClickTime <= 380L) {
                    loadConfigByName(name);
                    lastClickedRow = null;
                } else {
                    lastClickedRow = name;
                    lastClickTime = now;
                }
                GuiSoundManager.playSelect();
                return true;
            }
        }

        commitRenameIfActive();
        return false;
    }

    public static boolean keyPressed(int key) {
        if (!nameInputFocused && renamingConfig == null) {
            return false;
        }
        lastCaretBlink = System.currentTimeMillis();
        if (key == InputConstants.KEY_ESCAPE) {
            nameInputFocused = false;
            renamingConfig = null;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (renamingConfig != null) {
                commitRenameIfActive();
            } else if (nameInputFocused) {
                createFromInput();
                nameInputFocused = false;
            }
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
            if (!target.isEmpty()) {
                target.deleteCharAt(target.length() - 1);
            }
            return true;
        }
        if (isCtrlDown() && key == InputConstants.KEY_V) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                String clip = mc.keyboardHandler.getClipboard();
                if (clip != null && !clip.isEmpty()) {
                    clip = clip.replace("\r", "").replace("\n", "");
                    StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
                    for (int i = 0; i < clip.length() && target.length() < 24; i++) {
                        char c = clip.charAt(i);
                        if (c >= 32 && c != 127) {
                            target.append(c);
                        }
                    }
                }
            }
            return true;
        }
        return true;
    }

    public static boolean charTyped(String ch) {
        if ((!nameInputFocused && renamingConfig == null) || ch == null || ch.isEmpty()) {
            return false;
        }
        char c = ch.charAt(0);
        if (c < 32 || c == 127) {
            return true;
        }
        StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
        if (target.length() < 24) {
            target.append(ch);
            lastCaretBlink = System.currentTimeMillis();
        }
        return true;
    }

    private static void loadConfigByName(String name) {
        if (ConfigManager.load(name)) {
            setStatus("Загружен: " + name, false);
            markDirty();
        } else {
            setStatus("Не удалось загрузить", true);
        }
    }

    private static void createFromInput() {
        String raw = ConfigManager.sanitizeName(nameInputBuffer.toString());
        if (raw.isEmpty()) {
            int n = 1;
            while (ConfigManager.exists("config_" + n)) {
                n++;
            }
            raw = "config_" + n;
        }
        if (ConfigManager.exists(raw)) {
            setStatus("Уже существует: " + raw, true);
            return;
        }
        if (ConfigManager.createNew(raw)) {
            setStatus("Создан: " + raw, false);
            nameInputBuffer.setLength(0);
            markDirty();
        } else {
            setStatus("Ошибка создания", true);
        }
    }

    private static void commitRenameIfActive() {
        if (renamingConfig == null) return;
        String oldName = renamingConfig;
        String nextName = ConfigManager.sanitizeName(renameBuffer.toString());
        renamingConfig = null;
        if (nextName.isEmpty() || nextName.equals(oldName)) {
            return;
        }
        if (ConfigManager.exists(nextName)) {
            setStatus("Имя занято: " + nextName, true);
            return;
        }
        if (ConfigManager.rename(oldName, nextName)) {
            setStatus("Переименован: " + nextName, false);
            markDirty();
        } else {
            setStatus("Ошибка переименования", true);
        }
    }

    private static void setStatus(String msg, boolean error) {
        statusText = msg;
        statusError = error;
        statusUntilMs = System.currentTimeMillis() + 2400L;
    }

    private static Layout computeLayout(Bounds area) {
        float cardH = Math.max(120.0f, area.h - BOTTOM_H - BOTTOM_GAP);
        float totalGroupH = cardH + BOTTOM_GAP + BOTTOM_H;
        float topY = area.y + Math.max(0.0f, (area.h - totalGroupH) * 0.5f);

        Bounds card = new Bounds(area.x, topY, area.w, cardH);
        float headerCenterY = card.y + 15.0f;
        float btnSize = 17.0f;
        Bounds folderBtn = new Bounds(card.x + card.w - 9.0f - btnSize, headerCenterY - btnSize * 0.5f, btnSize, btnSize);
        Bounds refreshBtn = new Bounds(folderBtn.x - 4.0f - btnSize, headerCenterY - btnSize * 0.5f, btnSize, btnSize);
        Bounds list = new Bounds(card.x + 8.0f, card.y + 29.0f, card.w - 16.0f, card.h - 37.0f);

        float barY = topY + cardH + BOTTOM_GAP;
        float createW = 84.0f;
        float updateW = 96.0f;
        float barGap = 6.0f;
        float inW = Math.min(200.0f, Math.max(100.0f, area.w - createW - updateW - barGap * 2.0f));
        float totalBarW = inW + createW + updateW + barGap * 2.0f;
        float barX = area.centerX() - totalBarW * 0.5f;

        Bounds inputBox = new Bounds(barX, barY, inW, BOTTOM_H);
        Bounds createBtn = new Bounds(barX + inW + barGap, barY, createW, BOTTOM_H);
        Bounds updateActiveBtn = new Bounds(createBtn.x + createW + barGap, barY, updateW, BOTTOM_H);

        return new Layout(card, headerCenterY, refreshBtn, folderBtn, list, inputBox, createBtn, updateActiveBtn);
    }

    private static RowBounds rowBounds(float listX, float ry, float width) {
        float btnH = 20.0f;
        float by = ry + (ROW_H - btnH) * 0.5f;
        float iconBtnW = 20.0f;
        float gap = 4.0f;
        float delX = listX + width - 6.0f - iconBtnW;
        float editX = delX - gap - iconBtnW;
        float updW = 66.0f;
        float updX = editX - gap - updW;
        float loadW = 66.0f;
        float loadX = updX - gap - loadW;
        return new RowBounds(
                new Bounds(listX, ry, width, ROW_H),
                new Bounds(loadX, by, loadW, btnH),
                new Bounds(updX, by, updW, btnH),
                new Bounds(editX, by, iconBtnW, btnH),
                new Bounds(delX, by, iconBtnW, btnH)
        );
    }

    private static void drawTextLeft(GuiGraphicsExtractor context, Font font, String text, float x, float centerY, float size, int color) {
        if (text == null || text.isEmpty() || ((color >>> 24) & 0xFF) <= 0) return;
        Matrix3x2f mat = Render2D.getMatrix(context);
        float y = font.a(size, centerY);
        font.a(mat, text, x, y, size, color);
    }

    private static void drawTextCentered(GuiGraphicsExtractor context, Font font, String text, float cx, float cy, float size, int color) {
        if (text == null || text.isEmpty() || ((color >>> 24) & 0xFF) <= 0) return;
        Matrix3x2f mat = Render2D.getMatrix(context);
        float w = font.a(text, size);
        float y = font.a(size, cy);
        font.a(mat, text, cx - w * 0.5f, y, size, color);
    }

    private static void renderTooltip(GuiGraphicsExtractor context, String text, float mouseX, float mouseY, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        float size = 8.2f;
        float w = Fonts.sfRegular.a(text, size) + 12.0f;
        float h = 16.0f;
        float tx = mouseX + 8.0f;
        float ty = mouseY - h - 4.0f;
        if (mc != null && mc.getWindow() != null) {
            float sw = mc.getWindow().getGuiScaledWidth();
            if (tx + w > sw - 4.0f) tx = mouseX - w - 8.0f;
            if (ty < 4.0f) ty = mouseY + 10.0f;
        }
        Render2D.drawRoundedRect(context, tx, ty, w, h, 4.5f, ColorUtil.withAlphaFloat(0xFF16181E, alpha));
        Render2D.drawRoundedOutline(context, tx, ty, w, h, 4.5f, 0.7f, ColorUtil.rgba(255, 255, 255, Math.round(28 * alpha)));
        drawTextCentered(context, Fonts.sfRegular, text, tx + w * 0.5f, ty + h * 0.5f, size,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
    }

    private static boolean isCtrlDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        long handle = mc.getWindow().handle();
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    private static String formatConfigsCount(int count) {
        int m100 = count % 100;
        int m10 = count % 10;
        if (m100 >= 11 && m100 <= 14) return count + " конфигов";
        if (m10 == 1) return count + " конфиг";
        if (m10 >= 2 && m10 <= 4) return count + " конфига";
        return count + " конфигов";
    }

    private static String formatEnabledModules(int count) {
        int m100 = count % 100;
        int m10 = count % 10;
        if (m100 >= 11 && m100 <= 14) return count + " модулей вкл.";
        if (m10 == 1) return count + " модуль вкл.";
        if (m10 >= 2 && m10 <= 4) return count + " модуля вкл.";
        return count + " модулей вкл.";
    }

    private static String trimText(String text, Font font, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (font.a(text, size) <= maxWidth) return text;
        int end = text.length();
        while (end > 0 && font.a(text.substring(0, end) + "…", size) > maxWidth) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, Math.max(0, end)) + "…";
    }

    public static void mouseScrolled(double amount) {
        targetScroll = Math.clamp(targetScroll - (float) amount * 24.0f, 0.0f, maxScroll);
    }

    public static void mouseReleased() {
    }
}
