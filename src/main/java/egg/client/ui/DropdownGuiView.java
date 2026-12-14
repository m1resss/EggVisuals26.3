package egg.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import egg.client.config.ConfigManager;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.misc.ClientSettings;
import egg.client.module.render.Keybinds;
import egg.client.module.setting.BindSetting;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ButtonSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.Setting;
import egg.client.module.setting.SliderSetting;
import egg.client.module.setting.StringSetting;
import egg.client.render.DynamicGuiTextures;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.hud.Keycap;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.ui.section.CosmeticsPanel;
import egg.client.ui.section.InventoryConfigPanel;
import egg.client.util.ColorUtil;
import egg.client.util.FpsBenchmark;
import egg.client.util.GuiSoundManager;
import egg.client.util.animation.Easing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Clean, airy 5-column Dropdown ClickGUI with dense dark frosted glass (#0F1116),
 * borderless disabled rows, floating ModeSetting selector popup,
 * and smooth choreography for opening, search filtering, and drawers.
 */
public final class DropdownGuiView {
    private static final float DESIGN_W = 1080.0f;
    private static final float DESIGN_H = 607.0f;

    private static final float COL_W = 182f;
    private static final float COL_GAP = 10f;
    private static final float COL_START_X = (DESIGN_W - 5 * COL_W - 4 * COL_GAP) / 2f;
    private static final float TOP_BAR_W = 3 * COL_W + 2 * COL_GAP + 80f;
    private static final float TOP_BAR_H = 34f;
    private static final float TOP_BAR_Y = 21f;
    private static final float COL_START_Y = TOP_BAR_Y + TOP_BAR_H + COL_GAP;
    private static final float COL_HEADER_H = 32f;
    private static final float ROW_H = 24f;
    private static final float ROW_GAP = 2f;
    private static final float COL_PAD_X = 6f;
    private static final float COL_PAD_Y = 3f;
    private static final float LIST_INSET = 3f;
    private static final float LABEL_X = 20f;
    private static final float COL_MAX_BOTTOM = COL_START_Y + COL_HEADER_H
            + 2 * (LIST_INSET + COL_PAD_Y) + 17 * ROW_H + 16 * ROW_GAP;
    private static final float DRAWER_PAD = 6f;
    private static final float DRAWER_GAP = 4f;
    private static final float SETTING_ROW_H = 22f;
    private static final float SLIDER_ROW_H = 29f;

    // Exact Figma #0F1116 dark glass palette
    private static final int COL_PANEL = 0xFF030B0E;
    private static final int COL_HEADER = 0xFF02080D;
    private static final int COL_ROW_ENABLED = 0xFF222429;
    private static final int COL_ROW_HOVER = 0xFF27292E;
    private static final int COL_ROW_DISABLED_HOVER = 0xFF191B22;
    private static final int COL_RECESSED = 0xFF080A0E;
    private static final int COL_CONTROL = 0xFF171A22;
    private static final int COL_CONTROL_HOVER = 0xFF20242E;
    private static final int COL_TRACK = 0xFF2A2A2E;
    private static final int DEFAULT_AMBER = 0xFFE5A93B;
    private static final int DEFAULT_LEGACY_ACCENT = 0xFF6F5FB0;

    // Crisp text hierarchy matching Figma + high legibility
    private static final int TEXT_PRIMARY = 0xFFFFFFFF;
    private static final int TEXT_SECONDARY = 0xFFB2B8C6;
    private static final int TEXT_MUTED = 0xFF8E93A2;

    private static final Identifier EGG_LOGO = Identifier.fromNamespaceAndPath("egg", "textures/egg_logo.png");

    // MTSDF vector glyphs from Fonts.a ("icons" atlas)
    private static final String[] COLUMN_GLYPHS = {
            "h",   // Визуалы
            "\\",  // Эффекты
            "r",   // Интерфейс
            "y",   // Рука и Мир
            "R"    // Разное
    };
    private static final String GLYPH_SEARCH = "G";
    private static final String GLYPH_GEAR = "%";
    private static final String GLYPH_CHEVRON = "n";
    private static final String GLYPH_CHECK = "m";
    private static final String GLYPH_CROSS = "u";

    private static final String[][] COLUMN_DEFS = {
            {"Визуалы", "Target ESP", "HitColor", "CustomHitbox", "Block Overlay", "FullBright", "Trajectories", "PearlPredict",
                    "ItemESP", "Break Block", "ItemPhysic", "BeastHelper", "EventTracker", "LethalZone", "DamageNumbers", "ItemRadius", "ChromeWorld"},
            {"Эффекты", "KillEffect", "TotemPop", "JumpCircles", "HitParticles", "HitEffect", "Trail", "Lyrics",
                    "Hitmarker", "HitSounds"},
            {"Интерфейс", "Interface", "Target HUD", "NameTags", "ArmorHUD", "Cooldowns", "PotionHUD", "Keybinds",
                    "ShulkerPreview", "Crosshair", "Hearts", "Apple Skin"},
            {"Рука и Мир", "View Model", "Swing Animation", "HandVapor", "HMI", "Animations", "Smooth Eat", "LeftHand", "Motion Blur",
                    "World Tweaks", "NoRender", "Aspect Ratio", "ThirdPerson"},
            {"Разное", "Chess", "Sprint", "FastEXP", "InventorySorter", "Container Search",
                    "Important Items", "AutoAccept", "SoundReducer", "Cosmetics", "Zako Optimization", "TickSync",
                    "DiscordRPC", "Server Assistant", "StreamerMode", "Globals", "Fun", "FakePlayer", "ClientSettings"}
    };

    private final ClickGuiScreen parent;
    private final List<DropdownColumn> columns = new ArrayList<>();
    private final float[] colScrolls = new float[5];
    private final float[] colTargetScrolls = new float[5];
    private final float[] colMaxScrolls = new float[5];

    // Smooth animation state maps
    private final Map<Module, Float> drawerAnims = new IdentityHashMap<>();
    private final Map<Module, Float> hoverAnims = new IdentityHashMap<>();
    private final Map<Module, Float> enableAnims = new IdentityHashMap<>();
    private final Map<Module, Float> searchMatchAnims = new IdentityHashMap<>();
    private final Map<Module, Float> bestMatchAnims = new IdentityHashMap<>();
    private Module currentBestSearchModule = null;
    private final Map<SliderSetting, Float> sliderAnims = new IdentityHashMap<>();
    private final Map<BooleanSetting, Float> checkAnims = new IdentityHashMap<>();
    private final float[] emptyAnims = new float[5];

    private boolean columnsBuilt = false;
    private float currentViewScale = 1.0f;
    private float viewOffsetX = 0.0f;
    private float viewOffsetY = 0.0f;
    private float mcGuiScale = 2.0f;
    private boolean snapActive = true;
    private long lastFrameNanos = 0L;
    private float gearHoverAnim = 0.0f;
    private float searchFocusAnim = 0.0f;
    private float searchCaretAnimX = -1.0f;

    // Floating ModeSetting selector popup state (easy 1-click switching for Target ESP etc.)
    private ModeSetting openModePopup = null;
    private ModeSetting closingModePopup = null;
    private float modePopupX = 0.0f;
    private float modePopupY = 0.0f;
    private float modePopupW = 140.0f;
    private float modePopupAnim = 0.0f;
    private float modePopupScroll = 0.0f;
    private float modePopupTargetScroll = 0.0f;
    private float modePopupMaxScroll = 0.0f;

    // Floating Config Switcher popup state (anchored under top bar config pill)
    private static final float CONFIG_POPUP_W = 204.0f;
    private static final float CONFIG_ITEM_H = 24.0f;
    private static final int CONFIG_MAX_VISIBLE = 6;
    private boolean configPopupOpen = false;
    private float configPopupAnim = 0.0f;
    private float configPopupX = 0.0f;
    private float configPopupY = 0.0f;
    private float configPopupScroll = 0.0f;
    private float configPopupTargetScroll = 0.0f;
    private float configPopupMaxScroll = 0.0f;
    private List<String> cachedConfigList = new ArrayList<>();
    private boolean configInputFocused = false;
    private String configInputText = "";
    private long configSavedFlashUntil = 0L;
    private String pendingDeleteConfig = null;
    private long pendingDeleteUntil = 0L;
    private float modePopupAnchorW = 80.0f;

    private SliderSetting activeSlider = null;
    private float activeTrackX = 0.0f;
    private float activeTrackW = 160.0f;
    private StringSetting editingStringSetting = null;
    private String editingStringBuffer = "";

    private final List<HitRect> hitRegions = new ArrayList<>();
    private boolean searchBoxFocused = false;
    private String searchText = "";
    private int searchCursor = 0;
    private int searchSelectionEnd = 0;
    private boolean searchDraggingSelection = false;
    private float searchScrollX = 0.0f;
    private float lastSearchTextOriginX = 0.0f;
    private float lastSearchMaxTextW = 160.0f;
    private long lastSearchClickMillis = 0L;
    private int lastSearchClickCount = 0;
    private int lastSearchClickIdx = -1;
    private long lastSearchActivityMillis = 0L;
    private float lastClickVirtualX = 0.0f;
    private boolean searchWasFocusedBeforeClick = false;

    private boolean inventoryPanel;
    private static final float PANEL_HEADER = 30f;
    private float panelScale = 1f;
    private boolean panelOpen = false;
    private float panelAnim = 0.0f;
    private float panelX = 0.0f;
    private float panelY = 0.0f;
    private float panelW = 0.0f;
    private float panelH = 0.0f;

    public DropdownGuiView(ClickGuiScreen parent) {
        this.parent = parent;
    }

    public static int resolveAccent() {
        int custom = ClientSettings.getCustomAccent();
        if ((custom & 0x00FFFFFF) == (DEFAULT_LEGACY_ACCENT & 0x00FFFFFF)) {
            return DEFAULT_AMBER;
        }
        return custom | 0xFF000000;
    }

    private void ensureColumnsBuilt() {
        if (columnsBuilt) return;
        columns.clear();
        List<Module> allModules = ModuleManager.getInstance().getModules();
        Set<Module> assigned = new LinkedHashSet<>();

        for (int c = 0; c < COLUMN_DEFS.length; c++) {
            String[] def = COLUMN_DEFS[c];
            DropdownColumn col = new DropdownColumn(def[0], COLUMN_GLYPHS[c]);
            for (int i = 1; i < def.length; i++) {
                Module m = findModuleByName(allModules, def[i]);
                if (m != null && assigned.add(m)) {
                    col.modules.add(m);
                }
            }
            columns.add(col);
        }

        for (Module m : allModules) {
            if (assigned.contains(m)) continue;
            int idx = switch (m.getCategory()) {
                case ESP -> 0;
                case MOVEMENT, INVENTORY, MISC, COSMETICS, CONFIGS, SETTINGS -> 4;
            };
            columns.get(idx).modules.add(m);
            assigned.add(m);
        }

        for (Module m : allModules) {
            m.getExpandAnimation().setValue(m.isExpanded() ? 1.0f : 0.0f);
            drawerAnims.put(m, m.isExpanded() ? 1.0f : 0.0f);
            enableAnims.put(m, m.isEnabled() ? 1.0f : 0.0f);
            hoverAnims.put(m, 0.0f);
            searchMatchAnims.put(m, 1.0f);
            bestMatchAnims.put(m, 0.0f);
        }
        columnsBuilt = true;
    }

    private static Module findModuleByName(List<Module> modules, String name) {
        for (Module m : modules) {
            if (m.getName().equalsIgnoreCase(name)) {
                return m;
            }
        }
        return null;
    }

    public void onOpen() {
        ensureColumnsBuilt();
        activeSlider = null;
        editingStringSetting = null;
        openModePopup = null;
        closingModePopup = null;
        configPopupOpen = false;
        configInputFocused = false;
        configInputText = "";
        modePopupAnim = 0.0f;
        closeSection();
        panelAnim = 0.0f;
        searchCaretAnimX = -1.0f;
        searchDraggingSelection = false;
        searchCursor = Mth.clamp(searchCursor, 0, searchText.length());
        searchSelectionEnd = Mth.clamp(searchSelectionEnd, 0, searchText.length());
        lastFrameNanos = System.nanoTime();
        String filter = searchText.trim();
        for (Module m : ModuleManager.getInstance().getModules()) {
            m.getExpandAnimation().setValue(m.isExpanded() ? 1.0f : 0.0f);
            drawerAnims.put(m, m.isExpanded() ? 1.0f : 0.0f);
            enableAnims.put(m, m.isEnabled() ? 1.0f : 0.0f);
            boolean matches = filter.isEmpty() || parent.matchesSearchQuery(m, filter);
            searchMatchAnims.put(m, matches ? 1.0f : 0.0f);
            bestMatchAnims.put(m, 0.0f);
        }
    }

    public void onCloseCleanup() {
        searchBoxFocused = false;
        searchDraggingSelection = false;
        activeSlider = null;
        editingStringSetting = null;
        openModePopup = null;
        closingModePopup = null;
        configPopupOpen = false;
        configInputFocused = false;
        configInputText = "";
        modePopupAnim = 0.0f;
        closeSection();
        panelAnim = 0.0f;
    }

    public boolean isTextInputFocused() {
        if (panelOpen) return inventoryPanel && InventoryConfigPanel.isTyping();
        return searchBoxFocused || editingStringSetting != null;
    }

    public float toVirtualX(double screenMouseX) {
        return (float) ((screenMouseX - viewOffsetX) / Math.max(0.1f, currentViewScale));
    }

    public float toVirtualY(double screenMouseY) {
        return (float) ((screenMouseY - viewOffsetY) / Math.max(0.1f, currentViewScale));
    }

    private float snapX(float vx) {
        if (!snapActive) return vx;
        float gx = viewOffsetX + vx * currentViewScale;
        float snapped = Math.round(gx * mcGuiScale) / mcGuiScale;
        return (snapped - viewOffsetX) / Math.max(0.1f, currentViewScale);
    }

    private float snapY(float vy) {
        if (!snapActive) return vy;
        float gy = viewOffsetY + vy * currentViewScale;
        float snapped = Math.round(gy * mcGuiScale) / mcGuiScale;
        return (snapped - viewOffsetY) / Math.max(0.1f, currentViewScale);
    }

    public void render(GuiGraphicsExtractor context, int screenW, int screenH, int mouseX, int mouseY, float animProgress, boolean frostCaptured) {
        ensureColumnsBuilt();
        hitRegions.clear();

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.05f);
        lastFrameNanos = now;

        boolean smooth = ClientSettings.animationsEnabled();
        float speedMult = Mth.clamp(ClientSettings.getSpeedMultiplier(), 0.4f, 2.5f);

        float fitScale = Math.min((screenW - 6.0f) / DESIGN_W, (screenH - 6.0f) / DESIGN_H);
        float userScaleBias = Mth.clamp(0.55f + 0.45f * ClientSettings.getGuiScale(), 0.80f, 1.20f);
        float targetScale = Math.clamp(fitScale, 0.40f, 1.45f) * userScaleBias;
        if (targetScale * DESIGN_W > screenW - 4.0f) {
            targetScale = Math.max(0.35f, (screenW - 4.0f) / DESIGN_W);
        }
        if (targetScale * DESIGN_H > screenH - 4.0f) {
            targetScale = Math.min(targetScale, Math.max(0.35f, (screenH - 4.0f) / DESIGN_H));
        }

        Minecraft mc = Minecraft.getInstance();
        mcGuiScale = (mc != null && mc.getWindow() != null) ? Math.max(1.0f, (float) mc.getWindow().getGuiScale()) : 2.0f;

        currentViewScale = targetScale;
        float rawOffX = (screenW - DESIGN_W * currentViewScale) * 0.5f;
        float rawOffY = (screenH - DESIGN_H * currentViewScale) * 0.5f;
        viewOffsetX = (float) Math.round(rawOffX * mcGuiScale) / mcGuiScale;
        viewOffsetY = (float) Math.round(rawOffY * mcGuiScale) / mcGuiScale;

        float vMouseX = toVirtualX(mouseX);
        float vMouseY = toVirtualY(mouseY);
        float rawP = Mth.clamp(animProgress, 0.0f, 1.0f);
        if (rawP <= 0.01f) return;
        snapActive = rawP >= 0.999f;

        String openMode = ClientSettings.getOpenAnimationMode();
        int accent = resolveAccent();
        float tintDensity = Mth.lerp(Mth.clamp(ClientSettings.getGuiBgOpacity(), 0.30f, 1.0f), 0.52f, 0.85f);

        searchFocusAnim = damp(searchFocusAnim, searchBoxFocused ? 1.0f : 0.0f, smooth ? 14.0f * speedMult : 999.0f, dt);

        context.pose().pushMatrix();
        context.pose().translate(viewOffsetX, viewOffsetY);
        context.pose().scale(currentViewScale, currentViewScale);

        if ("Lens".equals(openMode) && rawP < 0.999f) {
            float lensP = easeOutQuint(rawP);
            float lensScale = Mth.lerp(lensP, 0.88f, 1.0f);
            float pivX = DESIGN_W * 0.5f;
            float pivY = DESIGN_H * 0.5f;
            context.pose().pushMatrix();
            context.pose().translate(pivX, pivY);
            context.pose().scale(lensScale, lensScale);
            context.pose().translate(-pivX, -pivY);
            renderTopBar(context, vMouseX, vMouseY, lensP, tintDensity, accent, frostCaptured, dt, smooth, speedMult, openMode);
            renderColumns(context, vMouseX, vMouseY, rawP, tintDensity, accent, frostCaptured, dt, smooth, speedMult, openMode);
            renderBottomBar(context, rawP, openMode);
            context.pose().popMatrix();
        } else {
            renderTopBar(context, vMouseX, vMouseY, rawP, tintDensity, accent, frostCaptured, dt, smooth, speedMult, openMode);
            renderColumns(context, vMouseX, vMouseY, rawP, tintDensity, accent, frostCaptured, dt, smooth, speedMult, openMode);
            renderBottomBar(context, rawP, openMode);
        }

        renderModePopup(context, vMouseX, vMouseY, rawP, accent, frostCaptured, dt, smooth, speedMult);
        renderConfigPopup(context, vMouseX, vMouseY, rawP, accent, frostCaptured, dt, smooth, speedMult);

        context.pose().popMatrix();

        renderSectionModal(context, screenW, screenH, mouseX, mouseY, rawP, accent, frostCaptured, dt, smooth, speedMult);
    }

    private void renderTopBar(GuiGraphicsExtractor context, float mx, float my, float rawP, float tintDensity, int accent,
                              boolean frostCaptured, float dt, boolean smooth, float speedMult, String openMode) {
        float barP = computeElementProgress(rawP, 0.0f, 0.58f, openMode);
        if (barP <= 0.01f) return;

        float x = (DESIGN_W - TOP_BAR_W) * 0.5f;
        float y = TOP_BAR_Y;
        float w = TOP_BAR_W;
        float h = TOP_BAR_H;

        float slideY = switch (openMode) {
            case "Призма" -> (1.0f - easeOutBackSoft(barP)) * -12.0f;
            case "Веер" -> (1.0f - easeOutQuint(barP)) * -12.0f;
            case "Сборка" -> (1.0f - easeOutQuart(barP)) * -18.0f;
            case "Волна" -> (1.0f - easeOutSine(barP)) * -10.0f;
            case "Простая" -> (1.0f - easeOutCubic(barP)) * -8.0f;
            default -> 0.0f;
        };
        float scale = ("Призма".equals(openMode) || "Сборка".equals(openMode))
                ? Mth.lerp(easeOutQuint(barP), 0.96f, 1.0f)
                : 1.0f;

        float alpha = easeOutCubic(barP);
        float pivX = x + w * 0.5f;
        float pivY = y + h * 0.5f;

        context.pose().pushMatrix();
        context.pose().translate(pivX, pivY + slideY);
        if (Math.abs(scale - 1.0f) > 0.0005f) {
            context.pose().scale(scale, scale);
        }
        context.pose().translate(-pivX, -pivY);

        drawGlassPanel(context, x, y, w, h, 10.0f, COL_PANEL, tintDensity * alpha, frostCaptured);

        // Two-stage typography reveal
        float typeReveal = "Выкл".equals(openMode) ? 1.0f : smoothstep(Mth.clamp((barP - 0.14f) / 0.76f, 0.0f, 1.0f));
        float typeAlpha = alpha * typeReveal;
        float typeSlideX = "Выкл".equals(openMode) ? 0.0f : (1.0f - typeReveal) * -5.0f;

        // Left: clean PNG egg logo (18x18) + "Egg Visuals" + version
        float bx = x + 12.0f;
        float cy = y + h * 0.5f;
        float logoSize = 18.0f;
        float logoX = snapX(bx);
        float logoY = snapY(cy - logoSize * 0.5f);
        IconRenderer.drawTextureFloat(context, EGG_LOGO, logoX, logoY,
                logoSize, logoSize, ColorUtil.withAlphaFloat(0xFFFFFFFF, typeAlpha));

        Font sansMed = Fonts.b;
        Font sansReg = Fonts.sfRegular;
        Font mono = Fonts.sfRegular;

        float titleX = bx + 26.0f;
        float titleSize = 12.5f;
        String brand = "Egg Visuals";
        sansMed.a(Render2D.getMatrix(context), brand, snapX(titleX + typeSlideX), snapY(sansMed.a(brand, titleSize, cy)), titleSize,
                ColorUtil.withAlphaFloat(TEXT_PRIMARY, typeAlpha));
        float titleW = sansMed.a(brand, titleSize);

        float verSize = 10.0f;
        String gameVersion = net.minecraft.SharedConstants.getCurrentVersion().name();
        mono.a(Render2D.getMatrix(context), gameVersion, snapX(titleX + titleW + 8.0f + typeSlideX),
                snapY(mono.a(gameVersion, verSize, cy)), verSize, ColorUtil.withAlphaFloat(TEXT_MUTED, typeAlpha));

        // Fit search between the measured brand and the right-hand controls.
        float sh = 22f;
        float gearSize = sh;
        float gx = x + w - 12f - gearSize;
        String cfgName = truncate(mono, ConfigManager.getCurrentConfig(), 11f, 66f);
        float cfgW = mono.a(cfgName, 11f) + 32f;
        float cfgX = snapX(gx - 6f - cfgW);
        String cosLabel = "Косметика";
        float cosW = sansMed.a(cosLabel, 11f) + 16f;
        float cosX = snapX(cfgX - 6f - cosW);
        float sx = snapX(titleX + titleW + 8f + mono.a(gameVersion, verSize) + 16f);
        String invLabel = "Инвентарь";
        float invW = sansMed.a(invLabel, 11f) + 16f;
        float invX = snapX(cosX - 6f - invW);
        float sw = invX - 6f - sx;
        float sy = snapY(y + (h - sh) * 0.5f);
        boolean searchHover = mx >= sx && mx <= sx + sw && my >= sy && my <= sy + sh;

        int sBg = ColorUtil.withAlphaFloat(searchHover || searchBoxFocused ? COL_CONTROL_HOVER : COL_CONTROL, 0.94f * typeAlpha);
        Render2D.drawRoundedRect(context, sx, sy, sw, sh, 6.0f, sBg);
        if (searchFocusAnim > 0.02f) {
            drawFlushOutline(context, sx, sy, sw, sh, 6.0f, 1.0f,
                    ColorUtil.withAlphaFloat(accent, 0.52f * searchFocusAnim * typeAlpha));
        } else if (searchHover) {
            drawFlushOutline(context, sx, sy, sw, sh, 6.0f, 1.0f,
                    ColorUtil.rgba(195, 202, 218, (int) (24 * typeAlpha)));
        }

        int searchIconCol = ColorUtil.lerp(TEXT_MUTED, accent, searchFocusAnim * 0.85f);
        Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_SEARCH, snapX(sx + 13.0f), snapY(sy + sh * 0.5f), 11.0f,
                ColorUtil.withAlphaFloat(searchIconCol, typeAlpha), 0.0f);

        searchCursor = Mth.clamp(searchCursor, 0, searchText.length());
        searchSelectionEnd = Mth.clamp(searchSelectionEnd, 0, searchText.length());

        String displaySearch = searchText.isEmpty() && !searchBoxFocused ? "Поиск..." : searchText;
        int searchCol = searchText.isEmpty() && !searchBoxFocused ? TEXT_MUTED : TEXT_PRIMARY;
        float stSize = 11.0f;
        float stX = snapX(sx + 25.0f);
        float stY = snapY(sansReg.a("Поиск...", stSize, sy + sh * 0.5f));
        float maxTextW = sw - (searchText.isEmpty() ? 34.0f : 50.0f);
        lastSearchTextOriginX = stX;
        lastSearchMaxTextW = maxTextW;

        float caretOffset = searchText.isEmpty() ? 0.0f : sansReg.a(searchText.substring(0, searchCursor), stSize);
        float fullTextW = searchText.isEmpty() ? 0.0f : sansReg.a(searchText, stSize);
        if (searchText.isEmpty()) {
            searchScrollX = 0.0f;
        } else {
            if (caretOffset - searchScrollX > maxTextW - 3.0f) {
                searchScrollX = caretOffset - (maxTextW - 3.0f);
            } else if (caretOffset - searchScrollX < 2.0f) {
                searchScrollX = Math.max(0.0f, caretOffset - 2.0f);
            }
            float maxScroll = Math.max(0.0f, fullTextW - maxTextW + 4.0f);
            searchScrollX = Mth.clamp(searchScrollX, 0.0f, maxScroll);
        }

        Render2D.enableScissor(context, stX - 2.0f, sy + 2.0f, stX + maxTextW + 2.0f, sy + sh - 2.0f);
        float drawTextX = stX - (searchText.isEmpty() ? 0.0f : searchScrollX);
        if (searchBoxFocused && searchCursor != searchSelectionEnd && !searchText.isEmpty()) {
            int selMin = Math.min(searchCursor, searchSelectionEnd);
            int selMax = Math.max(searchCursor, searchSelectionEnd);
            float selX1 = drawTextX + sansReg.a(searchText.substring(0, selMin), stSize);
            float selX2 = drawTextX + sansReg.a(searchText.substring(0, selMax), stSize);
            Render2D.drawRoundedRect(context, selX1 - 0.5f, sy + 4.0f, Math.max(2.0f, selX2 - selX1 + 1.0f),
                    sh - 8.0f, 3.0f, ColorUtil.withAlphaFloat(accent, 0.36f * typeAlpha));
        }
        sansReg.a(Render2D.getMatrix(context), displaySearch, drawTextX, stY, stSize,
                ColorUtil.withAlphaFloat(searchCol, typeAlpha));

        if (searchBoxFocused) {
            float targetCaretX = drawTextX + caretOffset + 0.5f;
            if (searchCaretAnimX < 0.0f) searchCaretAnimX = targetCaretX;
            searchCaretAnimX = damp(searchCaretAnimX, targetCaretX, smooth ? 26.0f * speedMult : 999.0f, dt);
            long sinceActivity = System.currentTimeMillis() - lastSearchActivityMillis;
            float pulse = (sinceActivity < 450L || (System.currentTimeMillis() % 1000L) < 550L) ? 0.92f : 0.25f;
            Render2D.drawRoundedRect(context, searchCaretAnimX, sy + 5.0f, 1.2f, 14.0f, 0.6f,
                    ColorUtil.withAlphaFloat(accent, pulse * typeAlpha));
        } else {
            searchCaretAnimX = -1.0f;
        }
        Render2D.disableScissor(context);

        if (searchText.isEmpty()) {
            hitRegions.add(new HitRect(sx, sy, sw, sh, () -> onSearchBoxMouseDown(lastClickVirtualX), null, null));
        } else {
            float clearSize = 16.0f;
            float clearX = sx + sw - clearSize - 4.0f;
            float clearY = sy + (sh - clearSize) * 0.5f;
            boolean clearHover = mx >= clearX && mx <= clearX + clearSize && my >= clearY && my <= clearY + clearSize;
            Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CROSS, clearX + clearSize * 0.5f, clearY + clearSize * 0.5f,
                    8.5f, ColorUtil.withAlphaFloat(clearHover ? TEXT_PRIMARY : TEXT_MUTED, typeAlpha), 0.0f);
            hitRegions.add(new HitRect(sx, sy, sw - clearSize - 6.0f, sh, () -> onSearchBoxMouseDown(lastClickVirtualX), null, null));
            hitRegions.add(new HitRect(clearX - 2.0f, sy, clearSize + 6.0f, sh, () -> {
                searchText = "";
                searchCursor = 0;
                searchSelectionEnd = 0;
                searchScrollX = 0.0f;
                searchDraggingSelection = false;
                resetScrolls();
                GuiSoundManager.playClick();
            }, null, null));
        }

        // Right cluster: Config selector + Settings gear (style switcher is inside ClientSettings)
        float gy = y + (h - gearSize) * 0.5f;
        boolean gearHover = mx >= gx && mx <= gx + gearSize && my >= gy && my <= gy + gearSize;
        Module csMod = ModuleManager.getInstance().getModule(ClientSettings.class);
        boolean csExpanded = csMod != null && csMod.isExpanded();
        gearHoverAnim = damp(gearHoverAnim, (gearHover || csExpanded) ? 1.0f : 0.0f, smooth ? 12.0f * speedMult : 999.0f, dt);

        if (gearHoverAnim > 0.02f) {
            Render2D.drawRoundedRect(context, gx, gy, gearSize, gearSize, 6.0f,
                    ColorUtil.withAlphaFloat(COL_CONTROL_HOVER, 0.90f * gearHoverAnim * typeAlpha));
            drawFlushOutline(context, gx, gy, gearSize, gearSize, 6.0f, 1.0f,
                    ColorUtil.rgba(195, 202, 218, (int) (24 * gearHoverAnim * typeAlpha)));
        } else {
            Render2D.drawRoundedRect(context, gx, gy, gearSize, gearSize, 6.0f,
                    ColorUtil.withAlphaFloat(COL_CONTROL, 0.85f * typeAlpha));
        }
        int gearCol = ColorUtil.lerp(TEXT_SECONDARY, TEXT_PRIMARY, gearHoverAnim);
        Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_GEAR, snapX(gx + gearSize * 0.5f), snapY(gy + gearSize * 0.5f), 12.5f,
                ColorUtil.withAlphaFloat(gearCol, typeAlpha), 0.0f);
        hitRegions.add(new HitRect(gx, gy, gearSize, gearSize, this::focusClientSettings, null, null));

        float cfgY = sy;
        float cfgH = sh;
        configPopupX = Mth.clamp(cfgX + cfgW - CONFIG_POPUP_W, 8.0f, DESIGN_W - CONFIG_POPUP_W - 8.0f);
        configPopupY = y + h + 6.0f;
        boolean cfgHover = mx >= cfgX && mx <= cfgX + cfgW && my >= cfgY && my <= cfgY + cfgH;
        Render2D.drawRoundedRect(context, cfgX, cfgY, cfgW, cfgH, 6.0f,
                ColorUtil.withAlphaFloat(cfgHover || configPopupOpen ? COL_CONTROL_HOVER : COL_CONTROL, 0.88f * typeAlpha));
        if (configPopupOpen) {
            drawFlushOutline(context, cfgX, cfgY, cfgW, cfgH, 6.0f, 1.0f,
                    ColorUtil.withAlphaFloat(accent, 0.58f * typeAlpha));
        }
        Render2D.drawRoundedRect(context, cfgX + 7.0f, cy - 2.5f, 5.0f, 5.0f, 2.5f, ColorUtil.withAlphaFloat(accent, typeAlpha));
        mono.a(Render2D.getMatrix(context), cfgName, snapX(cfgX + 16.0f), snapY(mono.a(cfgName, 11.0f, cy)), 11.0f,
                ColorUtil.withAlphaFloat(cfgHover || configPopupOpen ? TEXT_PRIMARY : TEXT_SECONDARY, typeAlpha));
        Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CHEVRON, snapX(cfgX + cfgW - 9.0f), snapY(cy), 9.0f,
                ColorUtil.withAlphaFloat(cfgHover || configPopupOpen ? TEXT_PRIMARY : TEXT_MUTED, typeAlpha),
                configPopupAnim * 180.0f);
        hitRegions.add(new HitRect(cfgX, cfgY, cfgW, cfgH, this::toggleConfigPopup, this::cycleConfig, null));

        for (int i = 0; i < 2; i++) {
            boolean inventory = i == 0;
            String label = inventory ? invLabel : cosLabel;
            float sectionX = inventory ? invX : cosX;
            float bw = inventory ? invW : cosW;
            boolean selected = panelOpen && inventoryPanel == inventory;
            boolean hover = mx >= sectionX && mx <= sectionX + bw && my >= sy && my <= sy + sh;
            Render2D.drawRoundedRect(context, sectionX, sy, bw, sh, 6f,
                    ColorUtil.withAlphaFloat(hover || selected ? COL_CONTROL_HOVER : COL_CONTROL, .85f * typeAlpha));
            if (selected) drawFlushOutline(context, sectionX, sy, bw, sh, 6f, 1f, ColorUtil.withAlphaFloat(accent, .6f * typeAlpha));
            sansMed.a(Render2D.getMatrix(context), label, snapX(sectionX + 8f), snapY(sansMed.a(label, 11f, cy)), 11f,
                    ColorUtil.withAlphaFloat(hover || selected ? TEXT_PRIMARY : TEXT_SECONDARY, typeAlpha));
            hitRegions.add(new HitRect(sectionX, sy, bw, sh, () -> openSection(inventory), null, null));
        }

        context.pose().popMatrix();
    }

    private void renderColumns(GuiGraphicsExtractor context, float mx, float my, float rawP, float tintDensity, int accent,
                               boolean frostCaptured, float dt, boolean smooth, float speedMult, String openMode) {
        String filter = searchText.trim().toLowerCase(Locale.ROOT);
        float maxColH = COL_MAX_BOTTOM - COL_START_Y;
        float speed = smooth ? 12.5f * speedMult : 999.0f;
        boolean modePopupBlocking = (openModePopup != null && modePopupAnim > 0.25f)
                || (configPopupOpen && configPopupAnim > 0.25f);

        Module bestSearchModule = null;
        if (!filter.isEmpty()) {
            int bestScore = 0;
            for (DropdownColumn col : columns) {
                for (Module m : col.modules) {
                    int score = parent.scoreSearchMatch(m, filter);
                    if (score > bestScore) {
                        bestScore = score;
                        bestSearchModule = m;
                    }
                }
            }
        }

        this.currentBestSearchModule = bestSearchModule;

        for (int c = 0; c < columns.size(); c++) {
            DropdownColumn col = columns.get(c);
            float colDelay = switch (openMode) {
                case "Призма" -> Math.abs(c - 2) * 0.11f;
                case "Веер" -> c * 0.085f;
                case "Сборка" -> (c % 2 == 0 ? 0.05f : 0.14f);
                case "Волна" -> c * 0.07f;
                default -> 0.0f;
            };
            float colDuration = switch (openMode) {
                case "Призма" -> 0.68f;
                case "Веер" -> 0.62f;
                case "Сборка" -> 0.72f;
                case "Волна" -> 0.72f;
                default -> 1.0f;
            };
            float colP = computeElementProgress(rawP, colDelay, colDuration, openMode);
            if (colP <= 0.01f) continue;

            float colAlpha = easeOutCubic(colP);
            float easeCol = "Призма".equals(openMode) ? easeOutBackSoft(colP) : easeOutQuint(colP);

            float colShiftX = switch (openMode) {
                case "Призма" -> (c - 2) * 8.0f * (1.0f - easeOutQuint(colP));
                case "Веер" -> -16.0f * (1.0f - easeCol);
                default -> 0.0f;
            };
            float colShiftY = switch (openMode) {
                case "Призма" -> (1.0f - easeCol) * (16.0f + Math.abs(c - 2) * 4.0f);
                case "Веер" -> (1.0f - easeCol) * 18.0f;
                case "Сборка" -> (c % 2 == 0 ? 24.0f : -24.0f) * (1.0f - easeOutQuart(colP));
                case "Волна" -> (1.0f - easeOutSine(colP)) * 16.0f;
                case "Простая" -> (1.0f - easeOutCubic(colP)) * 8.0f;
                default -> 0.0f;
            };
            float colScale = switch (openMode) {
                case "Призма", "Веер" -> Mth.lerp(easeOutQuint(colP), 0.935f, 1.0f);
                case "Сборка" -> Mth.lerp(easeOutQuart(colP), 0.96f, 1.0f);
                default -> 1.0f;
            };

            float cx = snapX(COL_START_X + c * (COL_W + COL_GAP));
            float cy = snapY(COL_START_Y);

            int matchedCount = 0;
            float searchSpeed = smooth ? 13.5f * speedMult : 999.0f;
            for (Module m : col.modules) {
                boolean matches = filter.isEmpty() || parent.matchesSearchQuery(m, filter);
                if (matches) matchedCount++;
                float curS = searchMatchAnims.getOrDefault(m, matches ? 1.0f : 0.0f);
                float nextS = damp(curS, matches ? 1.0f : 0.0f, searchSpeed, dt);
                if (Math.abs(nextS - (matches ? 1.0f : 0.0f)) < 0.004f) {
                    nextS = matches ? 1.0f : 0.0f;
                }
                searchMatchAnims.put(m, nextS);

                float targetBest = (m == bestSearchModule) ? 1.0f : 0.0f;
                float curBest = bestMatchAnims.getOrDefault(m, 0.0f);
                float nextBest = damp(curBest, targetBest, searchSpeed, dt);
                if (Math.abs(nextBest - targetBest) < 0.004f) {
                    nextBest = targetBest;
                }
                bestMatchAnims.put(m, nextBest);

                boolean targetExpanded = hasVisibleSettings(m) && m.isExpanded();
                float curD = smooth ? m.getExpandAnimation().getValue() : (targetExpanded ? 1.0f : 0.0f);
                drawerAnims.put(m, curD);
            }

            emptyAnims[c] = damp(emptyAnims[c], matchedCount == 0 ? 1.0f : 0.0f, searchSpeed, dt);

            float topInset = LIST_INSET;
            float bottomInset = LIST_INSET;
            float maxViewportH = maxColH - COL_HEADER_H - (topInset + bottomInset);
            float contentH = computeColumnContentHeight(col.modules, smooth);
            float viewportH = Math.min(contentH, maxViewportH);
            float minBodyH = matchedCount == 0 ? 36.0f : Math.min(contentH, ROW_H + COL_PAD_Y * 2.0f);
            float totalColH = snapY(COL_HEADER_H + topInset + bottomInset + Math.max(minBodyH, viewportH)) - snapY(0.0f);
            if (totalColH < COL_HEADER_H + 20.0f) {
                totalColH = COL_HEADER_H + topInset + bottomInset + Math.max(minBodyH, viewportH);
            }

            colMaxScrolls[c] = Math.max(0.0f, contentH - viewportH);
            colTargetScrolls[c] = Mth.clamp(colTargetScrolls[c], 0.0f, colMaxScrolls[c]);
            colScrolls[c] = damp(colScrolls[c], colTargetScrolls[c], smooth ? 18.0f : 999.0f, dt);
            if (Math.abs(colScrolls[c] - colTargetScrolls[c]) < 0.25f) {
                colScrolls[c] = colTargetScrolls[c];
            }

            float pivX = cx + COL_W * 0.5f;
            float pivY = cy + totalColH * 0.35f;

            context.pose().pushMatrix();
            context.pose().translate(pivX + colShiftX, pivY + colShiftY);
            if (Math.abs(colScale - 1.0f) > 0.0005f) {
                context.pose().scale(colScale, colScale);
            }
            context.pose().translate(-pivX, -pivY);

            drawGlassPanel(context, cx, cy, COL_W, totalColH, 10.0f, COL_PANEL, tintDensity * colAlpha, frostCaptured, false);

            float clipHdrTop = snapY(cy);
            float clipHdrBot = snapY(cy + COL_HEADER_H);
            Render2D.enableScissor(context, snapX(cx + 0.5f), clipHdrTop, snapX(cx + COL_W - 0.5f), clipHdrBot);
            Render2D.drawRoundedRect(context, cx + 0.5f, cy + 0.5f, COL_W - 1.0f, COL_HEADER_H + 10.0f, 9.5f,
                    ColorUtil.withAlphaFloat(COL_HEADER, 0.34f * colAlpha));
            Render2D.disableScissor(context);

            // Header typography reveal
            float hdrTextP = "Выкл".equals(openMode)
                    ? 1.0f
                    : smoothstep(Mth.clamp((colP - 0.14f) / 0.72f, 0.0f, 1.0f));
            float hdrAlpha = colAlpha * hdrTextP;
            float hdrSlideX = (1.0f - hdrTextP) * -5.0f;

            float hcy = cy + COL_HEADER_H * 0.5f;
            Fonts.a.drawCentered(Render2D.getMatrix(context), col.glyph, snapX(cx + COL_PAD_X + 8f + hdrSlideX), snapY(hcy), 14.5f,
                    ColorUtil.withAlphaFloat(TEXT_SECONDARY, hdrAlpha), 0.0f);
            Fonts.b.a(Render2D.getMatrix(context), col.title, snapX(cx + COL_PAD_X + LABEL_X + hdrSlideX), snapY(Fonts.b.a(col.title, 13.0f, hcy)), 13.0f,
                    ColorUtil.withAlphaFloat(TEXT_PRIMARY, hdrAlpha));

            String countStr = String.valueOf(matchedCount);
            float countW = Fonts.sfRegular.a(countStr, 10.0f);
            Fonts.sfRegular.a(Render2D.getMatrix(context), countStr, snapX(cx + COL_W - COL_PAD_X - 5f - countW),
                    snapY(Fonts.sfRegular.a(countStr, 10.0f, hcy)), 10.0f,
                    ColorUtil.withAlphaFloat(filter.isEmpty() ? TEXT_MUTED : accent, hdrAlpha));

            // Header hairline cleanly above scrollable viewport
            Render2D.drawRoundedRect(context, cx + 1.5f, clipHdrBot, COL_W - 3.0f, 1.0f, 0.0f,
                    ColorUtil.rgba(255, 255, 255, (int) (18 * colAlpha)));

            // Pixel-snapped scrollable viewport respecting header buffer & bottom corner radius
            float listTop = snapY(cy + COL_HEADER_H + topInset);
            float listBottom = snapY(cy + totalColH - bottomInset);
            Render2D.enableScissor(context, snapX(cx), listTop, snapX(cx + COL_W), listBottom);

            boolean colScrolling = Math.abs(colScrolls[c] - colTargetScrolls[c]) > 0.15f;
            float curY = listTop + COL_PAD_Y - colScrolls[c];
            float rowX = snapX(cx + COL_PAD_X);
            float rowW = COL_W - COL_PAD_X * 2.0f;
            int visibleIdx = 0;

            for (int i = 0; i < col.modules.size(); i++) {
                Module mod = col.modules.get(i);
                float rawSearchP = searchMatchAnims.getOrDefault(mod, 1.0f);
                if (rawSearchP <= 0.008f) continue;

                float searchEase = easeOutCubic(rawSearchP);
                float bestMatchP = bestMatchAnims.getOrDefault(mod, 0.0f) * searchEase;
                float fullDrawerH = computeDrawerHeight(mod, smooth);
                boolean hasSettings = hasVisibleSettings(mod) || fullDrawerH > 0.5f;
                float rawDrawerP = hasSettings ? drawerAnims.getOrDefault(mod, 0.0f) : 0.0f;
                float easedDrawerP = rawDrawerP * searchEase;

                float rowDelay = Math.min(visibleIdx * 0.022f, 0.26f);
                float rowEntrance = ("Выкл".equals(openMode) || "Простая".equals(openMode) || "Lens".equals(openMode))
                        ? 1.0f
                        : smoothstep(Mth.clamp((colP - 0.14f - rowDelay) / 0.56f, 0.0f, 1.0f));
                visibleIdx++;

                float rowAlpha = colAlpha * rowEntrance * searchEase;
                float rowShiftY = (1.0f - rowEntrance) * 5.0f + (1.0f - searchEase) * -3.0f;
                float slotRowH = ROW_H * searchEase;
                float slotGap = ROW_GAP * searchEase;
                float drawRowY = colScrolling ? (curY + rowShiftY) : snapY(curY + rowShiftY);

                if (drawRowY + slotRowH >= listTop && drawRowY <= listBottom && rowAlpha > 0.02f) {
                    if (searchEase < 0.99f) {
                        Render2D.enableScissor(context, rowX, Math.max(listTop, drawRowY),
                                rowX + rowW, Math.min(listBottom, drawRowY + slotRowH));
                    }
                    renderModuleRow(context, mod, rowX, drawRowY, rowW, ROW_H, mx, my, listTop, listBottom,
                            rowAlpha, (1.0f - rowEntrance) * -5.0f, accent, hasSettings, easedDrawerP, bestMatchP,
                            colShiftX, colShiftY, dt, smooth, speedMult, rawSearchP > 0.45f && !modePopupBlocking, !colScrolling, frostCaptured);
                    if (searchEase < 0.99f) {
                        Render2D.disableScissor(context);
                    }
                }
                curY += slotRowH + slotGap;

                if (easedDrawerP > 0.006f && fullDrawerH > 0.5f) {
                    float animDrawerH = fullDrawerH * easedDrawerP;
                    float drawDrawerY = colScrolling ? (curY + rowShiftY) : snapY(curY + rowShiftY);
                    if (drawDrawerY + animDrawerH >= listTop && drawDrawerY <= listBottom) {
                        renderModuleDrawer(context, mod, rowX, drawDrawerY, rowW, animDrawerH, fullDrawerH,
                                easedDrawerP, mx, my, listTop, listBottom, rowAlpha, accent, colShiftX, colShiftY, dt, smooth, speedMult, !modePopupBlocking, !colScrolling);
                    }
                    curY += animDrawerH + slotGap;
                }
            }

            if (emptyAnims[c] > 0.02f) {
                float empAlpha = colAlpha * easeOutCubic(emptyAnims[c]);
                float empY = snapY(listTop + 12.0f + (1.0f - emptyAnims[c]) * 4.0f);
                Fonts.sfRegular.a(Render2D.getMatrix(context), "Ничего не найдено", snapX(cx + COL_PAD_X + 2.0f), empY, 11.0f,
                        ColorUtil.withAlphaFloat(TEXT_MUTED, empAlpha));
            }

            Render2D.disableScissor(context);

            // Flush slate-grey outer column border matching Figma
            drawFlushOutline(context, cx, cy, COL_W, totalColH, 10.0f, 1.0f,
                    ColorUtil.rgba(195, 202, 218, (int) (12 * colAlpha)));

            context.pose().popMatrix();
        }
    }

    private void renderModuleRow(GuiGraphicsExtractor context, Module mod, float x, float y, float w, float h,
                                 float mx, float my, float clipTop, float clipBot, float alpha, float textSlideX, int accent,
                                 boolean hasSettings, float drawerProgress, float bestMatchP, float colShiftX, float colShiftY,
                                 float dt, boolean smooth, float speedMult, boolean interactive, boolean snapText, boolean frostCaptured) {
        boolean enabled = mod.isEnabled();
        boolean hovered = interactive && mx >= x && mx <= x + w && my >= Math.max(y, clipTop) && my <= Math.min(y + h, clipBot);
        boolean isListening = parent.listeningKeybindModule == mod;

        float speed = smooth ? 14.0f * speedMult : 999.0f;
        float hAnim = damp(hoverAnims.getOrDefault(mod, 0.0f), hovered ? 1.0f : 0.0f, speed, dt);
        float eAnim = damp(enableAnims.getOrDefault(mod, enabled ? 1.0f : 0.0f), enabled ? 1.0f : 0.0f, speed, dt);
        hoverAnims.put(mod, hAnim);
        enableAnims.put(mod, eAnim);

        float midY = y + h * 0.5f;
        float hover = Math.max(hAnim, drawerProgress);
        if (bestMatchP > 0.01f) {
            float opacity = bestMatchP * alpha;
            float t = (System.nanoTime() & 0x7FFFFFFFL) * 1.0e-9f;
            int tint = ColorUtil.lerp(accent, 0xFFFFFFFF, 0.28f);
            int hot = ColorUtil.lerp(accent, 0xFFFFFFFF, 0.62f);

            // Soft spotlight plate + hairline glass frame
            int leftCol = ColorUtil.withAlphaFloat(tint, 0.17f * opacity);
            int rightCol = ColorUtil.withAlphaFloat(accent, 0.045f * opacity);
            Render2D.drawGradientRect(context, x, y, w, h, 6f, leftCol, rightCol,
                    ColorUtil.withAlphaFloat(accent, 0.08f * opacity), rightCol);
            Draw2DProcessor.INSTANCE.drawOutline(Render2D.getMatrix(context), x, y, w, h, 6f, 0.75f,
                    ColorUtil.withAlphaFloat(tint, 0.28f * opacity));

            // Gliding specular light glint along top & bottom edges (same-RGB transparent stops to avoid dark fringes)
            float sweep = (t * 0.42f) % 1.0f;
            float sweepEnv = Mth.sin(sweep * (float) Math.PI);
            float edgeLeft = x + 6.0f;
            float edgeSpan = Math.max(8.0f, w - 12.0f);
            float glintW = edgeSpan * 0.45f;
            float glintX = edgeLeft + (edgeSpan - glintW) * sweep;
            float glintAlpha = sweepEnv * sweepEnv * 0.78f * opacity;
            if (glintAlpha > 0.01f) {
                int hotClear = ColorUtil.withAlphaFloat(hot, 0.0f);
                int hotPeak = ColorUtil.withAlphaFloat(hot, glintAlpha);
                Render2D.drawGradientRect(context, glintX, y, glintW * 0.5f, 1.0f, 0f,
                        hotClear, hotPeak, hotClear, hotPeak);
                Render2D.drawGradientRect(context, glintX + glintW * 0.5f, y, glintW * 0.5f, 1.0f, 0f,
                        hotPeak, hotClear, hotPeak, hotClear);

                float botX = edgeLeft + (edgeSpan - glintW) * (1.0f - sweep);
                int tintClear = ColorUtil.withAlphaFloat(tint, 0.0f);
                int tintPeak = ColorUtil.withAlphaFloat(tint, glintAlpha * 0.72f);
                Render2D.drawGradientRect(context, botX, y + h - 1.0f, glintW * 0.5f, 1.0f, 0f,
                        tintClear, tintPeak, tintClear, tintPeak);
                Render2D.drawGradientRect(context, botX + glintW * 0.5f, y + h - 1.0f, glintW * 0.5f, 1.0f, 0f,
                        tintPeak, tintClear, tintPeak, tintClear);
            }
        }

        if (hover > 0.02f) {
            Render2D.drawRoundedRect(context, x, y, w, h, 6.0f,
                    ColorUtil.withAlphaFloat(0x16FFFFFF, hover * alpha * (1f - 0.45f * bestMatchP)));
        }

        if (eAnim > 0.03f) {
            Draw2DProcessor.INSTANCE.a(Render2D.getMatrix(context), DynamicGuiTextures.getCheckmark(10),
                    x + 3f + 2f * bestMatchP, midY - 5f, 10f, 10f, 0f, ColorUtil.withAlphaFloat(TEXT_PRIMARY, eAnim * alpha));
        }

        // Right-side controls computed first so module title truncates cleanly before badges
        float rightEdge = x + w - 5f;
        float chevVis = hasSettings ? Math.max(hAnim * 0.85f, drawerProgress) : 0.0f;
        if (chevVis > 0.02f) {
            int chevCol = ColorUtil.lerp(TEXT_SECONDARY, TEXT_PRIMARY, drawerProgress);
            Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CHEVRON, snapX(rightEdge - 4.0f), snapY(midY), 10.0f,
                    ColorUtil.withAlphaFloat(chevCol, chevVis * alpha), drawerProgress * 180.0f);
        }
        if (hasSettings && (chevVis > 0.02f || isListening || mod.getKey() > 0)) rightEdge -= 14f;

        float textRightLimit = rightEdge - 4.0f;
        if (isListening || mod.getKey() > 0) {
            String keyLabel = isListening ? "..." : Keybinds.formatKey(mod.getKey());
            float kw = Keycap.width(keyLabel, 1f);
            float kx = snapText ? snapX(rightEdge - kw) : rightEdge - kw;
            Keycap.draw(Render2D.getMatrix(context), kx, midY, kw, 1f, keyLabel, alpha,
                    isListening || Keybinds.isKeyPressed(mod.getKey()) ? 1f : 0f, accent);
            textRightLimit = kx - 6f;
        } else if (bestMatchP > 0.08f) {
            float enterScale = 0.82f;
            float kw = Keycap.width("Enter", enterScale);
            float slide = (1.0f - bestMatchP) * 5.0f;
            float kx = (snapText ? snapX(rightEdge - kw) : rightEdge - kw) + slide;
            Keycap.draw(Render2D.getMatrix(context), kx, midY, kw, enterScale, "Enter",
                    alpha * bestMatchP * 0.92f, 0.35f * bestMatchP, accent);
            textRightLimit = Math.min(textRightLimit, kx - 5f);
        }

        // Uniform SF typography (12.0px) with calm hover/enabled/best-match color states
        Font f = (eAnim > 0.5f || bestMatchP > 0.5f) ? Fonts.b : Fonts.sfRegular;
        int idleText = ColorUtil.lerp(TEXT_SECONDARY, TEXT_PRIMARY, Math.max(hAnim * 0.45f, bestMatchP * 0.85f));
        int textCol = ColorUtil.lerp(idleText, TEXT_PRIMARY, eAnim);
        float rawTextX = x + LABEL_X + textSlideX;
        String dispName = truncate(f, mod.getName(), 12.0f, Math.max(0f, textRightLimit - rawTextX));
        float textX = snapText ? snapX(rawTextX) : rawTextX;
        float rawTextY = f.a(dispName, 12.0f, midY);
        float textY = snapText ? snapY(rawTextY) : rawTextY;
        f.a(Render2D.getMatrix(context), dispName, textX, textY, 12.0f,
                ColorUtil.withAlphaFloat(textCol, alpha));

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop,
                    () -> {
                        mod.toggle();
                        ConfigManager.save();
                        GuiSoundManager.playClick();
                    },
                    () -> {
                        if ("Cosmetics".equalsIgnoreCase(mod.getName())) {
                            openSection(false);
                        } else if (hasSettings) {
                            toggleModuleDrawer(mod);
                            GuiSoundManager.playClick();
                        }
                    },
                    () -> {
                        parent.listeningKeybindModule = (parent.listeningKeybindModule == mod) ? null : mod;
                        parent.listeningBindSetting = null;
                        GuiSoundManager.playClick();
                    }
            ));
        }
    }

    private void renderModuleDrawer(GuiGraphicsExtractor context, Module mod, float x, float y, float w, float animH,
                                    float fullH, float drawerP, float mx, float my, float clipTop, float clipBot,
                                    float alpha, int accent, float colShiftX, float colShiftY,
                                    float dt, boolean smooth, float speedMult, boolean interactive, boolean snapText) {
        if (animH <= 2.0f) return;

        float drawerAlpha = alpha * Mth.clamp(drawerP * 1.35f, 0.0f, 1.0f);
        Render2D.drawRoundedRect(context, x, y, w, animH, 6.0f, ColorUtil.withAlphaFloat(COL_RECESSED, 0.74f * drawerAlpha));
        drawFlushOutline(context, x, y, w, animH, 6.0f, 1.0f, ColorUtil.rgba(195, 202, 218, (int) (18 * drawerAlpha)));

        float dClipTop = snapY(Math.max(clipTop, y + 1.0f));
        float dClipBot = snapY(Math.min(clipBot, y + animH - 1.0f));
        if (dClipBot <= dClipTop) return;

        Render2D.enableScissor(context, snapX(x), dClipTop, snapX(x + w), dClipBot);

        float sx = snapX(x + DRAWER_PAD);
        float sw = w - DRAWER_PAD * 2.0f;
        boolean drawerAnimating = drawerP < 0.995f;
        boolean snapInDrawer = snapText && !drawerAnimating;
        float curY = y + DRAWER_PAD - (1.0f - drawerP) * 10.0f;
        int visibleIdx = 0;

        for (Setting s : mod.getSettings()) {
            float visP = smooth ? s.getVisibilityProgress() : (s.isVisible() ? 1.0f : 0.0f);
            if (visP <= 0.004f) continue;

            float itemDelay = Math.min(visibleIdx * 0.04f, 0.32f);
            float itemP = drawerP >= 0.995f
                    ? 1.0f
                    : easeOutCubic(Mth.clamp((drawerP - itemDelay) / 0.62f, 0.0f, 1.0f));
            float itemAlpha = drawerAlpha * itemP * visP;
            float itemOffY = (1.0f - itemP) * -5.0f + (1.0f - visP) * -4.0f;
            boolean itemInteractive = interactive && drawerP > 0.65f && visP > 0.65f;
            visibleIdx++;

            if (itemAlpha > 0.02f) {
                float drawY = snapInDrawer ? snapY(curY + itemOffY) : (curY + itemOffY);
                if (s instanceof ModeSetting mode) {
                    renderModeSetting(context, mode, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, accent, colShiftX, colShiftY, itemInteractive, snapInDrawer);
                } else if (s instanceof ColorSetting cs) {
                    renderColorSetting(context, cs, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, colShiftX, colShiftY, itemInteractive, snapInDrawer);
                } else if (s instanceof SliderSetting sl) {
                    renderSliderSetting(context, sl, sx, drawY, sw, SLIDER_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, accent, colShiftX, colShiftY, dt, smooth, speedMult, itemInteractive, snapInDrawer);
                } else if (s instanceof BooleanSetting bs) {
                    renderBoolSetting(context, bs, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, accent, colShiftX, colShiftY, dt, smooth, speedMult, itemInteractive, snapInDrawer);
                } else if (s instanceof BindSetting bind) {
                    renderBindSetting(context, bind, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, accent, colShiftX, colShiftY, itemInteractive, snapInDrawer);
                } else if (s instanceof ButtonSetting btn) {
                    renderButtonSetting(context, btn, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, colShiftX, colShiftY, itemInteractive, snapInDrawer);
                } else if (s instanceof StringSetting str) {
                    renderStringSetting(context, str, sx, drawY, sw, SETTING_ROW_H, mx, my, dClipTop, dClipBot,
                            itemAlpha, accent, colShiftX, colShiftY, itemInteractive, snapInDrawer);
                }
            }
            curY += (((s instanceof SliderSetting) ? SLIDER_ROW_H : SETTING_ROW_H) + DRAWER_GAP) * visP;
        }

        Render2D.disableScissor(context);
    }

    private void renderModeSetting(GuiGraphicsExtractor context, ModeSetting mode, float x, float y, float w, float h,
                                   float mx, float my, float clipTop, float clipBot, float alpha, int accent,
                                   float colShiftX, float colShiftY, boolean interactive, boolean snapText) {
        float midY = y + h * 0.5f;
        boolean popupOpen = openModePopup == mode;
        String label = truncate(Fonts.sfRegular, mode.getName(), 11.0f, w * 0.44f);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(Fonts.sfRegular.a(label, 11.0f, midY)) : Fonts.sfRegular.a(label, 11.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));

        String val = mode.get();
        float maxValW = w * 0.54f;
        String dispVal = truncate(Fonts.b, val, 11.0f, Math.max(32.0f, maxValW - 24f));
        float textW = Fonts.b.a(dispVal, 11.0f);
        float pillW = textW + 22.0f;
        float pillH = 22.0f;
        float pillX = snapText ? snapX(x + w - pillW) : (x + w - pillW);
        float pillY = snapText ? snapY(midY - pillH * 0.5f) : (midY - pillH * 0.5f);

        boolean hover = interactive && mx >= pillX && mx <= pillX + pillW && my >= Math.max(pillY, clipTop) && my <= Math.min(pillY + pillH, clipBot);
        Render2D.drawRoundedRect(context, pillX, pillY, pillW, pillH, 6.0f,
                ColorUtil.withAlphaFloat((hover || popupOpen) ? COL_CONTROL_HOVER : COL_CONTROL, alpha));
        drawFlushOutline(context, pillX, pillY, pillW, pillH, 6.0f, 1.0f,
                popupOpen ? ColorUtil.withAlphaFloat(accent, 0.60f * alpha)
                          : ColorUtil.rgba(195, 202, 218, (int) ((hover ? 36 : 24) * alpha)));

        float vx = snapText ? snapX(pillX + 8.0f) : (pillX + 8.0f);
        float vy = snapText ? snapY(Fonts.b.a(dispVal, 11.0f, midY)) : Fonts.b.a(dispVal, 11.0f, midY);
        Fonts.b.a(Render2D.getMatrix(context), dispVal, vx, vy, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));
        float chevX = snapText ? snapX(pillX + pillW - 7.0f) : (pillX + pillW - 7.0f);
        Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CHEVRON, chevX, snapText ? snapY(midY) : midY, 8.5f,
                ColorUtil.withAlphaFloat(popupOpen ? accent : TEXT_SECONDARY, alpha), popupOpen ? 180.0f : 0.0f);

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            // Left click opens full Mode dropdown list (1 click for any TargetESP / KillEffect style!); RMB quick-cycles
            float popW = computeModePopupWidth(mode, Math.max(pillW + 18.0f, 122.0f));
            float popAnchorRight = x + w + colShiftX;
            float popY = y + h + 3.0f + colShiftY;
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop,
                    () -> {
                        if (openModePopup == mode) {
                            closingModePopup = openModePopup;
                            openModePopup = null;
                        } else {
                            openModePopup = mode;
                            closingModePopup = null;
                            modePopupAnim = 0.0f;
                            modePopupW = popW;
                            modePopupX = Math.max(8.0f, popAnchorRight - popW);
                            modePopupY = popY;
                            modePopupAnchorW = pillW;
                            modePopupScroll = 0.0f;
                            modePopupTargetScroll = 0.0f;
                        }
                        GuiSoundManager.playClick();
                    },
                    () -> {
                        stepMode(mode, 1);
                        ConfigManager.save();
                        GuiSoundManager.playClick();
                    }, null));
        }
    }

    private void renderModePopup(GuiGraphicsExtractor context, float mx, float my, float guiAlpha, int accent,
                                 boolean frostCaptured, float dt, boolean smooth, float speedMult) {
        ModeSetting activeMode = openModePopup != null ? openModePopup : closingModePopup;
        float target = openModePopup != null ? 1.0f : 0.0f;
        modePopupAnim = damp(modePopupAnim, target, smooth ? 18.0f * speedMult : 999.0f, dt);
        if (activeMode == null || modePopupAnim <= 0.01f) {
            closingModePopup = null;
            return;
        }

        List<String> modes = activeMode.getModes();
        if (modes == null || modes.isEmpty()) return;

        float p = easeOutCubic(modePopupAnim);
        float alpha = guiAlpha * p;
        float itemH = 24.0f;
        float pad = 5.0f;
        int maxVisible = 7;
        float listH = Math.min(modes.size(), maxVisible) * itemH;
        float popH = listH + pad * 2.0f;
        float popW = modePopupW;

        float popX = snapX(Mth.clamp(modePopupX, 8.0f, DESIGN_W - popW - 8.0f));
        float rawPopY = modePopupY;
        if (rawPopY + popH > DESIGN_H - 8.0f) {
            rawPopY = Math.max(8.0f, modePopupY - popH - SETTING_ROW_H - 6.0f);
        }
        float popY = snapY(rawPopY);

        modePopupMaxScroll = Math.max(0.0f, modes.size() * itemH - listH);
        modePopupTargetScroll = Mth.clamp(modePopupTargetScroll, 0.0f, modePopupMaxScroll);
        modePopupScroll = damp(modePopupScroll, modePopupTargetScroll, smooth ? 18.0f : 999.0f, dt);

        float slideY = (1.0f - easeOutQuint(modePopupAnim)) * -6.0f;
        float scale = Mth.lerp(easeOutQuint(modePopupAnim), 0.96f, 1.0f);
        float pivX = popX + popW * 0.5f;
        float pivY = popY;

        context.pose().pushMatrix();
        context.pose().translate(pivX, pivY + slideY);
        if (Math.abs(scale - 1.0f) > 0.0005f) {
            context.pose().scale(scale, scale);
        }
        context.pose().translate(-pivX, -pivY);

        Render2D.drawShadow(context, popX, popY + 4.0f, popW, popH, 10.0f, 22.0f, ColorUtil.rgba(0, 0, 0, (int) (135 * alpha)));
        if (frostCaptured) {
            Draw2DProcessor.INSTANCE.drawRoundedBlur(Render2D.getMatrix(context), popX, popY, popW, popH, 10.0f, alpha);
        }
        Render2D.drawRoundedRect(context, popX, popY, popW, popH, 10.0f, ColorUtil.withAlphaFloat(COL_PANEL, 0.90f * alpha));
        drawFlushOutline(context, popX, popY, popW, popH, 10.0f, 1.0f, ColorUtil.rgba(195, 202, 218, (int) (30 * alpha)));

        float clipTop = snapY(popY + pad);
        float clipBot = snapY(popY + pad + listH);
        Render2D.enableScissor(context, popX, clipTop, popX + popW, clipBot);

        boolean popupScrolling = Math.abs(modePopupTargetScroll - modePopupScroll) > 0.35f;
        String cur = activeMode.get();
        float curY = clipTop - modePopupScroll;
        for (int i = 0; i < modes.size(); i++) {
            String mName = modes.get(i);
            boolean selected = mName.equals(cur);
            float rowX = popX + pad;
            float rowW = popW - pad * 2.0f;
            float drawRowY = popupScrolling ? curY : snapY(curY);
            boolean hov = openModePopup != null && mx >= rowX && mx <= rowX + rowW
                    && my >= Math.max(drawRowY, clipTop) && my <= Math.min(drawRowY + itemH, clipBot);

            if (drawRowY + itemH >= clipTop && drawRowY <= clipBot) {
                if (selected) {
                    Render2D.drawRoundedRect(context, rowX, drawRowY + 1.0f, rowW, itemH - 2.0f, 6.0f,
                            ColorUtil.rgba(255, 255, 255, (int) (24 * alpha)));
                } else if (hov) {
                    Render2D.drawRoundedRect(context, rowX, drawRowY + 1.0f, rowW, itemH - 2.0f, 6.0f,
                            ColorUtil.rgba(255, 255, 255, (int) (12 * alpha)));
                }

                Font f = selected ? Fonts.b : Fonts.sfRegular;
                String disp = truncate(f, mName, 11.0f, rowW - 16.0f);
                int tc = selected ? TEXT_PRIMARY : (hov ? TEXT_PRIMARY : TEXT_SECONDARY);
                float tx = popupScrolling ? (rowX + 8.0f) : snapX(rowX + 8.0f);
                float ty = popupScrolling ? f.a(disp, 11.0f, drawRowY + itemH * 0.5f) : snapY(f.a(disp, 11.0f, drawRowY + itemH * 0.5f));
                f.a(Render2D.getMatrix(context), disp, tx, ty, 11.0f, ColorUtil.withAlphaFloat(tc, alpha));
            }
            curY += itemH;
        }

        Render2D.disableScissor(context);
        context.pose().popMatrix();
    }

    private float computeModePopupWidth(ModeSetting mode, float minW) {
        float w = minW;
        for (String m : mode.getModes()) {
            w = Math.max(w, Fonts.b.a(m, 11.0f) + 28.0f);
        }
        return Math.min(w, 224.0f);
    }

    private void renderColorSetting(GuiGraphicsExtractor context, ColorSetting cs, float x, float y, float w, float h,
                                    float mx, float my, float clipTop, float clipBot, float alpha,
                                    float colShiftX, float colShiftY, boolean interactive, boolean snapText) {
        float midY = y + h * 0.5f;
        String label = truncate(Fonts.sfRegular, cs.getName(), 11.0f, w - 76.0f);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(Fonts.sfRegular.a(label, 11.0f, midY)) : Fonts.sfRegular.a(label, 11.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));

        float swSize = 16.0f;
        float swX = snapText ? snapX(x + w - swSize) : (x + w - swSize);
        float swY = snapText ? snapY(midY - swSize * 0.5f) : (midY - swSize * 0.5f);
        int col = cs.get() | 0xFF000000;
        Render2D.drawRoundedRect(context, swX, swY, swSize, swSize, 5.0f, ColorUtil.withAlphaFloat(col, alpha));
        drawFlushOutline(context, swX, swY, swSize, swSize, 5.0f, 1.0f, ColorUtil.rgba(237, 237, 237, (int) (36 * alpha)));

        String hexStr = String.format("#%06X", cs.get() & 0xFFFFFF);
        float hexW = Fonts.sfRegular.a(hexStr, 10.0f);
        float hx = snapText ? snapX(swX - 6.0f - hexW) : (swX - 6.0f - hexW);
        float hy = snapText ? snapY(Fonts.sfRegular.a(hexStr, 10.0f, midY)) : Fonts.sfRegular.a(hexStr, 10.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), hexStr, hx, hy,
                10.0f, ColorUtil.withAlphaFloat(TEXT_MUTED, alpha));

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            float badgeX = viewOffsetX + (swX + colShiftX) * currentViewScale;
            float badgeY = viewOffsetY + (swY + colShiftY) * currentViewScale;
            float badgeW = swSize * currentViewScale;
            float badgeH = swSize * currentViewScale;
            parent.registerDropdownColorBadge(cs, badgeX, badgeY, badgeW, badgeH);
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop, () -> {
                parent.toggleDropdownColorPicker(cs, badgeX, badgeY, badgeW, badgeH);
                GuiSoundManager.playClick();
            }, null, null));
        }
    }

    private void renderSliderSetting(GuiGraphicsExtractor context, SliderSetting sl, float x, float y, float w, float h,
                                     float mx, float my, float clipTop, float clipBot, float alpha, int accent,
                                     float colShiftX, float colShiftY, float dt, boolean smooth, float speedMult, boolean interactive, boolean snapText) {
        String label = truncate(Fonts.sfRegular, sl.getName(), 11.0f, w - 48.0f);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(y + 1.0f) : (y + 1.0f);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f, ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));

        String valStr = formatSliderValue(sl);
        float valW = Fonts.sfRegular.a(valStr, 11.0f);
        float vx = snapText ? snapX(x + w - valW) : (x + w - valW);
        Fonts.sfRegular.a(Render2D.getMatrix(context), valStr, vx, ly, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));

        float trackY = snapText ? snapY(y + h - 10f) : (y + h - 10f);
        float trackH = 4.0f;
        float targetRatio = (float) Mth.clamp((sl.get() - sl.getMin()) / Math.max(1e-6, sl.getMax() - sl.getMin()), 0.0, 1.0);
        float animRatio = damp(sliderAnims.getOrDefault(sl, targetRatio), targetRatio,
                (activeSlider == sl || !smooth) ? 999.0f : 18.0f * speedMult, dt);
        sliderAnims.put(sl, animRatio);

        float fillW = Math.max(4.0f, w * animRatio);
        Render2D.drawRoundedRect(context, x, trackY, w, trackH, 2.0f, ColorUtil.withAlphaFloat(COL_TRACK, alpha));
        Render2D.drawRoundedRect(context, x, trackY, fillW, trackH, 2.0f, ColorUtil.withAlphaFloat(accent, alpha));

        float thumbSize = 10.0f;
        float thumbX = Mth.clamp(x + fillW - thumbSize * 0.5f, x, x + w - thumbSize);
        float thumbY = trackY + trackH * 0.5f - thumbSize * 0.5f;
        Render2D.drawShadow(context, thumbX, thumbY, thumbSize, thumbSize, 5.0f, 5.0f, ColorUtil.rgba(0, 0, 0, (int) (85 * alpha)));
        Render2D.drawRoundedRect(context, thumbX, thumbY, thumbSize, thumbSize, 5.0f, ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(x - 2.0f + colShiftX, hitTop + colShiftY, w + 4.0f, hitBot - hitTop, () -> {
                activeSlider = sl;
                activeTrackX = x + colShiftX;
                activeTrackW = w;
                updateSlider(sl, activeTrackX, w, mx);
            }, null, null));
        }
    }

    private void renderBoolSetting(GuiGraphicsExtractor context, BooleanSetting bs, float x, float y, float w, float h,
                                   float mx, float my, float clipTop, float clipBot, float alpha, int accent,
                                   float colShiftX, float colShiftY, float dt, boolean smooth, float speedMult, boolean interactive, boolean snapText) {
        float midY = y + h * 0.5f;
        boolean checked = bs.isEnabled();
        float cAnim = damp(checkAnims.getOrDefault(bs, checked ? 1.0f : 0.0f), checked ? 1.0f : 0.0f,
                smooth ? 16.0f * speedMult : 999.0f, dt);
        checkAnims.put(bs, cAnim);

        String label = truncate(Fonts.sfRegular, bs.getName(), 11.0f, w - 26.0f);
        int textCol = ColorUtil.lerp(TEXT_SECONDARY, TEXT_PRIMARY, cAnim);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(Fonts.sfRegular.a(label, 11.0f, midY)) : Fonts.sfRegular.a(label, 11.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f,
                ColorUtil.withAlphaFloat(textCol, alpha));

        float boxSize = 16.0f;
        float bx = snapText ? snapX(x + w - boxSize) : (x + w - boxSize);
        float by = snapText ? snapY(midY - boxSize * 0.5f) : (midY - boxSize * 0.5f);
        int boxBg = ColorUtil.lerp(COL_CONTROL, accent | 0xFF000000, cAnim);
        Render2D.drawRoundedRect(context, bx, by, boxSize, boxSize, 5.0f, ColorUtil.withAlphaFloat(boxBg, alpha));
        if (cAnim < 0.98f) {
            drawFlushOutline(context, bx, by, boxSize, boxSize, 5.0f, 1.0f,
                    ColorUtil.rgba(195, 202, 218, (int) (28 * (1.0f - cAnim) * alpha)));
        }
        if (cAnim > 0.05f) {
            float checkScale = Mth.lerp(easeOutBackSoft(cAnim), 0.55f, 1.0f);
            Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CHECK, bx + boxSize * 0.5f, by + boxSize * 0.5f,
                    10.0f * checkScale, ColorUtil.withAlphaFloat(COL_PANEL, cAnim * alpha), 0.0f);
        }

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop, () -> {
                bs.toggle();
                ConfigManager.save();
                GuiSoundManager.playClick();
            }, null, null));
        }
    }

    private void renderBindSetting(GuiGraphicsExtractor context, BindSetting bind, float x, float y, float w, float h,
                                   float mx, float my, float clipTop, float clipBot, float alpha, int accent,
                                   float colShiftX, float colShiftY, boolean interactive, boolean snapText) {
        float midY = y + h * 0.5f;
        boolean listening = parent.listeningBindSetting == bind;
        String keyStr = listening ? "..." : Keybinds.formatKey(bind.getKey());
        float kw = Keycap.width(keyStr, 1f);
        String label = truncate(Fonts.sfRegular, bind.getName(), 11.0f, w - kw - 6f);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(Fonts.sfRegular.a(label, 11.0f, midY)) : Fonts.sfRegular.a(label, 11.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));

        float kx = snapText ? snapX(x + w - kw) : x + w - kw;
        Keycap.draw(Render2D.getMatrix(context), kx, midY, kw, 1f, keyStr, alpha,
                listening || Keybinds.isKeyPressed(bind.getKey()) ? 1f : 0f, accent);

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop,
                    () -> {
                        parent.listeningBindSetting = (parent.listeningBindSetting == bind) ? null : bind;
                        parent.listeningKeybindModule = null;
                        GuiSoundManager.playClick();
                    },
                    () -> {
                        bind.setKey(0);
                        ConfigManager.save();
                        GuiSoundManager.playClick();
                    }, null));
        }
    }

    private void renderButtonSetting(GuiGraphicsExtractor context, ButtonSetting btn, float x, float y, float w, float h,
                                     float mx, float my, float clipTop, float clipBot, float alpha,
                                     float colShiftX, float colShiftY, boolean interactive, boolean snapText) {
        float btnH = 22.0f;
        float btnY = y + (h - btnH) * 0.5f;
        boolean hover = interactive && mx >= x && mx <= x + w && my >= Math.max(btnY, clipTop) && my <= Math.min(btnY + btnH, clipBot);
        Render2D.drawRoundedRect(context, x, btnY, w, btnH, 6.0f,
                ColorUtil.withAlphaFloat(hover ? COL_CONTROL_HOVER : COL_CONTROL, alpha));
        String txt = truncate(Fonts.b, btn.getName(), 11.0f, w - 12.0f);
        float tw = Fonts.b.a(txt, 11.0f);
        float tx = snapText ? snapX(x + (w - tw) * 0.5f) : (x + (w - tw) * 0.5f);
        float ty = snapText ? snapY(Fonts.b.a(txt, 11.0f, btnY + btnH * 0.5f)) : Fonts.b.a(txt, 11.0f, btnY + btnH * 0.5f);
        Fonts.b.a(Render2D.getMatrix(context), txt, tx, ty, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(x + colShiftX, hitTop + colShiftY, w, hitBot - hitTop, () -> {
                btn.run();
                GuiSoundManager.playClick();
            }, null, null));
        }
    }

    private void renderStringSetting(GuiGraphicsExtractor context, StringSetting str, float x, float y, float w, float h,
                                     float mx, float my, float clipTop, float clipBot, float alpha, int accent,
                                     float colShiftX, float colShiftY, boolean interactive, boolean snapText) {
        float midY = y + h * 0.5f;
        boolean editing = editingStringSetting == str;
        String label = truncate(Fonts.sfRegular, str.getName(), 11.0f, w * 0.42f);
        float lx = snapText ? snapX(x) : x;
        float ly = snapText ? snapY(Fonts.sfRegular.a(label, 11.0f, midY)) : Fonts.sfRegular.a(label, 11.0f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, lx, ly, 11.0f,
                ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));

        float boxW = w * 0.54f;
        float boxH = 22.0f;
        float boxX = snapText ? snapX(x + w - boxW) : (x + w - boxW);
        float boxY = snapText ? snapY(midY - boxH * 0.5f) : (midY - boxH * 0.5f);
        Render2D.drawRoundedRect(context, boxX, boxY, boxW, boxH, 6.0f,
                ColorUtil.withAlphaFloat(COL_CONTROL, alpha));
        drawFlushOutline(context, boxX, boxY, boxW, boxH, 6.0f, 1.0f,
                editing ? ColorUtil.withAlphaFloat(accent, 0.60f * alpha)
                        : ColorUtil.rgba(195, 202, 218, (int) (24 * alpha)));

        String val = editing ? editingStringBuffer : str.get();
        String disp = truncate(Fonts.sfRegular, val, 10.5f, boxW - 12.0f);
        float tx = snapText ? snapX(boxX + 6.0f) : (boxX + 6.0f);
        float ty = snapText ? snapY(Fonts.sfRegular.a(disp, 10.5f, midY)) : Fonts.sfRegular.a(disp, 10.5f, midY);
        Fonts.sfRegular.a(Render2D.getMatrix(context), disp, tx, ty, 10.5f,
                ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));

        float hitTop = Math.max(y, clipTop);
        float hitBot = Math.min(y + h, clipBot);
        if (interactive && hitBot > hitTop) {
            hitRegions.add(new HitRect(boxX + colShiftX, hitTop + colShiftY, boxW, hitBot - hitTop, () -> {
                editingStringSetting = str;
                editingStringBuffer = str.get();
                searchBoxFocused = false;
                GuiSoundManager.playClick();
            }, null, null));
        }
    }

    private void renderBottomBar(GuiGraphicsExtractor context, float rawP, String openMode) {
        float barP = computeElementProgress(rawP, 0.24f, 0.65f, openMode);
        if (barP <= 0.01f) return;

        float alpha = easeOutCubic(barP);
        float slideY = "Выкл".equals(openMode) ? 0.0f : (1.0f - easeOutQuint(barP)) * 8.0f;

        // Spec #4: Thin, semi-transparent, borderless hint strip with bullet separators
        String[][] hints = {
                {"ЛКМ", "Вкл/выкл"},
                {"ПКМ", "Настройки"},
                {"СКМ", "Бинд"},
                {"R Shift", "Закрыть"}
        };
        float padX = 12.0f;
        float dotGap = 10.0f;
        float totalW = padX * 2.0f;
        float[] keyWs = new float[hints.length];
        float[] descWs = new float[hints.length];

        for (int i = 0; i < hints.length; i++) {
            keyWs[i] = Fonts.b.a(hints[i][0], 10.0f);
            descWs[i] = Fonts.sfRegular.a(hints[i][1], 10.0f);
            totalW += keyWs[i] + 4.0f + descWs[i];
            if (i < hints.length - 1) totalW += dotGap * 2.0f + 3.0f;
        }

        float h = 22.0f;
        float x = snapX((DESIGN_W - totalW) * 0.5f);
        float y = snapY(COL_MAX_BOTTOM + 14f + slideY);

        Render2D.drawRoundedRect(context, x, y, totalW, h, 10.0f, ColorUtil.rgba(15, 17, 22, (int) (172 * alpha)));

        float curX = x + padX;
        float cy = y + h * 0.5f;
        int keyCol = ColorUtil.rgba(235, 238, 245, (int) (230 * alpha));
        int descCol = ColorUtil.rgba(170, 176, 190, (int) (215 * alpha));
        int dotCol = ColorUtil.rgba(142, 147, 162, (int) (135 * alpha));

        for (int i = 0; i < hints.length; i++) {
            Fonts.b.a(Render2D.getMatrix(context), hints[i][0], snapX(curX), snapY(Fonts.b.a(hints[i][0], 10.0f, cy)), 10.0f, keyCol);
            curX += keyWs[i] + 4.0f;
            Fonts.sfRegular.a(Render2D.getMatrix(context), hints[i][1], snapX(curX), snapY(Fonts.sfRegular.a(hints[i][1], 10.0f, cy)), 10.0f, descCol);
            curX += descWs[i];
            if (i < hints.length - 1) {
                curX += dotGap;
                Render2D.drawRoundedRect(context, snapX(curX), snapY(cy - 1.0f), 2.0f, 2.0f, 1.0f, dotCol);
                curX += 3.0f + dotGap;
            }
        }
    }

    /**
     * Composites weak clean background blur WITH Figma #0F1116 dark glass tint overlay
     * preserving natural world warmth and crisp legibility without grey desaturation or noise grit.
     */
    private static void drawGlassPanel(GuiGraphicsExtractor context, float x, float y, float w, float h, float radius,
                                       int bgRgb, float tintAlpha, boolean frostCaptured) {
        drawGlassPanel(context, x, y, w, h, radius, bgRgb, tintAlpha, frostCaptured, true);
    }

    private static void drawGlassPanel(GuiGraphicsExtractor context, float x, float y, float w, float h, float radius,
                                       int bgRgb, float tintAlpha, boolean frostCaptured, boolean drawBorder) {
        if (ClientSettings.isShadowEnabled() && !FpsBenchmark.overrideNoShadow) {
            Render2D.drawShadow(context, x, y + 3.0f, w, h, radius, 14.0f, ColorUtil.rgba(0, 0, 0, (int) (75 * tintAlpha)));
        }
        if (frostCaptured) {
            Draw2DProcessor.INSTANCE.drawRoundedBlur(Render2D.getMatrix(context), x, y, w, h, radius, Mth.clamp(tintAlpha * 1.65f, 0.0f, 1.0f));
        }
        Render2D.drawRoundedRect(context, x, y, w, h, radius, ColorUtil.withAlphaFloat(bgRgb, tintAlpha));
        if (drawBorder) {
            drawFlushOutline(context, x, y, w, h, radius, 1.0f, ColorUtil.rgba(195, 202, 218, (int) (14 * tintAlpha)));
        }
    }

    /**
     * Insets OutlinePipeline by ~0.85px so its stroke lands flush on RectPipeline's inner SDF edge
     * with zero dark gap between panel fill and grey border.
     */
    private static void drawFlushOutline(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                         float radius, float thickness, int color) {
        if (w <= 2.0f || h <= 2.0f) return;
        Render2D.drawRoundedOutline(context, x + 0.85f, y + 0.85f, w - 1.7f, h - 1.7f,
                Math.max(0.5f, radius - 0.85f), thickness, color);
    }

    private void openSection(boolean inventory) {
        inventoryPanel = inventory;
        panelOpen = true;
        openModePopup = null;
        configPopupOpen = false;
        configInputFocused = false;
        searchBoxFocused = false;
        searchDraggingSelection = false;
        GuiSoundManager.playClick();
    }

    private void closeSection() {
        if (panelOpen && inventoryPanel) InventoryConfigPanel.finishEditing();
        CosmeticsPanel.mouseReleased();
        panelOpen = false;
    }

    private void renderSectionModal(GuiGraphicsExtractor context, int screenW, int screenH, int mouseX, int mouseY,
                                      float guiAlpha, int accent, boolean frostCaptured, float dt, boolean smooth, float speedMult) {
        panelAnim = damp(panelAnim, panelOpen ? 1.0f : 0.0f, smooth ? 16.0f * speedMult : 999.0f, dt);
        if (panelAnim <= 0.01f) return;

        float p = easeOutCubic(panelAnim);
        float alpha = guiAlpha * p;

        // Subtle backdrop dim behind modal + capture frosted blur of the scene/GUI behind it
        egg.client.render.msdf.pipeline.DrawBatcher.flushPending();
        Draw2DProcessor.INSTANCE.drawRect(null, 0, 0, screenW, screenH, 0, ColorUtil.rgba(6, 8, 12, (int) (108 * alpha)));
        egg.client.render.msdf.pipeline.DrawBatcher.flushPending();
        if (frostCaptured) {
            Draw2DProcessor.INSTANCE.getBlurPipeline().capture(14.0f, 2);
        }

        float mw = inventoryPanel ? 480f : 558f;
        float mh = inventoryPanel ? 268f : 314f;
        panelScale = Math.min(1f, Math.min((screenW - 16f) / mw, (screenH - 16f) / mh));
        if (panelScale <= 0f) return;
        context.pose().pushMatrix();
        context.pose().scale(panelScale, panelScale);
        float mx = Math.round((screenW / panelScale - mw) * .5f);
        float my = Math.round((screenH / panelScale - mh) * .5f + (1f - p) * 6f);
        panelX = mx;
        panelY = my;
        panelW = mw;
        panelH = mh;

        float modalTint = Mth.clamp(Mth.lerp(Mth.clamp(ClientSettings.getGuiBgOpacity(), 0.30f, 1.0f), 0.56f, 0.80f), 0.56f, 0.80f);
        drawGlassPanel(context, mx, my, mw, mh, 12f, COL_PANEL, modalTint * alpha, frostCaptured, true);
        drawFlushOutline(context, mx, my, mw, mh, 12f, 1.0f, ColorUtil.rgba(210, 218, 234, (int) (26 * alpha)));

        float localX = mouseX / panelScale, localY = mouseY / panelScale;
        String title = inventoryPanel ? "Инвентарь" : "Косметика";
        float hdrH = PANEL_HEADER;
        Render2D.drawRoundedRect(context, mx + 1.0f, my + hdrH, mw - 2.0f, 1.0f, 0.0f,
                ColorUtil.rgba(255, 255, 255, (int) (18 * alpha)));
        Render2D.drawRoundedRect(context, mx + 11, my + 6, 18, 18, 6,
                ColorUtil.withAlphaFloat(accent, .11f * alpha));
        IconRenderer.drawCategoryIcon(context, inventoryPanel ? egg.client.module.Category.INVENTORY : egg.client.module.Category.COSMETICS,
                mx + 14.5f, my + 9.5f, 11, ColorUtil.withAlphaFloat(accent, alpha));
        Fonts.b.a(Render2D.getMatrix(context), title, mx + 36f, Fonts.b.a(title, 13.0f, my + hdrH * 0.5f),
                13.0f, ColorUtil.withAlphaFloat(TEXT_PRIMARY, alpha));

        float closeSize = 22.0f;
        if (inventoryPanel) {
            String hint = Minecraft.getInstance().player == null ? "Для записи предметов войдите в мир"
                    : "ЛКМ   Из руки     /     ПКМ   Очистить слот";
            float size = Math.min(8.5f, (mw - 175f) * 8.5f / Math.max(1f, Fonts.b.a(hint, 8.5f)));
            Fonts.b.a(Render2D.getMatrix(context), hint, mx + mw - 46 - Fonts.b.a(hint, size),
                    Fonts.b.a(size, my + hdrH * .5f), size, ColorUtil.withAlphaFloat(TEXT_SECONDARY, alpha));
        }
        float closeX = mx + mw - 10.0f - closeSize;
        float closeY = my + (hdrH - closeSize) * 0.5f;
        boolean closeHov = localX >= closeX && localX <= closeX + closeSize && localY >= closeY && localY <= closeY + closeSize;
        Render2D.drawRoundedRect(context, closeX + 2, closeY + 2, 18, 18, 9,
                ColorUtil.withAlphaFloat(0xFFFFFFFF, (closeHov ? .14f : .055f) * alpha));
        Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CROSS, closeX + closeSize * 0.5f, closeY + closeSize * 0.5f,
                9.5f, ColorUtil.withAlphaFloat(closeHov ? TEXT_PRIMARY : TEXT_SECONDARY, alpha), 0.0f);

        float bodyX = mx + 12, bodyY = my + hdrH + 10, bodyW = mw - 24, bodyH = mh - hdrH - 20;
        if (inventoryPanel) {
            InventoryConfigPanel.render(context, bodyX, bodyY, bodyW, bodyH, localX, localY, alpha, frostCaptured);
        } else {
            CosmeticsPanel.render(context, bodyX, bodyY, bodyW, bodyH, localX, localY, alpha, frostCaptured);
        }
        context.pose().popMatrix();
    }

    public boolean mouseClicked(double rawMouseX, double rawMouseY, int button) {
        if (panelOpen) {
            rawMouseX /= panelScale;
            rawMouseY /= panelScale;
            float hdrH = PANEL_HEADER;
            float closeSize = 22.0f;
            float closeX = panelX + panelW - 10.0f - closeSize;
            float closeY = panelY + (hdrH - closeSize) * 0.5f;
            if (rawMouseX >= closeX && rawMouseX <= closeX + closeSize && rawMouseY >= closeY && rawMouseY <= closeY + closeSize) {
                closeSection();
                GuiSoundManager.playClick();
                return true;
            }
            if (rawMouseX < panelX || rawMouseX > panelX + panelW || rawMouseY < panelY || rawMouseY > panelY + panelH) {
                closeSection();
                GuiSoundManager.playClick();
                return true;
            }
            float bodyX = panelX + 12.0f;
            float bodyY = panelY + hdrH + 10.0f;
            float bodyW = panelW - 24.0f;
            float bodyH = panelH - hdrH - 20.0f;
            if (inventoryPanel) InventoryConfigPanel.mouseClicked(bodyX, bodyY, bodyW, bodyH, rawMouseX, rawMouseY, button);
            else CosmeticsPanel.mouseClicked(bodyX, bodyY, bodyW, bodyH, rawMouseX, rawMouseY, button);
            return true;
        }

        float vx = toVirtualX(rawMouseX);
        float vy = toVirtualY(rawMouseY);
        lastClickVirtualX = vx;

        if (configPopupOpen) {
            float popW = CONFIG_POPUP_W;
            float popX = configPopupX;
            float popY = configPopupY;
            float pad = 6.0f;
            float listH = Math.max(CONFIG_ITEM_H, Math.min(cachedConfigList.size(), CONFIG_MAX_VISIBLE) * CONFIG_ITEM_H);
            float inputY = popY + pad + listH + 7.0f;
            float inputH = 22.0f;
            float actionsY = inputY + inputH + 6.0f;
            float actionsH = 22.0f;
            float popH = (actionsY + actionsH + pad) - popY;

            if (vx >= popX && vx <= popX + popW && vy >= popY && vy <= popY + popH) {
                if (button == 0) {
                    // 1. Config list rows
                    if (vy >= popY + pad && vy <= popY + pad + listH) {
                        configInputFocused = false;
                        float curY = popY + pad - configPopupScroll;
                        String active = ConfigManager.getCurrentConfig();
                        for (String name : cachedConfigList) {
                            if (vy >= curY && vy <= curY + CONFIG_ITEM_H) {
                                boolean isActive = name.equals(active);
                                float delX = popX + popW - pad - 18.0f;
                                if (!isActive && !"default".equalsIgnoreCase(name) && vx >= delX && vx <= popX + popW - pad) {
                                    long now = System.currentTimeMillis();
                                    if (name.equals(pendingDeleteConfig) && now <= pendingDeleteUntil) {
                                        ConfigManager.delete(name);
                                        cachedConfigList = ConfigManager.getConfigs();
                                        pendingDeleteConfig = null;
                                    } else {
                                        pendingDeleteConfig = name;
                                        pendingDeleteUntil = now + 2200L;
                                    }
                                    GuiSoundManager.playClick();
                                    return true;
                                }
                                pendingDeleteConfig = null;
                                if (!isActive) {
                                    ConfigManager.save();
                                    ConfigManager.load(name);
                                }
                                configPopupOpen = false;
                                GuiSoundManager.playClick();
                                return true;
                            }
                            curY += CONFIG_ITEM_H;
                        }
                        return true;
                    }
                    // 2. Quick create input + "+" button
                    if (vy >= inputY && vy <= inputY + inputH) {
                        float addW = 24.0f;
                        float addX = popX + popW - pad - addW;
                        if (vx >= addX && vx <= addX + addW) {
                            createConfigFromInput();
                        } else {
                            configInputFocused = true;
                            searchBoxFocused = false;
                            GuiSoundManager.playClick();
                        }
                        return true;
                    }
                    // 3. Bottom action buttons: "Сохранить" / "Папка"
                    if (vy >= actionsY && vy <= actionsY + actionsH) {
                        configInputFocused = false;
                        float btnW = (popW - pad * 2.0f - 5.0f) * 0.5f;
                        float saveX = popX + pad;
                        float dirX = saveX + btnW + 5.0f;
                        if (vx >= saveX && vx <= saveX + btnW) {
                            ConfigManager.save();
                            configSavedFlashUntil = System.currentTimeMillis() + 1400L;
                            GuiSoundManager.playClick();
                        } else if (vx >= dirX && vx <= dirX + btnW) {
                            ConfigManager.openConfigDir();
                            configPopupOpen = false;
                            GuiSoundManager.playClick();
                        }
                        return true;
                    }
                }
                return true;
            }
            // Clicked outside popup: close it (if user clicked the config pill itself, consume so it doesn't immediately reopen)
            configPopupOpen = false;
            configInputFocused = false;
            pendingDeleteConfig = null;
            if (vy >= TOP_BAR_Y && vy <= TOP_BAR_Y + TOP_BAR_H && vx >= popX && vx <= popX + popW) {
                GuiSoundManager.playClick();
                return true;
            }
        }

        if (openModePopup != null) {
            List<String> modes = openModePopup.getModes();
            float itemH = 24.0f;
            float pad = 5.0f;
            float listH = Math.min(modes.size(), 7) * itemH;
            float popH = listH + pad * 2.0f;
            float popW = modePopupW;
            float popX = Mth.clamp(modePopupX, 8.0f, DESIGN_W - popW - 8.0f);
            float popY = modePopupY;
            if (popY + popH > DESIGN_H - 8.0f) {
                popY = Math.max(8.0f, modePopupY - popH - SETTING_ROW_H - 6.0f);
            }

            if (vx >= popX && vx <= popX + popW && vy >= popY && vy <= popY + popH) {
                if (button == 0 && vy >= popY + pad && vy <= popY + pad + listH) {
                    float curY = popY + pad - modePopupScroll;
                    for (String mName : modes) {
                        if (vy >= curY && vy <= curY + itemH) {
                            openModePopup.set(mName);
                            ConfigManager.save();
                            GuiSoundManager.playClick();
                            closingModePopup = openModePopup;
                            openModePopup = null;
                            return true;
                        }
                        curY += itemH;
                    }
                }
                return true;
            }
            closingModePopup = openModePopup;
            openModePopup = null;
            return true;
        }

        searchWasFocusedBeforeClick = searchBoxFocused;
        searchBoxFocused = false;
        searchDraggingSelection = false;
        if (editingStringSetting != null) {
            editingStringSetting.set(editingStringBuffer);
            ConfigManager.save();
            editingStringSetting = null;
        }

        for (int i = hitRegions.size() - 1; i >= 0; i--) {
            HitRect r = hitRegions.get(i);
            if (r.contains(vx, vy)) {
                if (button == 0 && r.onLeft != null) {
                    r.onLeft.run();
                    return true;
                } else if (button == 1 && r.onRight != null) {
                    r.onRight.run();
                    return true;
                } else if (button == 2 && r.onMiddle != null) {
                    r.onMiddle.run();
                    return true;
                }
                return true;
            }
        }
        return false;
    }

    public void mouseReleased() {
        if (panelOpen) {
            if (inventoryPanel) InventoryConfigPanel.mouseReleased();
            else CosmeticsPanel.mouseReleased();
        }
        searchDraggingSelection = false;
        if (activeSlider != null) {
            ConfigManager.save();
            activeSlider = null;
        }
    }

    public boolean mouseDragged(double rawMouseX, double rawMouseY) {
        if (panelOpen) {
            if (!inventoryPanel) CosmeticsPanel.mouseDragged(rawMouseX / panelScale, rawMouseY / panelScale);
            return true;
        }
        if (searchBoxFocused && searchDraggingSelection) {
            float vx = toVirtualX(rawMouseX);
            if (vx < lastSearchTextOriginX + 2.0f) {
                searchScrollX = Math.max(0.0f, searchScrollX - 6.0f);
            } else if (vx > lastSearchTextOriginX + lastSearchMaxTextW - 2.0f) {
                float fullW = Fonts.sfRegular.a(searchText, 11.0f);
                searchScrollX = Math.min(Math.max(0.0f, fullW - lastSearchMaxTextW + 4.0f), searchScrollX + 6.0f);
            }
            searchCursor = getSearchCharIndexAt(vx);
            lastSearchActivityMillis = System.currentTimeMillis();
            return true;
        }
        if (activeSlider != null) {
            updateSlider(activeSlider, activeTrackX, activeTrackW, toVirtualX(rawMouseX));
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double rawMouseX, double rawMouseY, double verticalAmount) {
        if (panelOpen) {
            rawMouseX /= panelScale;
            rawMouseY /= panelScale;
            float hdrH = PANEL_HEADER;
            float bodyX = panelX + 12.0f;
            float bodyY = panelY + hdrH + 10.0f;
            float bodyW = panelW - 24.0f;
            float bodyH = panelH - hdrH - 20.0f;
            if (inventoryPanel) InventoryConfigPanel.mouseScrolled(verticalAmount);
            else CosmeticsPanel.mouseScrolled(rawMouseX, rawMouseY, verticalAmount, bodyX, bodyY, bodyW, bodyH);
            return true;
        }
        float vx = toVirtualX(rawMouseX);
        float vy = toVirtualY(rawMouseY);
        lastClickVirtualX = vx;

        if (configPopupOpen) {
            float popW = CONFIG_POPUP_W;
            float popX = configPopupX;
            float popY = configPopupY;
            float pad = 6.0f;
            float listH = Math.max(CONFIG_ITEM_H, Math.min(cachedConfigList.size(), CONFIG_MAX_VISIBLE) * CONFIG_ITEM_H);
            float popH = pad + listH + 7.0f + 22.0f + 6.0f + 22.0f + pad;
            if (vx >= popX && vx <= popX + popW && vy >= popY && vy <= popY + popH) {
                configPopupTargetScroll = Mth.clamp(configPopupTargetScroll - (float) verticalAmount * CONFIG_ITEM_H,
                        0.0f, configPopupMaxScroll);
                return true;
            }
        }

        if (openModePopup != null && modePopupMaxScroll > 0.0f) {
            float itemH = 24.0f;
            float pad = 5.0f;
            float listH = Math.min(openModePopup.getModes().size(), 7) * itemH;
            float popH = listH + pad * 2.0f;
            float popX = Mth.clamp(modePopupX, 8.0f, DESIGN_W - modePopupW - 8.0f);
            float popY = modePopupY;
            if (popY + popH > DESIGN_H - 8.0f) {
                popY = Math.max(8.0f, modePopupY - popH - SETTING_ROW_H - 6.0f);
            }
            if (vx >= popX && vx <= popX + modePopupW && vy >= popY && vy <= popY + popH) {
                modePopupTargetScroll = Mth.clamp(modePopupTargetScroll - (float) verticalAmount * 24.0f, 0.0f, modePopupMaxScroll);
                return true;
            }
        }

        for (int c = 0; c < columns.size(); c++) {
            float cx = COL_START_X + c * (COL_W + COL_GAP);
            if (vx >= cx && vx <= cx + COL_W && vy >= COL_START_Y && vy <= COL_MAX_BOTTOM) {
                if (colMaxScrolls[c] > 0.0f) {
                    colTargetScrolls[c] = Mth.clamp(colTargetScrolls[c] - (float) verticalAmount * (ROW_H + ROW_GAP), 0.0f, colMaxScrolls[c]);
                    return true;
                }
            }
        }
        return false;
    }

    public boolean keyPressed(int key) {
        if (panelOpen) {
            if (inventoryPanel && InventoryConfigPanel.keyPressed(key)) return true;
            if (key == InputConstants.KEY_ESCAPE) {
                closeSection();
                return true;
            }
            return key != ClientSettings.getOpenKey();
        }
        if (configPopupOpen) {
            if (key == InputConstants.KEY_ESCAPE) {
                if (configInputFocused && !configInputText.isEmpty()) {
                    configInputText = "";
                } else {
                    configPopupOpen = false;
                    configInputFocused = false;
                }
                return true;
            }
            if (configInputFocused) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                    createConfigFromInput();
                    return true;
                }
                if (key == InputConstants.KEY_BACKSPACE && !configInputText.isEmpty()) {
                    configInputText = configInputText.substring(0, configInputText.length() - 1);
                    return true;
                }
                return true;
            }
        }
        if (openModePopup != null && key == InputConstants.KEY_ESCAPE) {
            closingModePopup = openModePopup;
            openModePopup = null;
            return true;
        }

        if (editingStringSetting != null) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                editingStringSetting.set(editingStringBuffer);
                ConfigManager.save();
                editingStringSetting = null;
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                editingStringSetting = null;
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE && !editingStringBuffer.isEmpty()) {
                editingStringBuffer = editingStringBuffer.substring(0, editingStringBuffer.length() - 1);
                return true;
            }
            return true;
        }

        if (searchBoxFocused) {
            boolean ctrl = isCtrlDown();
            boolean shift = isShiftDown();
            searchCursor = Mth.clamp(searchCursor, 0, searchText.length());
            searchSelectionEnd = Mth.clamp(searchSelectionEnd, 0, searchText.length());

            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (currentBestSearchModule != null && !searchText.trim().isEmpty()) {
                    if (shift) {
                        currentBestSearchModule.toggle();
                        ConfigManager.save();
                    } else if ("Cosmetics".equalsIgnoreCase(currentBestSearchModule.getName())) {
                        openSection(false);
                    } else if (hasVisibleSettings(currentBestSearchModule)) {
                        toggleModuleDrawer(currentBestSearchModule);
                    } else {
                        currentBestSearchModule.toggle();
                        ConfigManager.save();
                    }
                    GuiSoundManager.playClick();
                } else {
                    searchBoxFocused = false;
                }
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                if (!searchText.isEmpty()) {
                    searchText = "";
                    searchCursor = 0;
                    searchSelectionEnd = 0;
                    searchScrollX = 0.0f;
                    resetScrolls();
                } else {
                    searchBoxFocused = false;
                }
                searchDraggingSelection = false;
                return true;
            }
            if (ctrl && key == InputConstants.KEY_A) {
                searchSelectionEnd = 0;
                searchCursor = searchText.length();
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (ctrl && (key == InputConstants.KEY_C || key == InputConstants.KEY_X)) {
                int sStart = Math.min(searchCursor, searchSelectionEnd);
                int sEnd = Math.max(searchCursor, searchSelectionEnd);
                String selected = sEnd > sStart ? searchText.substring(sStart, sEnd) : searchText;
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.keyboardHandler != null && !selected.isEmpty()) {
                    mc.keyboardHandler.setClipboard(selected);
                }
                if (key == InputConstants.KEY_X && !searchText.isEmpty()) {
                    if (sEnd > sStart) {
                        deleteSearchSelection();
                    } else {
                        searchText = "";
                        searchCursor = 0;
                        searchSelectionEnd = 0;
                        searchScrollX = 0.0f;
                    }
                    resetScrolls();
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (ctrl && key == InputConstants.KEY_V) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.keyboardHandler != null) {
                    String clip = mc.keyboardHandler.getClipboard();
                    if (clip != null && !clip.isEmpty()) {
                        clip = clip.replace("\r", "").replace("\n", "");
                        insertIntoSearch(clip);
                        resetScrolls();
                    }
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_LEFT) {
                if (!shift && searchCursor != searchSelectionEnd) {
                    searchCursor = Math.min(searchCursor, searchSelectionEnd);
                    searchSelectionEnd = searchCursor;
                } else {
                    searchCursor = ctrl ? findPrevWordBoundary(searchText, searchCursor) : Math.max(0, searchCursor - 1);
                    if (!shift) searchSelectionEnd = searchCursor;
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_RIGHT) {
                if (!shift && searchCursor != searchSelectionEnd) {
                    searchCursor = Math.max(searchCursor, searchSelectionEnd);
                    searchSelectionEnd = searchCursor;
                } else {
                    searchCursor = ctrl ? findNextWordBoundary(searchText, searchCursor) : Math.min(searchText.length(), searchCursor + 1);
                    if (!shift) searchSelectionEnd = searchCursor;
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_HOME) {
                searchCursor = 0;
                if (!shift) searchSelectionEnd = 0;
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_END) {
                searchCursor = searchText.length();
                if (!shift) searchSelectionEnd = searchCursor;
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE) {
                if (searchCursor != searchSelectionEnd) {
                    deleteSearchSelection();
                    resetScrolls();
                } else if (searchCursor > 0) {
                    int delFrom = ctrl ? findPrevWordBoundary(searchText, searchCursor) : (searchCursor - 1);
                    searchText = searchText.substring(0, delFrom) + searchText.substring(searchCursor);
                    searchCursor = delFrom;
                    searchSelectionEnd = delFrom;
                    resetScrolls();
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            if (key == InputConstants.KEY_DELETE) {
                if (searchCursor != searchSelectionEnd) {
                    deleteSearchSelection();
                    resetScrolls();
                } else if (searchCursor < searchText.length()) {
                    int delTo = ctrl ? findNextWordBoundary(searchText, searchCursor) : (searchCursor + 1);
                    searchText = searchText.substring(0, searchCursor) + searchText.substring(delTo);
                    searchSelectionEnd = searchCursor;
                    resetScrolls();
                }
                lastSearchActivityMillis = System.currentTimeMillis();
                return true;
            }
            return true;
        }

        if (isCtrlDown() && (key == InputConstants.KEY_F || key == InputConstants.KEY_K)) {
            searchBoxFocused = true;
            searchSelectionEnd = 0;
            searchCursor = searchText.length();
            lastSearchActivityMillis = System.currentTimeMillis();
            return true;
        }
        return false;
    }

    public boolean charTyped(String ch) {
        if (panelOpen) {
            if (inventoryPanel) InventoryConfigPanel.charTyped(ch);
            return true;
        }
        if (ch == null || ch.isEmpty()) return false;
        char c = ch.charAt(0);
        if (c < 32 || c == 127) return false;

        if (configPopupOpen && configInputFocused) {
            if (configInputText.length() < 24 && ch.matches("[a-zA-Z0-9а-яА-ЯёЁ _\\-.]+")) {
                configInputText += ch;
            }
            return true;
        }
        if (editingStringSetting != null) {
            if (editingStringBuffer.length() < 48) {
                editingStringBuffer += ch;
            }
            return true;
        }
        if (searchBoxFocused) {
            insertIntoSearch(ch);
            resetScrolls();
            lastSearchActivityMillis = System.currentTimeMillis();
            return true;
        }
        return false;
    }

    private void resetScrolls() {
        Arrays.fill(colTargetScrolls, 0.0f);
    }

    private void focusClientSettings() {
        Module cs = ModuleManager.getInstance().getModule(ClientSettings.class);
        if (cs != null) {
            toggleModuleDrawer(cs);
            colTargetScrolls[4] = colMaxScrolls[4];
            GuiSoundManager.playClick();
        }
    }

    private void toggleModuleDrawer(Module mod) {
        if (mod == null) return;
        boolean next = !mod.isExpanded();
        mod.setExpanded(next);
        float sm = Mth.clamp(ClientSettings.getSpeedMultiplier(), 0.4f, 2.5f);
        long dur = (long) ((next ? 270L : 220L) / sm);
        mod.getExpandAnimation().setTarget(next ? 1.0f : 0.0f, dur,
                next ? Easing.EASE_OUT_QUART : Easing.EASE_IN_OUT_QUART);
    }

    private void onSearchBoxMouseDown(float clickVx) {
        editingStringSetting = null;
        searchBoxFocused = true;
        long nowMs = System.currentTimeMillis();
        lastSearchActivityMillis = nowMs;
        int idx = getSearchCharIndexAt(clickVx);

        if (searchWasFocusedBeforeClick && (nowMs - lastSearchClickMillis) <= 360L && Math.abs(idx - lastSearchClickIdx) <= 2) {
            lastSearchClickCount++;
        } else {
            lastSearchClickCount = 1;
        }
        lastSearchClickMillis = nowMs;
        lastSearchClickIdx = idx;

        if (lastSearchClickCount == 2) {
            selectSearchWordAt(idx);
            searchDraggingSelection = false;
        } else if (lastSearchClickCount >= 3) {
            searchSelectionEnd = 0;
            searchCursor = searchText.length();
            searchDraggingSelection = false;
        } else {
            if (searchWasFocusedBeforeClick && isShiftDown()) {
                searchCursor = idx;
            } else {
                searchCursor = idx;
                searchSelectionEnd = idx;
            }
            searchDraggingSelection = true;
        }
    }

    private int getSearchCharIndexAt(float clickVx) {
        if (searchText.isEmpty()) return 0;
        float relX = clickVx - (lastSearchTextOriginX - searchScrollX);
        if (relX <= 0.0f) return 0;
        float totalW = Fonts.sfRegular.a(searchText, 11.0f);
        if (relX >= totalW) return searchText.length();

        int bestIdx = 0;
        float bestDist = relX;
        for (int i = 1; i <= searchText.length(); i++) {
            float w = Fonts.sfRegular.a(searchText.substring(0, i), 11.0f);
            float d = Math.abs(relX - w);
            if (d < bestDist) {
                bestDist = d;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void selectSearchWordAt(int idx) {
        if (searchText.isEmpty()) {
            searchCursor = 0;
            searchSelectionEnd = 0;
            return;
        }
        int len = searchText.length();
        int pivot = Mth.clamp(idx, 0, len - 1);
        if (idx == len && len > 0) pivot = len - 1;
        char ch = searchText.charAt(pivot);
        boolean word = isWordChar(ch);
        boolean space = Character.isWhitespace(ch);

        int start = pivot;
        while (start > 0) {
            char prev = searchText.charAt(start - 1);
            if (word ? !isWordChar(prev) : (space ? !Character.isWhitespace(prev) : (isWordChar(prev) || Character.isWhitespace(prev)))) {
                break;
            }
            start--;
        }
        int end = pivot + 1;
        while (end < len) {
            char nxt = searchText.charAt(end);
            if (word ? !isWordChar(nxt) : (space ? !Character.isWhitespace(nxt) : (isWordChar(nxt) || Character.isWhitespace(nxt)))) {
                break;
            }
            end++;
        }
        searchSelectionEnd = start;
        searchCursor = end;
    }

    private void deleteSearchSelection() {
        int sStart = Math.min(searchCursor, searchSelectionEnd);
        int sEnd = Math.max(searchCursor, searchSelectionEnd);
        if (sEnd > sStart) {
            searchText = searchText.substring(0, sStart) + searchText.substring(sEnd);
            searchCursor = sStart;
            searchSelectionEnd = sStart;
        }
    }

    private void insertIntoSearch(String text) {
        if (text == null || text.isEmpty()) return;
        int sStart = Math.min(searchCursor, searchSelectionEnd);
        int sEnd = Math.max(searchCursor, searchSelectionEnd);
        String pre = searchText.substring(0, sStart);
        String post = searchText.substring(sEnd);
        int room = 36 - (pre.length() + post.length());
        if (room <= 0) return;
        String add = text.length() > room ? text.substring(0, room) : text;
        searchText = pre + add + post;
        searchCursor = pre.length() + add.length();
        searchSelectionEnd = searchCursor;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static int findPrevWordBoundary(String s, int pos) {
        int i = Mth.clamp(pos, 0, s.length());
        while (i > 0 && !isWordChar(s.charAt(i - 1))) i--;
        while (i > 0 && isWordChar(s.charAt(i - 1))) i--;
        return i;
    }

    private static int findNextWordBoundary(String s, int pos) {
        int i = Mth.clamp(pos, 0, s.length());
        int n = s.length();
        while (i < n && !isWordChar(s.charAt(i))) i++;
        while (i < n && isWordChar(s.charAt(i))) i++;
        return i;
    }

    private void toggleConfigPopup() {
        configPopupOpen = !configPopupOpen;
        configInputFocused = false;
        pendingDeleteConfig = null;
        if (configPopupOpen) {
            cachedConfigList = ConfigManager.getConfigs();
            configPopupScroll = 0.0f;
            configPopupTargetScroll = 0.0f;
            openModePopup = null;
            searchBoxFocused = false;
        }
        GuiSoundManager.playClick();
    }

    private void createConfigFromInput() {
        String clean = ConfigManager.sanitizeName(configInputText);
        if (clean.isEmpty()) {
            configInputFocused = true;
            return;
        }
        ConfigManager.save(clean);
        cachedConfigList = ConfigManager.getConfigs();
        configInputText = "";
        configInputFocused = false;
        configSavedFlashUntil = System.currentTimeMillis() + 1400L;
        GuiSoundManager.playClick();
    }

    private void renderConfigPopup(GuiGraphicsExtractor context, float mx, float my, float guiAlpha, int accent,
                                   boolean frostCaptured, float dt, boolean smooth, float speedMult) {
        float target = configPopupOpen ? 1.0f : 0.0f;
        configPopupAnim = damp(configPopupAnim, target, smooth ? 17.0f * speedMult : 999.0f, dt);
        if (Math.abs(configPopupAnim - target) < 0.005f) configPopupAnim = target;
        if (configPopupAnim <= 0.01f) return;

        if (cachedConfigList.isEmpty()) {
            cachedConfigList = ConfigManager.getConfigs();
        }
        float alpha = easeOutCubic(configPopupAnim) * guiAlpha;
        float popW = CONFIG_POPUP_W;
        float pad = 6.0f;
        int visibleCount = Math.max(1, Math.min(cachedConfigList.size(), CONFIG_MAX_VISIBLE));
        float listH = visibleCount * CONFIG_ITEM_H;
        float totalListH = cachedConfigList.size() * CONFIG_ITEM_H;
        configPopupMaxScroll = Math.max(0.0f, totalListH - listH);
        configPopupTargetScroll = Mth.clamp(configPopupTargetScroll, 0.0f, configPopupMaxScroll);
        configPopupScroll = damp(configPopupScroll, configPopupTargetScroll, smooth ? 18.0f * speedMult : 999.0f, dt);

        float inputH = 22.0f;
        float actionsH = 22.0f;
        float popH = pad + listH + 7.0f + inputH + 6.0f + actionsH + pad;
        float popX = configPopupX;
        float slideY = (1.0f - easeOutCubic(configPopupAnim)) * -6.0f;
        float popY = configPopupY + slideY;

        drawGlassPanel(context, popX, popY, popW, popH, 10.0f, COL_PANEL, 0.94f * alpha, frostCaptured, true);
        drawFlushOutline(context, popX, popY, popW, popH, 10.0f, 1.0f, ColorUtil.withAlphaFloat(accent, 0.24f * alpha));

        String active = ConfigManager.getCurrentConfig();
        long now = System.currentTimeMillis();
        if (pendingDeleteConfig != null && now > pendingDeleteUntil) {
            pendingDeleteConfig = null;
        }

        // 1. Scrollable config list
        Render2D.enableScissor(context, popX + 2.0f, popY + pad, popX + popW - 2.0f, popY + pad + listH);
        float curY = popY + pad - configPopupScroll;
        for (String name : cachedConfigList) {
            if (curY + CONFIG_ITEM_H >= popY + pad - 2.0f && curY <= popY + pad + listH + 2.0f) {
                boolean isActive = name.equals(active);
                boolean rowHov = configPopupOpen && mx >= popX + pad && mx <= popX + popW - pad
                        && my >= Math.max(curY, popY + pad) && my <= Math.min(curY + CONFIG_ITEM_H, popY + pad + listH);
                if (isActive) {
                    Render2D.drawRoundedRect(context, popX + pad, curY + 1.0f, popW - pad * 2.0f, CONFIG_ITEM_H - 2.0f, 6.0f,
                            ColorUtil.withAlphaFloat(accent, 0.18f * alpha));
                } else if (rowHov) {
                    Render2D.drawRoundedRect(context, popX + pad, curY + 1.0f, popW - pad * 2.0f, CONFIG_ITEM_H - 2.0f, 6.0f,
                            ColorUtil.withAlphaFloat(COL_CONTROL_HOVER, 0.85f * alpha));
                }

                float midY = curY + CONFIG_ITEM_H * 0.5f;
                if (isActive) {
                    Render2D.drawRoundedRect(context, popX + pad + 7.0f, midY - 2.5f, 5.0f, 5.0f, 2.5f,
                            ColorUtil.withAlphaFloat(accent, alpha));
                }
                Font labelFont = isActive ? Fonts.b : Fonts.sfRegular;
                String disp = truncate(labelFont, name, 11.0f, popW - pad * 2.0f - 38.0f);
                int labelCol = isActive ? TEXT_PRIMARY : (rowHov ? TEXT_PRIMARY : TEXT_SECONDARY);
                labelFont.a(Render2D.getMatrix(context), disp, snapX(popX + pad + (isActive ? 17.0f : 9.0f)),
                        snapY(labelFont.a(disp, 11.0f, midY)), 11.0f, ColorUtil.withAlphaFloat(labelCol, alpha));

                if (!isActive && !"default".equalsIgnoreCase(name)) {
                    boolean confirmDel = name.equals(pendingDeleteConfig);
                    if (rowHov || confirmDel) {
                        float delX = popX + popW - pad - 16.0f;
                        boolean delHov = mx >= delX - 2.0f && mx <= popX + popW - pad;
                        int delCol = confirmDel ? 0xFFFF6B6B : (delHov ? 0xFFFF8A8A : TEXT_MUTED);
                        if (confirmDel) {
                            Fonts.b.a(Render2D.getMatrix(context), "?", snapX(delX + 4.0f),
                                    snapY(Fonts.b.a("?", 10.5f, midY)), 10.5f, ColorUtil.withAlphaFloat(delCol, alpha));
                        } else {
                            Fonts.a.drawCentered(Render2D.getMatrix(context), GLYPH_CROSS,
                                    snapX(delX + 7.0f), snapY(midY), 8.0f, ColorUtil.withAlphaFloat(delCol, alpha), 0.0f);
                        }
                    }
                }
            }
            curY += CONFIG_ITEM_H;
        }
        Render2D.disableScissor(context);

        // Divider
        float divY = popY + pad + listH + 3.0f;
        Render2D.drawRoundedRect(context, popX + pad, divY, popW - pad * 2.0f, 1.0f, 0.5f,
                ColorUtil.rgba(195, 202, 218, (int) (20 * alpha)));

        // 2. Quick create input + "+" button
        float inputY = popY + pad + listH + 7.0f;
        float addW = 24.0f;
        float inputW = popW - pad * 2.0f - addW - 5.0f;
        float inputX = popX + pad;
        boolean inputHov = configPopupOpen && mx >= inputX && mx <= inputX + inputW && my >= inputY && my <= inputY + inputH;
        Render2D.drawRoundedRect(context, inputX, inputY, inputW, inputH, 6.0f,
                ColorUtil.withAlphaFloat(inputHov || configInputFocused ? COL_CONTROL_HOVER : COL_CONTROL, 0.92f * alpha));
        if (configInputFocused) {
            drawFlushOutline(context, inputX, inputY, inputW, inputH, 6.0f, 1.0f,
                    ColorUtil.withAlphaFloat(accent, 0.55f * alpha));
        }
        String inputDisp = configInputText.isEmpty() && !configInputFocused ? "Новый конфиг..." : configInputText;
        String clippedInput = truncate(Fonts.sfRegular, inputDisp, 10.5f, inputW - 14.0f);
        int inputCol = configInputText.isEmpty() && !configInputFocused ? TEXT_MUTED : TEXT_PRIMARY;
        float inputMidY = inputY + inputH * 0.5f;
        Fonts.sfRegular.a(Render2D.getMatrix(context), clippedInput, snapX(inputX + 7.0f),
                snapY(Fonts.sfRegular.a(clippedInput, 10.5f, inputMidY)), 10.5f, ColorUtil.withAlphaFloat(inputCol, alpha));
        if (configInputFocused && (now % 1000L) < 550L) {
            float caretX = inputX + 7.5f + Fonts.sfRegular.a(clippedInput, 10.5f);
            Render2D.drawRoundedRect(context, Math.min(caretX, inputX + inputW - 5.0f), inputY + 5.0f, 1.1f, 12.0f, 0.5f,
                    ColorUtil.withAlphaFloat(accent, alpha));
        }

        float addX = inputX + inputW + 5.0f;
        boolean addHov = configPopupOpen && mx >= addX && mx <= addX + addW && my >= inputY && my <= inputY + inputH;
        Render2D.drawRoundedRect(context, addX, inputY, addW, inputH, 6.0f,
                ColorUtil.withAlphaFloat(addHov ? accent : COL_CONTROL_HOVER, (addHov ? 0.85f : 0.90f) * alpha));
        Fonts.b.a(Render2D.getMatrix(context), "+", snapX(addX + (addW - Fonts.b.a("+", 12.5f)) * 0.5f),
                snapY(Fonts.b.a("+", 12.5f, inputMidY)), 12.5f,
                ColorUtil.withAlphaFloat(addHov ? 0xFF10131C : TEXT_PRIMARY, alpha));

        // 3. Bottom action row: "Сохранить" & "Папка"
        float actionsY = inputY + inputH + 6.0f;
        float btnW = (popW - pad * 2.0f - 5.0f) * 0.5f;
        float saveX = popX + pad;
        float dirX = saveX + btnW + 5.0f;
        float actMidY = actionsY + actionsH * 0.5f;

        boolean savedFlash = now < configSavedFlashUntil;
        boolean saveHov = configPopupOpen && mx >= saveX && mx <= saveX + btnW && my >= actionsY && my <= actionsY + actionsH;
        Render2D.drawRoundedRect(context, saveX, actionsY, btnW, actionsH, 6.0f,
                ColorUtil.withAlphaFloat(savedFlash ? 0xFF285C43 : (saveHov ? COL_CONTROL_HOVER : COL_CONTROL), 0.90f * alpha));
        String saveLabel = savedFlash ? "Сохранено" : "Сохранить";
        float saveTw = Fonts.sfRegular.a(saveLabel, 10.5f);
        Fonts.sfRegular.a(Render2D.getMatrix(context), saveLabel, snapX(saveX + (btnW - saveTw) * 0.5f),
                snapY(Fonts.sfRegular.a(saveLabel, 10.5f, actMidY)), 10.5f,
                ColorUtil.withAlphaFloat(savedFlash ? 0xFFA8F0C6 : (saveHov ? TEXT_PRIMARY : TEXT_SECONDARY), alpha));

        boolean dirHov = configPopupOpen && mx >= dirX && mx <= dirX + btnW && my >= actionsY && my <= actionsY + actionsH;
        Render2D.drawRoundedRect(context, dirX, actionsY, btnW, actionsH, 6.0f,
                ColorUtil.withAlphaFloat(dirHov ? COL_CONTROL_HOVER : COL_CONTROL, 0.90f * alpha));
        String dirLabel = "Папка";
        float dirTw = Fonts.sfRegular.a(dirLabel, 10.5f);
        Fonts.sfRegular.a(Render2D.getMatrix(context), dirLabel, snapX(dirX + (btnW - dirTw) * 0.5f),
                snapY(Fonts.sfRegular.a(dirLabel, 10.5f, actMidY)), 10.5f,
                ColorUtil.withAlphaFloat(dirHov ? TEXT_PRIMARY : TEXT_SECONDARY, alpha));
    }

    private void cycleConfig() {
        File dir = ConfigManager.getConfigDir();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
        if (files == null || files.length == 0) {
            ConfigManager.save();
            GuiSoundManager.playClick();
            return;
        }
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String cur = ConfigManager.getCurrentConfig();
        int idx = -1;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName().substring(0, files[i].getName().length() - 5);
            if (n.equalsIgnoreCase(cur)) {
                idx = i;
                break;
            }
        }
        File next = files[(idx + 1) % files.length];
        String nextName = next.getName().substring(0, next.getName().length() - 5);
        ConfigManager.save();
        ConfigManager.load(nextName);
        GuiSoundManager.playClick();
    }

    private float computeColumnContentHeight(List<Module> modules, boolean smooth) {
        float h = COL_PAD_Y * 2.0f;
        float visibleTotal = 0.0f;
        int count = 0;
        for (int i = 0; i < modules.size(); i++) {
            Module m = modules.get(i);
            float sEase = easeOutCubic(searchMatchAnims.getOrDefault(m, 1.0f));
            if (sEase <= 0.008f) continue;

            float fullDrawerH = computeDrawerHeight(m, smooth);
            float rawD = (fullDrawerH > 0.5f) ? drawerAnims.getOrDefault(m, m.isExpanded() ? 1.0f : 0.0f) : 0.0f;
            float d = rawD * sEase;
            float rowBlock = ROW_H * sEase;
            if (d > 0.006f && fullDrawerH > 0.5f) {
                rowBlock += ROW_GAP * sEase + fullDrawerH * d;
            }
            if (count > 0) {
                visibleTotal += ROW_GAP * sEase;
            }
            visibleTotal += rowBlock;
            count++;
        }
        return h + visibleTotal;
    }

    private float computeDrawerHeight(Module mod, boolean smooth) {
        float rowsAndGaps = 0.0f;
        float maxVis = 0.0f;
        for (Setting s : mod.getSettings()) {
            float visP = smooth ? s.getVisibilityProgress() : (s.isVisible() ? 1.0f : 0.0f);
            if (visP <= 0.004f) continue;
            float rowH = (s instanceof SliderSetting) ? SLIDER_ROW_H : SETTING_ROW_H;
            rowsAndGaps += (rowH + DRAWER_GAP) * visP;
            maxVis = Math.max(maxVis, visP);
        }
        if (rowsAndGaps <= 0.001f) return 0.0f;
        return Math.max(0.0f, (DRAWER_PAD * 2.0f - DRAWER_GAP) * maxVis + rowsAndGaps);
    }

    private static boolean hasVisibleSettings(Module mod) {
        for (Setting s : mod.getSettings()) {
            if (s.isVisible()) return true;
        }
        return false;
    }

    private static void stepMode(ModeSetting mode, int dir) {
        List<String> modes = mode.getModes();
        if (modes == null || modes.isEmpty()) return;
        int idx = modes.indexOf(mode.get());
        int next = (idx + dir + modes.size()) % modes.size();
        mode.set(modes.get(next));
    }

    private static void updateSlider(SliderSetting sl, float trackX, float trackW, float mouseX) {
        double ratio = Mth.clamp((mouseX - trackX) / Math.max(1.0f, trackW), 0.0f, 1.0f);
        double oldVal = sl.get();
        sl.set(sl.getMin() + (sl.getMax() - sl.getMin()) * ratio);
        if (Math.abs(sl.get() - oldVal) > 1e-4) {
            GuiSoundManager.playSlider();
        }
    }

    private static String formatSliderValue(SliderSetting sl) {
        double inc = sl.getStep();
        double val = sl.get();
        if (inc >= 1.0) {
            return String.valueOf((int) Math.round(val));
        }
        if (inc >= 0.09) {
            return String.format(Locale.US, "%.1f", val);
        }
        return String.format(Locale.US, "%.2f", val);
    }

    private static String truncate(Font font, String text, float size, float maxW) {
        if (text == null || text.isEmpty() || font.a(text, size) <= maxW) return text == null ? "" : text;
        String dots = "…";
        float dotsW = font.a(dots, size);
        for (int len = text.length() - 1; len > 0; len--) {
            String sub = text.substring(0, len);
            if (font.a(sub, size) + dotsW <= maxW) {
                return sub + dots;
            }
        }
        return text.substring(0, 1);
    }

    private static boolean isCtrlDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    private static boolean isShiftDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    private static float damp(float cur, float target, float speed, float dt) {
        if (speed >= 500.0f) return target;
        float factor = 1.0f - (float) Math.exp(-speed * dt);
        float next = cur + (target - cur) * factor;
        return Math.abs(target - next) < 0.001f ? target : next;
    }

    private static float computeElementProgress(float rawP, float delay, float duration, String mode) {
        if ("Выкл".equals(mode) || "Lens".equals(mode) || "Простая".equals(mode)) {
            return rawP;
        }
        return Mth.clamp((rawP - delay) / Math.max(0.05f, duration), 0.0f, 1.0f);
    }

    private static float smoothstep(float t) {
        float x = Mth.clamp(t, 0.0f, 1.0f);
        return x * x * (3.0f - 2.0f * x);
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - Mth.clamp(t, 0.0f, 1.0f);
        return 1.0f - inv * inv * inv;
    }

    private static float easeOutQuart(float t) {
        float inv = 1.0f - Mth.clamp(t, 0.0f, 1.0f);
        float inv2 = inv * inv;
        return 1.0f - inv2 * inv2;
    }

    private static float easeOutQuint(float t) {
        float inv = 1.0f - Mth.clamp(t, 0.0f, 1.0f);
        float inv2 = inv * inv;
        return 1.0f - inv2 * inv2 * inv;
    }

    private static float easeOutSine(float t) {
        return (float) Math.sin(Mth.clamp(t, 0.0f, 1.0f) * Math.PI * 0.5);
    }

    private static float easeOutBackSoft(float t) {
        float c1 = 1.05f;
        float c3 = c1 + 1.0f;
        float x = Mth.clamp(t, 0.0f, 1.0f) - 1.0f;
        return 1.0f + c3 * x * x * x + c1 * x * x;
    }

    private static final class DropdownColumn {
        final String title;
        final String glyph;
        final List<Module> modules = new ArrayList<>();

        DropdownColumn(String title, String glyph) {
            this.title = title;
            this.glyph = glyph;
        }
    }

    private record HitRect(float x, float y, float w, float h, Runnable onLeft, Runnable onRight, Runnable onMiddle) {
        boolean contains(float mx, float my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }
}
