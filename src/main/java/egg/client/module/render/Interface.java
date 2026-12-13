package egg.client.module.render;
import egg.client.render.hud.WidgetLayout;
import egg.client.render.hud.TargetLayout.Spec;

import egg.client.util.InputAccess;

import com.mojang.blaze3d.platform.InputConstants;

import org.joml.Matrix3x2f;
import egg.client.util.animation.Animation;
import egg.client.util.animation.Easing;
import com.mojang.blaze3d.platform.NativeImage;
import egg.client.config.ConfigManager;
import egg.client.media.Artist;
import egg.client.media.OptMedia;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.DynamicGuiTextures;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.hud.HudContextMenu;
import egg.client.render.hud.HudSnapHelper;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.ScissorUtil;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.AudioMeter;
import egg.client.util.ColorUtil;
import egg.client.util.MediaTracker;
import java.io.ByteArrayInputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public class Interface extends Module implements WidgetLayout.Editable {
    private final WidgetLayout layout = new WidgetLayout(this,196,28,0,
            new Spec("Логотип",7,7,14,14),
            new Spec("Название",26,8,56,12),
            new Spec("FPS",87,8,39,12),
            new Spec("Пинг",130,8,30,12),
            new Spec("Часы",163,8,27,12));
    @Override public WidgetLayout parts(){return layout;}
    @Override public void previewParts(GuiGraphicsExtractor context,float x,float y,float zoom){
        layout.preview(x,y,zoom,Interface.getInstance().getWatermarkBgColor(),opacity.get());
        drawMark();
    }
    private void drawMark(){
        var logo=layout.cell(0,0);
        if(logo.visible() && showLogo.isEnabled())Draw2DProcessor.INSTANCE.a(new Matrix3x2f(),DynamicGuiTextures.getEggMark(),
                logo.x(),logo.y(),logo.w(),logo.h(),0,ColorUtil.withAlphaFloat(Theme.getAccent(),layout.alpha));
        var now=java.time.LocalTime.now();
        int bright=ColorUtil.withAlphaFloat(0xFFF6F8FF,layout.alpha);
        int dim=ColorUtil.withAlphaFloat(0xFFB7C3D7,layout.alpha);
        layout.cell(1,0).text("none".equalsIgnoreCase(brand.get())?"Egg Visuals":brand.get(),10.5f,bright,false);
        if(showFps.isEnabled()) layout.cell(2,0).text(Math.round(animatedFps)+" fps",10,bright,true);
        if(pingSetting().isEnabled()) layout.cell(3,0).text(Math.max(0,Math.round(animatedPing))+"ms",9.5f,dim,true);
        if(showTime.isEnabled()) layout.cell(4,0).text(String.format(java.util.Locale.ROOT,"%02d:%02d",now.getHour(),now.getMinute()),9.5f,dim,true);
    }

    private static Interface instance;

    public static Interface getInstance() {
        return instance;
    }

    private static final Identifier EGG_LOGO = Identifier.fromNamespaceAndPath("egg", "textures/egg_logo.png");
    private static final Identifier ICON_FPS = Identifier.fromNamespaceAndPath("egg", "textures/hud/fps.png");
    private static final Identifier ICON_TPS = Identifier.fromNamespaceAndPath("egg", "textures/hud/tps.png");
    private static final Identifier ICON_TIME = Identifier.fromNamespaceAndPath("egg", "textures/hud/time.png");
    private static final Identifier ICON_PING = Identifier.fromNamespaceAndPath("egg", "textures/hud/ping.png");
    private static final Identifier ICON_SERVER = Identifier.fromNamespaceAndPath("egg", "textures/hud/server.png");
    private static final Identifier ICON_USER = Identifier.fromNamespaceAndPath("egg", "textures/hud/user.png");

    private static final Identifier FUNTIME_ICON = Identifier.fromNamespaceAndPath("egg", "textures/servers/funtime.png");
    private static final Identifier REALLYWORLD_ICON = Identifier.fromNamespaceAndPath("egg", "textures/servers/reallyworld.png");
    private static final Identifier SPACETIME_ICON = Identifier.fromNamespaceAndPath("egg", "textures/servers/spacetime.png");
    private static final Identifier ALBUM_ART_ID = Identifier.fromNamespaceAndPath("egg", "dynamic/media_cover");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private static final ExecutorService MEDIA_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Egg-OptMedia-Poll");
        t.setDaemon(true);
        return t;
    });

    private final BooleanSetting showDynamicIsland = new BooleanSetting("Динамик айленд", true, "Отображать Dynamic Island при воспроизведении музыки");
    private final SliderSetting islandScale = new SliderSetting("Размер острова", 1.0, 0.5, 1.5, 0.05, "Масштаб Dynamic Island");
    private final BooleanSetting islandAdaptBossBar = new BooleanSetting("Подстраивать под босс бар", true, "Плавно сдвигать Dynamic Island при появлении полосы босса");
    private final BooleanSetting islandAutoExpand = new BooleanSetting("Раскрывать при смене трека", true, "Кратковременно раскрывать Dynamic Island при включении нового трека");
    private final ColorSetting dynamicIslandBgColor = new ColorSetting("Цвет фона айленда", 0xFF0D0E14);

    private final ModeSetting watermarkStyle = new ModeSetting("Вид ватермарки", "Компактная", "Оформление ватермарки", "Классика", "Компактная");
    private final BooleanSetting compactPing = new BooleanSetting("Пинг в капсуле", true, "Показывать задержку в миллисекундах");
    private final SliderSetting compactX = new SliderSetting("Капсула X", 1, 0, 1, 0.001, "Положение компактной ватермарки");
    private final SliderSetting compactY = new SliderSetting("Капсула Y", 0, 0, 1, 0.001, "Положение компактной ватермарки");
    private final SliderSetting hudMist = new SliderSetting("Дымка HUD", 65, 0, 100, 5, "Интенсивность мягкой тени вокруг панелей");
    private final ModeSetting brand = new ModeSetting("Бренд", "Egg Visuals", "Бренд в ватермарке", "Egg Visuals", "Egg", "none");
    private final BooleanSetting showLogo = new BooleanSetting("Иконка", true, "Показывать логотип");
    private final BooleanSetting showNick = new BooleanSetting("Логин в клиенте", false, "Отображать ник игрока");
    private final BooleanSetting showServer = new BooleanSetting("Сервер", false, "Отображать сервер и иконку");
    private final BooleanSetting showFps = new BooleanSetting("Частота кадров", true, "Показывать FPS");
    private final BooleanSetting showTps = new BooleanSetting("Задержка сервера", true, "Показывать TPS");
    private final BooleanSetting showPing = new BooleanSetting("Задержка игрока", false, "Показывать Ping");
    private final BooleanSetting showTime = new BooleanSetting("Текущее время", true, "Показывать время");
    private final BooleanSetting showCoords = new BooleanSetting("Координаты", false, "Показывать координаты XYZ");
    private final BooleanSetting showSpeed = new BooleanSetting("Скорость игрока", false, "Показывать скорость перемещения");
    private final BooleanSetting sideMode = new BooleanSetting("Боковое отображение", false, "Прижимать ватермарку к левому краю");

    private final ColorSetting watermarkBgColor = new ColorSetting("Цвет фона ватермарки", 0xD614151E);
    private final BooleanSetting brandThemeGradient = new BooleanSetting("Цвет бренда из темы", true, "Использовать градиент темы для названия бренда");
    private final ColorSetting titleColor1 = new ColorSetting("Цвет надписи 1", ColorUtil.interpolate(0xFFFFFFFF, Theme.ACCENT, 0.20f));
    private final ColorSetting titleColor2 = new ColorSetting("Цвет надписи 2", ColorUtil.interpolate(0xFFFFFFFF, Theme.ACCENT, 0.55f));
    private final SliderSetting rounding = new SliderSetting("Скругление", 7.0, 0.0, 16.0, 0.5, "Скругление углов элементов");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 175.0, 10.0, 255.0, 5.0, "Прозрачность фона интерфейса");
    private final BooleanSetting hudBlur = new BooleanSetting("Блюр HUD", true, "Размытие фона под элементами интерфейса (Neverlose)");
    private final SliderSetting hudBlurStrength = new SliderSetting("Сила блюра", 14.0, 4.0, 30.0, 1.0, "Интенсивность размытия под элементами HUD");
    private final BooleanSetting hudThemeGradient = new BooleanSetting("Градиент HUD", false, "Мягкий градиент на фоне элементов");
    private final SliderSetting hudGradientStrength = new SliderSetting("Сила градиента", 60.0, 5.0, 100.0, 5.0, "Интенсивность градиента");
    private final ColorSetting hudGradientColor = new ColorSetting("Цвет градиента HUD", 0xFFA855F7, "Цвет градиента фона элементов HUD");

    private final SliderSetting posX = new SliderSetting("X", 0.015, 0.0, 1.0, 0.001, "Позиция X");
    private final SliderSetting posY = new SliderSetting("Y", 0.015, 0.0, 1.0, 0.001, "Позиция Y");
    private final SliderSetting hudScale = new SliderSetting("Размер HUD", 1.0, 0.5, 1.5, 0.05, "Масштаб элементов HUD");
    private final BooleanSetting hideInContainers = new BooleanSetting("Скрывать в инвентаре", false, "Приглушать HUD при открытии сундуков и инвентаря");

    private final BooleanSetting combatMode = new BooleanSetting("ПВП режим", false, "Изменять элементы интерфейса во время боя");
    private final ModeSetting combatAction = new ModeSetting("Режим в бою", "Прозрачность", "Что делать с элементами в бою", "Прозрачность", "Размер", "Оба");
    private final ModeSetting combatElements = new ModeSetting("Элементы в бою", "Все", "Какие элементы изменять в бою", "Все", "Только ватермарка", "Ватермарка + Поушены", "Ватермарка + Остров");
    private final SliderSetting combatScale = new SliderSetting("Размер в бою", 0.70, 0.20, 1.0, 0.05, "Масштаб элементов в бою");
    private final SliderSetting combatOpacity = new SliderSetting("Прозрачность в бою", 50.0, 0.0, 100.0, 5.0, "Прозрачность элементов в бою (%)");
    private final SliderSetting combatTimeout = new SliderSetting("Время боя", 5.0, 1.0, 15.0, 0.5, "Длительность режима боя после удара (сек)");

    private final Animation combatAnim = new Animation(0.0f, 320L, Easing.EASE_OUT_CUBIC);
    private final Animation containerDimAnim = new Animation(1.0f, 220L, Easing.EASE_OUT_CUBIC);
    private long lastCombatTime = 0L;

    private float lastIslandX = 0.0f;
    private float lastIslandY = 0.0f;
    private float lastIslandW = 185.0f;
    private float lastIslandH = 30.0f;
    private boolean islandActive = false;
    private float islandBottom = 0.0f;
    private long trackChangeExpandUntil = 0L;
    private final Animation islandYAnim = new Animation(8.0f, 360L, Easing.EASE_OUT_CUBIC);

    private float animatedFps = 60.0f;
    private float animatedPing = 0.0f;
    private double lastPlayerX = 0.0;
    private double lastPlayerZ = 0.0;
    private float animatedSpeedBps = 0.0f;
    private float animatedWatermarkY = 8.0f;

    private final RollingNumber fpsRolling = new RollingNumber();
    private final RollingNumber tpsRolling = new RollingNumber();
    private final RollingNumber pingRolling = new RollingNumber();
    private final RollingNumber speedRolling = new RollingNumber();

    private long lastMediaPollTime = 0L;
    private final Artist artistStruct = new Artist();
    private volatile boolean hasActiveMedia = false;
    private volatile String currentMediaTitle = "";
    private volatile String currentMediaArtist = "";
    private volatile boolean isMediaPlaying = false;
    private volatile byte[] pendingCoverBytes = null;
    private int currentCoverHash = 0;
    private String lastTrackKey = "";
    private DynamicTexture coverTexture = null;
    private boolean hasCoverArt = false;
    private int dominantAccentColor = 0xFF4A7CC4;
    private volatile float currentMediaVolume = 0.85f;
    private float animatedVolume = 0.85f;
    private float animatedLoudness = 0.5f;
    private float accumulatedWavePhase = 0.0f;
    private long lastWaveUpdateTime = 0L;

    private boolean islandExpanded = false;
    private float islandExpandAnim = 0.0f;
    private final Animation islandExpandAnimation = new Animation(0.0f, 380L, Easing.EASE_OUT_BACK);
    private boolean isSeeking = false;
    private long currentDurationMs = 0L;
    private long currentPositionMs = 0L;
    private long lastFrameTime = 0L;
    private float scrollOffset = 0.0f;
    private long lastScrollTime = 0L;

    private float lastArtX = 0.0f;
    private float lastArtY = 0.0f;
    private float lastArtSize = 22.0f;
    private float lastWaveX = 0.0f;
    private float lastWaveW = 0.0f;
    private float lastRowY = 0.0f;
    private float lastBtnPrevX = 0.0f;
    private float lastBtnNextX = 0.0f;
    private float lastCloseX = 0.0f;
    private float lastCloseY = 0.0f;

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;
    private final HudContextMenu contextMenu = new HudContextMenu("Элементы HUD");
    private HudSnapHelper.SnapResult currentSnap = null;

    private float lastX = 0.0f;
    private float lastY = 0.0f;
    private float lastW = 100.0f;
    private float lastH = 28.0f;

    public float getLastX() { return lastX; }
    public float getLastY() { return lastY; }
    public float getLastW() { return lastW; }
    public float getLastH() { return lastH; }

    public Interface() {
        super("Interface", "Отображает панели с информацией о частоте кадров, пинге и координатах", Category.ESP);
        instance = this;

        contextMenu.addMode("Ватермарка", watermarkStyle::get, () -> { layout.custom.set(false); watermarkStyle.cycle(); });
        contextMenu.addToggle("Айленд", () -> showDynamicIsland.isEnabled(), () -> showDynamicIsland.toggle());
        contextMenu.addToggle("Иконка", () -> showLogo.isEnabled(), () -> { layout.custom.set(false); showLogo.toggle(); });
        contextMenu.addToggle("Логин", () -> showNick.isEnabled(), () -> { layout.custom.set(false); showNick.toggle(); });
        contextMenu.addToggle("Сервер", () -> showServer.isEnabled(), () -> { layout.custom.set(false); showServer.toggle(); });
        contextMenu.addToggle("FPS", () -> showFps.isEnabled(), () -> { layout.custom.set(false); showFps.toggle(); });
        contextMenu.addToggle("TPS", () -> showTps.isEnabled(), () -> { layout.custom.set(false); showTps.toggle(); });
        contextMenu.addToggle("Ping", () -> pingSetting().isEnabled(), () -> { layout.custom.set(false); pingSetting().toggle(); });
        contextMenu.addToggle("Время", () -> showTime.isEnabled(), () -> { layout.custom.set(false); showTime.toggle(); });
        contextMenu.addToggle("Координаты", () -> showCoords.isEnabled(), () -> { layout.custom.set(false); showCoords.toggle(); });
        contextMenu.addToggle("Скорость", () -> showSpeed.isEnabled(), () -> { layout.custom.set(false); showSpeed.toggle(); });
        contextMenu.addToggle("В инвентаре", () -> hideInContainers.isEnabled(), () -> hideInContainers.toggle());
        contextMenu.addToggle("Боковой режим", () -> sideMode.isEnabled(), () -> { layout.custom.set(false); sideMode.toggle(); });
        contextMenu.addToggle("Градиент HUD", () -> hudThemeGradient.isEnabled(), () -> { layout.custom.set(false); hudThemeGradient.toggle(); });

        hudGradientStrength.setVisible(() -> hudThemeGradient.isEnabled());
        hudGradientColor.setVisible(() -> hudThemeGradient.isEnabled());

        compactX.setVisible(() -> false);
        compactY.setVisible(() -> false);
        compactPing.setVisible(this::isCompact);
        for (BooleanSetting classic : List.of(showNick, showServer, showTps, showPing, showTime, showCoords, showSpeed, sideMode)) {
            classic.setVisible(() -> !isCompact());
        }
        brand.setVisible(() -> !isCompact());
        titleColor1.setVisible(() -> !isCompact() && !brandThemeGradient.isEnabled() && !"none".equalsIgnoreCase(brand.get()));
        titleColor2.setVisible(() -> !isCompact() && !brandThemeGradient.isEnabled() && !"none".equalsIgnoreCase(brand.get()));
        brandThemeGradient.setVisible(() -> !isCompact() && !"none".equalsIgnoreCase(brand.get()));
        hudBlurStrength.setVisible(hudBlur::isEnabled);

        islandScale.setVisible(() -> showDynamicIsland.isEnabled());
        islandAdaptBossBar.setVisible(() -> showDynamicIsland.isEnabled());
        islandAutoExpand.setVisible(() -> showDynamicIsland.isEnabled());

        addSettings(
                showDynamicIsland, islandScale, islandAdaptBossBar, islandAutoExpand,
                watermarkStyle, compactPing, compactX, compactY, hudMist, posX.setVisible(()->false), posY.setVisible(()->false),
                brand, showLogo, showNick, showServer, showFps, showTps, showPing, showTime, showCoords, showSpeed, hideInContainers, sideMode,
                watermarkBgColor, brandThemeGradient, titleColor1, titleColor2, rounding, opacity, hudBlur, hudBlurStrength, hudThemeGradient, hudGradientStrength, hudGradientColor,
                hudScale,
                combatMode, combatAction, combatElements, combatScale, combatOpacity, combatTimeout
        );
        setEnabled(true);
    }

    public float getContainerAlphaFactor() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return 1.0f;
        boolean inContainer = mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
        if (hideInContainers.isEnabled() && inContainer) {
            containerDimAnim.setTarget(0.0f);
        } else {
            containerDimAnim.setTarget(1.0f);
        }
        return containerDimAnim.get();
    }

    private float getTargetIslandY(int screenH) {
        float defaultY = 8.0f;
        if (!this.islandAdaptBossBar.isEnabled()) {
            return defaultY;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || mc.gui.hud.getBossOverlay() == null) {
            return defaultY;
        }
        Map<?, ?> bars = ((egg.client.mixin.BossBarHudAccessor) mc.gui.hud.getBossOverlay()).getBossBars();
        if (bars == null || bars.isEmpty()) {
            return defaultY;
        }
        int count = bars.size();
        int maxDisplayable = Math.max(1, (screenH / 3 - 12) / 19);
        int visibleCount = Math.min(count, maxDisplayable);
        return 12.0f + visibleCount * 19.0f + 6.0f;
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        pollMedia();
        updateCoverTexture();

        if (mc.player != null && mc.player.hurtTime > 0) {
            onCombatHit();
        }
        boolean inCombat = isInCombat();
        combatAnim.setTarget(inCombat ? 1.0f : 0.0f);

        float targetIslandY = getTargetIslandY(screenH);
        if (targetIslandY > this.islandYAnim.getTarget()) {
            this.islandYAnim.setEasing(Easing.EASE_OUT_BACK);
            this.islandYAnim.setDuration(420L);
        } else if (targetIslandY < this.islandYAnim.getTarget()) {
            this.islandYAnim.setEasing(Easing.EASE_OUT_CUBIC);
            this.islandYAnim.setDuration(340L);
        }
        this.islandYAnim.setTarget(targetIslandY);
        float currentIslandY = this.islandYAnim.get();

        boolean curIslandActive = false;
        float curIslandBottom = currentIslandY;
        if (showDynamicIsland.isEnabled()) {
            boolean inChat = ((mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen || mc.gui.screen() instanceof egg.client.ui.HudEditorScreen));
            boolean autoExpanded = islandAutoExpand.isEnabled() && (System.currentTimeMillis() < trackChangeExpandUntil);
            if ((!inChat && !autoExpanded) || !hasActiveMedia || !isMediaPlaying) {
                islandExpanded = false;
            }
            float targetExpand = ((islandExpanded || autoExpanded) && hasActiveMedia && isMediaPlaying) ? 1.0f : 0.0f;
            if (this.islandExpandAnimation.getTarget() != targetExpand) {
                if (targetExpand > 0.5f) {
                    this.islandExpandAnimation.setTarget(1.0f, 380L, Easing.EASE_OUT_BACK);
                } else {
                    this.islandExpandAnimation.setTarget(0.0f, 260L, Easing.EASE_OUT_CUBIC);
                }
            }
            this.islandExpandAnim = this.islandExpandAnimation.get();

            if (hasActiveMedia && isMediaPlaying && currentDurationMs > 0L) {
                long nowTime = System.currentTimeMillis();
                if (lastFrameTime != 0L) {
                    long elapsed = nowTime - lastFrameTime;
                    if (!isSeeking && elapsed > 0 && elapsed < 500) {
                        currentPositionMs = Math.min(currentDurationMs, currentPositionMs + elapsed);
                    }
                }
                lastFrameTime = nowTime;
            } else {
                lastFrameTime = System.currentTimeMillis();
            }

            boolean playing = hasActiveMedia && isMediaPlaying;
            if (playing) {
                curIslandActive = true;
                renderDynamicIsland(context, screenW, currentIslandY);
                float curH = Mth.lerp(this.islandExpandAnim, 30.0f, 70.0f);
                float baseIslandS = islandScale.getValueFloat();
                float combatS = getCombatScaleFactor("island");
                float islandS = baseIslandS * combatS;
                curIslandBottom = currentIslandY + curH * islandS + 6.0f;
            }
        }
        this.islandActive = curIslandActive;
        this.islandBottom = curIslandActive ? curIslandBottom : 0.0f;

        this.animatedFps += (mc.getFps() - this.animatedFps) * 0.15f;
        fpsRolling.update(mc.getFps());

        float targetPing = 0.0f;
        if (mc.player != null && mc.getConnection() != null) {
            PlayerInfo entry = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (entry != null) {
                targetPing = entry.getLatency();
            }
        }
        this.animatedPing += (targetPing - this.animatedPing) * 0.15f;

        float tpsVal = 20.0f;
        if (mc.level != null && mc.level.tickRateManager() != null) {
            tpsVal = mc.level.tickRateManager().tickrate();
        }
        tpsRolling.update(Math.round(tpsVal));

        if (mc.player != null) {
            double dx = mc.player.getX() - lastPlayerX;
            double dz = mc.player.getZ() - lastPlayerZ;
            lastPlayerX = mc.player.getX();
            lastPlayerZ = mc.player.getZ();
            float bps = (float) (Math.sqrt(dx * dx + dz * dz) * 20.0);
            this.animatedSpeedBps += (bps - this.animatedSpeedBps) * 0.2f;
        }

        if(layout.custom.get()){
            layout.place((isCompact()?compactX:posX).getValueFloat(),(isCompact()?compactY:posY).getValueFloat(),hudScale.getValueFloat()*getCombatScaleFactor("watermark"),
                    1,false,getCombatAlphaFactor("watermark")*getContainerAlphaFactor(),Interface.getInstance().getWatermarkBgColor(),opacity.get());
            lastX=layout.x; lastY=layout.y; lastW=layout.w; lastH=layout.h;
            drawMark();
            DrawBatcher.flushPending();
            return;
        }
        if (isCompact()) {
            renderCompact(screenW, screenH);
            return;
        }
        boolean hasLogo = showLogo.isEnabled();
        boolean hasBrand = !"none".equalsIgnoreCase(brand.get());
        String brandStr = brand.get();
        if (brandStr.equalsIgnoreCase("egg client") || brandStr.equalsIgnoreCase("Egg")) {
            brandStr = "Egg Visuals";
        }

        List<WatermarkItem> items = collectItems(mc);
        if (!hasBrand && !hasLogo && items.isEmpty()) return;

        float baseScale = hudScale.getValueFloat();
        float scale = baseScale * getCombatScaleFactor("watermark");

        float radius = rounding.getValueFloat();
        float baseOpacityVal = opacity.getValueFloat() / 255.0f;
        float containerFactor = getContainerAlphaFactor();
        float alphaFactor = getCombatAlphaFactor("watermark") * containerFactor;
        if (alphaFactor <= 0.01f) return;
        float opacityVal = baseOpacityVal * alphaFactor;

        float pillHeight = 28.0f;
        float totalW = calculateWatermarkWidth(hasLogo, hasBrand, brandStr, items);

        float baseX;
        if (sideMode.isEnabled()) {
            baseX = 8.0f;
        } else {
            float pX = posX.getValueFloat();

            if (Math.abs(pX - 0.5f) < 0.02f) {
                baseX = (float) Math.round((screenW - totalW) / 2.0f);
            } else {
                baseX = Math.clamp(pX * (screenW - totalW), 4.0f, screenW - totalW - 4.0f);
            }
        }

        if (dragging && Math.abs(baseX - (screenW - totalW) / 2.0f) < 14.0f) {
            baseX = (float) Math.round((screenW - totalW) / 2.0f);
        }

        float islandX = this.lastIslandX;
        float islandW = this.lastIslandW;
        boolean horizontalOverlap = (baseX < islandX + islandW + 6.0f) && (baseX + totalW * scale > islandX - 6.0f);

        float userTargetY = Math.clamp(posY.getValueFloat() * (screenH - pillHeight), 4.0f, screenH - pillHeight - 4.0f);
        float targetBaseY = (this.islandActive && horizontalOverlap && userTargetY < this.islandBottom) ? this.islandBottom : userTargetY;

        if (this.dragging) {
            this.animatedWatermarkY = userTargetY;
        } else if (Math.abs(this.animatedWatermarkY - targetBaseY) > 0.1f) {
            this.animatedWatermarkY += (targetBaseY - this.animatedWatermarkY) * 0.25f;
        } else {
            this.animatedWatermarkY = targetBaseY;
        }
        float baseY = this.animatedWatermarkY;

        boolean customScale = Math.abs(scale - 1.0f) > 0.001f;

        Matrix3x2f mat = null;
        if (customScale) {
            mat = new Matrix3x2f();
            mat.translate(baseX, baseY);
            mat.scale(scale, scale);
            mat.translate(-baseX, -baseY);

            context.pose().pushMatrix();
            context.pose().translate(baseX, baseY);
            context.pose().scale(scale, scale);
            context.pose().translate(-baseX, -baseY);
        }

        this.lastX = baseX;
        this.lastY = baseY;
        this.lastW = totalW * scale;
        this.lastH = pillHeight * scale;

        int baseBg = getWatermarkBgColor();
        int finalBg = ColorUtil.rgba(ColorUtil.red(baseBg), ColorUtil.green(baseBg), ColorUtil.blue(baseBg), (int) (opacityVal * 255.0f));
        int borderColor = ColorUtil.rgba(255, 255, 255, (int) (22 * alphaFactor));

        Interface.drawHudShadow(mat, baseX, baseY, totalW, pillHeight, radius, alphaFactor, 1f);
        Draw2DProcessor.INSTANCE.drawPanelBlur(mat, baseX, baseY, totalW, pillHeight, radius, alphaFactor);
        Draw2DProcessor.INSTANCE.drawRect(mat, baseX, baseY, totalW, pillHeight, radius, finalBg);
        Draw2DProcessor.INSTANCE.drawOutline(mat, baseX, baseY, totalW, pillHeight, radius, 0.8f, borderColor);

        if (hudThemeGradient.isEnabled()) {
            int gradC = computeHudGradientColor(hudGradientStrength.getValueFloat(), alphaFactor);
            Draw2DProcessor.INSTANCE.drawGradient(mat, baseX, baseY, totalW, pillHeight, radius, gradC, 0x00000000, 0x00000000, gradC);
        }

        DrawBatcher.flushPending();
        if (alphaFactor > 0.15f) {
            Render2D.drawDiagonalSheen(context, baseX, baseY, totalW, pillHeight, radius, 0L, alphaFactor);
        }

        float cursor = baseX;
        float centerY = baseY + pillHeight / 2.0f;

        int tintWithAlpha = ColorUtil.rgba(255, 255, 255, (int) (255 * alphaFactor));

        if (hasLogo) {
            float badgeSize = 22.0f;
            float badgeMargin = (pillHeight - badgeSize) / 2.0f;
            float badgeX = baseX + badgeMargin;
            float badgeY = baseY + badgeMargin;
            float badgeR = badgeSize / 2.0f;

            Draw2DProcessor.INSTANCE.drawRect(mat, badgeX, badgeY, badgeSize, badgeSize, badgeR, ColorUtil.rgba(10, 11, 15, (int) (250 * alphaFactor)));
            Draw2DProcessor.INSTANCE.a(mat, EGG_LOGO, badgeX, badgeY, badgeSize, badgeSize, badgeR, tintWithAlpha);
            Draw2DProcessor.INSTANCE.drawOutline(mat, badgeX, badgeY, badgeSize, badgeSize, badgeR, 0.8f, ColorUtil.rgba(255, 255, 255, (int) (28 * alphaFactor)));

            if (hasBrand || !items.isEmpty()) {
                cursor = badgeX + badgeSize + 12.0f;
                drawDivider(mat, badgeX + badgeSize + 6.0f, baseY, pillHeight, alphaFactor);
            } else {
                cursor = badgeX + badgeSize + badgeMargin;
            }
        } else {
            cursor = baseX + 8.0f;
        }

        if (hasBrand && brandStr != null && !brandStr.isEmpty()) {
            float brandFontY = centerY - Fonts.e.a(13.0f) / 2.0f - 0.5f;
            drawBrandGradient(mat, brandStr, cursor, brandFontY, 13.0f, alphaFactor);
            cursor += Fonts.e.a(brandStr, 13.0f) + 8.0f;

            if (!items.isEmpty()) {
                drawDivider(mat, cursor - 4.0f, baseY, pillHeight, alphaFactor);
            }
        }

        float valFontSize = 10.8f;
        float capFontSize = 7.2f;

        int iconColor = ColorUtil.rgba(255, 255, 255, (int) (255 * alphaFactor));
        int valColor = ColorUtil.rgba(255, 255, 255, (int) (255 * alphaFactor));
        int capColor = ColorUtil.rgba(215, 218, 230, (int) (255 * alphaFactor));

        for (int i = 0; i < items.size(); i++) {
            WatermarkItem item = items.get(i);

            if (item.iconGlyph != null) {
                float glyphSize = 10.5f;
                float glyphY = centerY - Fonts.hud.a(glyphSize) / 2.0f;
                Fonts.hud.a(mat, item.iconGlyph, cursor, glyphY, glyphSize, iconColor);
                cursor += Fonts.hud.a(item.iconGlyph, glyphSize) + 5.5f;
            } else if (item.texture != null) {
                float iconSize = 12.0f;
                float iconY = centerY - iconSize / 2.0f;
                Draw2DProcessor.INSTANCE.a(mat, item.texture, cursor, iconY, iconSize, iconSize, 0.0f, tintWithAlpha);
                cursor += iconSize + 5.5f;
            }

            if (item.subText != null && !item.subText.isEmpty()) {
                float valY = baseY + 4.0f;
                float capY = baseY + 15.0f;

                if (item.rolling != null) {
                    item.rolling.render(mat, cursor, valY, valFontSize, valColor, alphaFactor);
                } else {
                    Fonts.d.a(mat, item.valText, cursor, valY, valFontSize, valColor);
                }
                Fonts.d.a(mat, item.subText, cursor, capY, capFontSize, capColor);

                float colW = Math.max(Fonts.d.a(item.valText, valFontSize), Fonts.b.a(item.subText, capFontSize));
                cursor += colW + 8.5f;
            } else {

                float textH = Fonts.d.a(valFontSize);
                float valY = centerY - textH / 2.0f;
                Fonts.d.a(mat, item.valText, cursor, valY, valFontSize, valColor);

                float colW = Fonts.d.a(item.valText, valFontSize);
                cursor += colW + 8.5f;
            }

            if (i < items.size() - 1) {
                drawDivider(mat, cursor - 4.5f, baseY, pillHeight, alphaFactor);
            }
        }

        DrawBatcher.flushPending();
        if (customScale) {
            context.pose().popMatrix();
        }
    }

    private boolean isCompact() {
        return watermarkStyle.is("Компактная");
    }

    private BooleanSetting pingSetting() {
        return isCompact() ? compactPing : showPing;
    }

    public static void drawHudShadow(Matrix3x2f mat, float x, float y, float w, float h,
                                     float radius, float alpha, float scale) {
        float strength = instance == null ? 0.65f : instance.hudMist.getValueFloat() / 100f;
        if (strength <= 0f || alpha <= 0f || w <= 2f || h <= 2f) return;
        float inset = 0.6f;
        float sx = x + inset;
        float sy = y + inset;
        float sw = Math.max(1f, w - inset * 2f);
        float sh = Math.max(1f, h - inset * 2f);
        float sr = Math.max(0f, Math.min(radius - inset, Math.min(sw, sh) * 0.5f));
        int outerShade = ColorUtil.withAlphaFloat(0xFF01070D, alpha * strength * 0.62f);
        int innerShade = ColorUtil.withAlphaFloat(0xFF01070D, alpha * strength * 0.28f);
        Draw2DProcessor.INSTANCE.drawGlow(mat, sx, sy, sw, sh, sr, outerShade, 14f * scale);
        Draw2DProcessor.INSTANCE.drawGlow(mat, sx, sy, sw, sh, sr, innerShade, 5.5f * scale);
    }

    private void renderCompact(int screenW, int screenH) {
        float alpha = getCombatAlphaFactor("watermark") * getContainerAlphaFactor();
        if (alpha <= 0.01f) return;
        String title = "Egg Visuals";
        String fps = Math.round(animatedFps) + " fps";
        String ping = Math.max(0, Math.round(animatedPing)) + "ms";
        float font = 10.5f;
        float iconSpace = showLogo.isEnabled() ? 17f : 0f;
        float titleW = Fonts.e.a(title, font);
        float fpsW = showFps.isEnabled() ? Math.max(Fonts.d.a("888 fps", font), Fonts.d.a(fps, font)) : 0f;
        float pingW = compactPing.isEnabled() ? Math.max(Fonts.d.a("88ms", font), Fonts.d.a(ping, font)) : 0f;
        float w = 19f + iconSpace + titleW + fpsW + pingW;
        if (fpsW > 0) w += 12f;
        if (pingW > 0) w += 12f;
        float h = 23f;
        float scale = Math.min(hudScale.getValueFloat() * getCombatScaleFactor("watermark"), (screenW - 12f) / w);
        if (scale <= 0) return;
        lastW = w * scale;
        lastH = h * scale;
        float availableX = Math.max(0, screenW - lastW);
        float availableY = Math.max(0, screenH - lastH);
        float x = Math.clamp(compactX.getValueFloat() * availableX, 6f, Math.max(6f, availableX - 8f));
        float y = Math.clamp(compactY.getValueFloat() * availableY, 6f, Math.max(6f, availableY - 6f));
        if (!dragging && islandActive && x < lastIslandX + lastIslandW + 6f && x + lastW > lastIslandX - 6f) {
            y = Math.max(y, islandBottom);
        }
        lastX = x;
        lastY = y;
        Matrix3x2f mat = new Matrix3x2f().translate(x, y).scale(scale);
        float radius = h / 2f;
        Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
        drawHudShadow(mat, 0, 0, w, h, radius, alpha, 1f);
        draw.drawPanelBlur(mat, 0, 0, w, h, radius, alpha);
        int bg = getWatermarkBgColor();
        draw.drawRect(mat, 0, 0, w, h, radius, ColorUtil.withAlpha(bg, Math.round(opacity.getValueFloat() * alpha)));
        draw.drawOutline(mat, 0, 0, w, h, radius, 0.55f, ColorUtil.withAlphaFloat(0x10FFFFFF, alpha));
        float cursor = 9.5f;
        if (showLogo.isEnabled()) {
            int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, 0.16f);
            draw.a(mat, DynamicGuiTextures.getEggMark(), cursor - 1f, 4.5f, 14f, 14f, 0f, ColorUtil.withAlphaFloat(accent, alpha));
            cursor += iconSpace;
        }
        Fonts.e.a(mat, title, cursor, (h - Fonts.e.a(font)) / 2f, font, ColorUtil.withAlphaFloat(0xFFF4F7FA, alpha));
        cursor += titleW;
        if (fpsW > 0) {
            compactMetric(mat, cursor, h, fps, fpsW, font, alpha);
            cursor += fpsW + 12f;
        }
        if (pingW > 0) compactMetric(mat, cursor, h, ping, pingW, font, alpha);
        DrawBatcher.flushPending();
    }

    private static void compactMetric(Matrix3x2f mat, float x, float height, String value, float width, float font, float alpha) {
        float y = (height - Fonts.d.a(font)) / 2f;
        Fonts.d.a(mat, "/", x + (12f - Fonts.d.a("/", font)) / 2f, y, font, ColorUtil.withAlphaFloat(0x82A6B4BF, alpha));
        Fonts.d.a(mat, value, x + 12f + (width - Fonts.d.a(value, font)) / 2f, y, font, ColorUtil.withAlphaFloat(0xFFE0E7ED, alpha));
    }

    private float calculateWatermarkWidth(boolean hasLogo, boolean hasBrand, String brandStr, List<WatermarkItem> items) {
        float curW = 0.0f;
        if (hasLogo) {
            float badgeSize = 22.0f;
            float badgeMargin = (28.0f - badgeSize) / 2.0f;
            if (hasBrand || !items.isEmpty()) {
                curW += badgeMargin + badgeSize + 12.0f;
            } else {
                curW += badgeMargin + badgeSize + badgeMargin;
            }
        } else {
            curW += 8.0f;
        }
        if (hasBrand && brandStr != null && !brandStr.isEmpty()) {
            curW += Fonts.e.a(brandStr, 13.0f) + 8.0f;
        }
        float valFontSize = 10.8f;
        float capFontSize = 7.2f;
        for (int i = 0; i < items.size(); i++) {
            WatermarkItem item = items.get(i);
            if (item.iconGlyph != null) {
                curW += Fonts.hud.a(item.iconGlyph, 10.5f) + 5.5f;
            } else if (item.texture != null) {
                curW += 12.0f + 5.5f;
            }
            float colW = (item.subText != null && !item.subText.isEmpty())
                    ? Math.max(Fonts.d.a(item.valText, valFontSize), Fonts.b.a(item.subText, capFontSize))
                    : Fonts.d.a(item.valText, valFontSize);
            curW += colW + 8.5f;
        }
        return Math.max(curW, 60.0f);
    }

    private void drawDivider(Matrix3x2f mat, float cx, float baseY, float pillH, float alphaFactor) {
        float lineH = 15.0f;
        float lineY = baseY + (pillH - lineH) / 2.0f;
        Draw2DProcessor.INSTANCE.drawRect(mat, cx, lineY, 1.0f, lineH, 0.0f, ColorUtil.rgba(255, 255, 255, (int) (24 * alphaFactor)));
    }

    private void renderDynamicIsland(GuiGraphicsExtractor context, int screenW, float y) {
        float collapsedW = 185.0f;
        float collapsedH = 30.0f;
        float expandedW = 242.0f;
        float expandedH = 70.0f;

        float curW = Mth.lerp(this.islandExpandAnim, collapsedW, expandedW);
        float curH = Mth.lerp(this.islandExpandAnim, collapsedH, expandedH);
        float radius = Mth.lerp(this.islandExpandAnim, curH * 0.5f, 16.0f);

        float baseIslandS = islandScale.getValueFloat();
        float combatS = getCombatScaleFactor("island");
        float islandS = baseIslandS * combatS;
        boolean customIslandScale = Math.abs(islandS - 1.0f) > 0.001f;

        float alphaFactor = getCombatAlphaFactor("island");

        float x = (screenW - curW) / 2.0f;
        float centerX = x + curW / 2.0f;

        this.lastIslandX = (screenW - curW * islandS) / 2.0f;
        this.lastIslandY = y;
        this.lastIslandW = curW * islandS;
        this.lastIslandH = curH * islandS;

        Matrix3x2f mat = null;
        if (customIslandScale) {
            mat = new Matrix3x2f();
            mat.translate(centerX, y);
            mat.scale(islandS, islandS);
            mat.translate(-centerX, -y);

            context.pose().pushMatrix();
            context.pose().translate(centerX, y);
            context.pose().scale(islandS, islandS);
            context.pose().translate(-centerX, -y);
        }

        this.animatedVolume += (this.currentMediaVolume - this.animatedVolume) * 0.15f;

        float op = getOpacityVal();
        int islandBg = dynamicIslandBgColor.get();
        if (isHudBlurEnabled() && islandBg == 0xFF0D0E14) islandBg = 0xFF030B0E;
        int baseIslandBg = ColorUtil.rgba(ColorUtil.red(islandBg), ColorUtil.green(islandBg), ColorUtil.blue(islandBg), (int) (op * 255.0f * alphaFactor));
        Interface.drawHudShadow(mat, x, y, curW, curH, radius, alphaFactor, 1f);
        Draw2DProcessor.INSTANCE.drawPanelBlur(mat, x, y, curW, curH, radius, alphaFactor);
        Draw2DProcessor.INSTANCE.drawRect(mat, x, y, curW, curH, radius, baseIslandBg);

        int accent = (dominantAccentColor & 0xFFFFFF) != 0 ? dominantAccentColor : Theme.getAccent();
        float glowA = (0.20f + 0.08f * (float) Math.sin(System.currentTimeMillis() * 0.002)) * alphaFactor;
        int accentGrad = ColorUtil.withAlphaFloat(ColorUtil.rgba(ColorUtil.red(accent), ColorUtil.green(accent), ColorUtil.blue(accent), (int) (110 * (0.3f + 0.7f * this.islandExpandAnim))), glowA);
        Draw2DProcessor.INSTANCE.drawGradient(mat, x, y, curW, curH, radius, 0x00000000, 0x00000000, 0x00000000, accentGrad);

        float cardOutlineAlpha = this.islandExpandAnim * alphaFactor;
        if (cardOutlineAlpha > 0.02f) {
            Draw2DProcessor.INSTANCE.drawOutline(mat, x, y, curW, curH, radius, 0.9f, ColorUtil.withAlphaFloat(ColorUtil.rgba(255, 255, 255, 28), cardOutlineAlpha));
        }
        DrawBatcher.flushPending();
        if (this.islandExpandAnim > 0.05f && alphaFactor > 0.15f) {
            Render2D.drawDiagonalSheen(context, x, y, curW, curH, radius, 2500L, alphaFactor);
        }

        float collapsedArtSize = 22.0f;
        float expandedArtSize = 46.0f;
        float artSize = Mth.lerp(this.islandExpandAnim, collapsedArtSize, expandedArtSize);
        float artX = Mth.lerp(this.islandExpandAnim, x + 6.0f, x + 10.0f);
        float artY = Mth.lerp(this.islandExpandAnim, y + (curH - artSize) / 2.0f, y + 11.0f);
        float artRadius = Mth.lerp(this.islandExpandAnim, 5.0f, 8.0f);

        this.lastArtX = artX;
        this.lastArtY = artY;
        this.lastArtSize = artSize;

        if (hasCoverArt) {
            Draw2DProcessor.INSTANCE.a(mat, ALBUM_ART_ID, artX, artY, artSize, artSize, artRadius, ColorUtil.withAlphaFloat(0xFFFFFFFF, alphaFactor));
            Draw2DProcessor.INSTANCE.drawOutline(mat, artX, artY, artSize, artSize, artRadius, 0.8f, ColorUtil.withAlphaFloat(ColorUtil.rgba(255, 255, 255, 30), alphaFactor));
        } else {
            Draw2DProcessor.INSTANCE.drawRect(mat, artX, artY, artSize, artSize, artRadius, ColorUtil.withAlphaFloat(ColorUtil.rgba(24, 25, 34, 250), alphaFactor));
            Draw2DProcessor.INSTANCE.drawOutline(mat, artX, artY, artSize, artSize, artRadius, 0.8f, ColorUtil.withAlphaFloat(ColorUtil.rgba(255, 255, 255, 22), alphaFactor));
            Identifier noteIcon = DynamicGuiTextures.getMusicNoteIcon();
            context.blit(RenderPipelines.GUI_TEXTURED, noteIcon, (int) (artX + (artSize - 12.0f) / 2.0f), (int) (artY + (artSize - 12.0f) / 2.0f), 0, 0, 12, 12, 12, 12, ColorUtil.withAlphaFloat(0xFFE0E0E0, alphaFactor));
        }

        if (this.islandExpandAnim > 0.05f) {
            float expA = this.islandExpandAnim * alphaFactor;
            float cx = artX + artSize * 0.5f;
            float cy = artY + artSize * 0.5f;
            float btnR = 11.0f;

            Draw2DProcessor.INSTANCE.drawRect(mat, cx - btnR, cy - btnR, btnR * 2.0f, btnR * 2.0f, btnR, ColorUtil.withAlphaFloat(ColorUtil.rgba(0, 0, 0, 150), expA));
            Draw2DProcessor.INSTANCE.drawOutline(mat, cx - btnR, cy - btnR, btnR * 2.0f, btnR * 2.0f, btnR, 0.8f, ColorUtil.withAlphaFloat(ColorUtil.rgba(255, 255, 255, 60), expA));

            int iconCol = ColorUtil.withAlphaFloat(0xFFFFFFFF, expA);
            if (isMediaPlaying) {

                float pW = 2.4f;
                float pH = 9.0f;
                float gap = 2.6f;
                Draw2DProcessor.INSTANCE.drawRect(mat, cx - pW - gap * 0.5f, cy - pH * 0.5f, pW, pH, 1.0f, iconCol);
                Draw2DProcessor.INSTANCE.drawRect(mat, cx + gap * 0.5f, cy - pH * 0.5f, pW, pH, 1.0f, iconCol);
            } else {

                drawPlayIconVector(mat, cx + 0.6f, cy, 8.5f, iconCol);
            }
        }

        String displayTitle = hasActiveMedia ? currentMediaTitle : "Unknown Track";
        String displayArtist = hasActiveMedia ? currentMediaArtist : "Unknown Artist";

        float collapsedAlpha = (1.0f - this.islandExpandAnim) * alphaFactor;
        if (collapsedAlpha > 0.05f) {
            float sepX = artX + artSize + 6.0f;
            drawDivider(mat, sepX, y, curH, collapsedAlpha);

            float barW = 2.0f;
            float barGap = 1.8f;
            int barCount = 5;
            float totalBarsW = barCount * barW + (barCount - 1) * barGap;
            float barsStartX = x + curW - 10.0f - totalBarsW;
            float barsCenterY = y + curH / 2.0f;

            long now = System.currentTimeMillis();
            float timeSec = (float) (now % 1000000L) / 1000.0f;

            float barLoud = Mth.clamp(0.35f + 0.65f * this.animatedLoudness, 0.25f, 1.0f);
            for (int b = 0; b < barCount; b++) {
                float phase = b * 1.25f;
                float wave = (float) Math.sin(timeSec * 7.5f + phase);
                float bh = 3.0f + 9.5f * (0.5f + 0.5f * wave) * barLoud;
                float bx = barsStartX + b * (barW + barGap);
                float by = barsCenterY - bh / 2.0f;
                int barBaseColor = (hasCoverArt && (dominantAccentColor & 0xFFFFFF) != 0) ? dominantAccentColor : Theme.getAccent();
                int barColor = ColorUtil.lerp(barBaseColor, 0xFFFFFFFF, (float) b / 7.0f);
                Draw2DProcessor.INSTANCE.drawRect(mat, bx, by, barW, bh, 1.0f, ColorUtil.withAlphaFloat(barColor, collapsedAlpha));
            }

            float textStartX = sepX + 7.0f;
            float maxTextW = barsStartX - 6.0f - textStartX;
            float titleY = y + 3.2f;
            float artistY = y + 15.6f;

            drawMarqueeText(mat, displayTitle, textStartX, titleY, 11.5f, ColorUtil.withAlphaFloat(0xFFFFFFFF, collapsedAlpha), maxTextW, true);
            drawMarqueeText(mat, displayArtist, textStartX, artistY, 8.5f, ColorUtil.withAlphaFloat(0xFFE2E4EE, collapsedAlpha), maxTextW, true);
        }

        float expandedAlpha = this.islandExpandAnim * alphaFactor;
        if (expandedAlpha > 0.05f) {

            float closeX = x + curW - 16.0f;
            float closeY = y + 10.0f;
            this.lastCloseX = closeX;
            this.lastCloseY = closeY;
            int closeCol = ColorUtil.withAlphaFloat(0xFF8E8E93, expandedAlpha);
            drawChevronUpVector(mat, closeX + 2.0f, closeY + 2.0f, closeCol);

            float textStartX = artX + artSize + 10.0f;
            float textMaxW = (closeX - 8.0f) - textStartX;
            float titleY = y + 10.5f;
            float artistY = y + 25.5f;

            drawMarqueeText(mat, displayTitle, textStartX, titleY, 11.5f, ColorUtil.withAlphaFloat(0xFFFFFFFF, expandedAlpha), textMaxW, true);
            drawMarqueeText(mat, displayArtist, textStartX, artistY, 9.0f, ColorUtil.withAlphaFloat(0xFF8E8E93, expandedAlpha), textMaxW, true);

            float rowY = y + 47.0f;
            this.lastRowY = rowY;

            long duration = currentDurationMs;
            long position = currentPositionMs;
            float progress = 0.0f;
            String curTimeStr;
            String remTimeStr;

            if (duration > 0L) {
                progress = Mth.clamp((float) position / (float) duration, 0.0f, 1.0f);
                curTimeStr = formatTime(position);
                remTimeStr = formatRemainingTime(position, duration);
            } else {
                curTimeStr = "0:00";
                remTimeStr = "-0:00";
            }

            int timerColor = ColorUtil.withAlphaFloat(Theme.getAccent(), expandedAlpha);
            float curTimeW = Fonts.b.a(curTimeStr, 8.5f);
            Fonts.b.a(mat, curTimeStr, textStartX, rowY + 1.0f, 8.5f, timerColor);

            float rightEdge = x + curW - 12.0f;
            float btnNextX = rightEdge - 8.0f;
            float btnPrevX = btnNextX - 16.0f;
            this.lastBtnPrevX = btnPrevX;
            this.lastBtnNextX = btnNextX;

            float remW = Fonts.b.a(remTimeStr, 8.5f);
            float remX = btnPrevX - 8.0f - remW;
            Fonts.b.a(mat, remTimeStr, remX, rowY + 1.0f, 8.5f, timerColor);

            float waveX = textStartX + curTimeW + 6.0f;
            float waveW = (remX - 6.0f) - waveX;
            float waveCenterY = rowY + 5.0f;
            float bottomY = rowY + 10.5f;
            this.lastWaveX = waveX;
            this.lastWaveW = waveW;

            int themeAccent = Theme.getAccent();
            int playedColor = ColorUtil.withAlphaFloat(themeAccent, expandedAlpha);
            int unplayedColor = ColorUtil.withAlphaFloat(0xFF72727C, expandedAlpha * 0.75f);

            float headX = Mth.clamp(waveX + waveW * progress, waveX, waveX + waveW);

            long nowMs = System.currentTimeMillis();
            if (this.lastWaveUpdateTime == 0L) {
                this.lastWaveUpdateTime = nowMs;
            }
            float dt = Mth.clamp((nowMs - this.lastWaveUpdateTime) / 1000.0f, 0.0f, 0.1f);
            this.lastWaveUpdateTime = nowMs;

            float rawPeak = AudioMeter.isActive() ? AudioMeter.getPeak() : -1.0f;
            float currentLoudness;
            if (isMediaPlaying) {
                float vol = Mth.clamp(this.animatedVolume, 0.05f, 1.0f);
                if (rawPeak >= 0.0f) {
                    float peakScale = Mth.clamp(rawPeak * 2.2f, 0.04f, 1.0f);
                    currentLoudness = peakScale * vol;
                } else {
                    currentLoudness = vol;
                }
            } else {
                currentLoudness = 0.0f;
            }

            if (currentLoudness > this.animatedLoudness) {
                this.animatedLoudness += (currentLoudness - this.animatedLoudness) * Math.min(1.0f, dt * 14.0f);
            } else {
                this.animatedLoudness += (currentLoudness - this.animatedLoudness) * Math.min(1.0f, dt * 4.5f);
            }
            this.animatedLoudness = Mth.clamp(this.animatedLoudness, 0.0f, 1.0f);

            float speed = 1.4f + 4.2f * this.animatedLoudness;
            this.accumulatedWavePhase += dt * speed;
            float waveTime = this.accumulatedWavePhase;

            float beatPulse = (float) (Math.sin(waveTime * 3.2f) * 0.35f + Math.sin(waveTime * 6.4f + 0.8f) * 0.20f + 0.45f);
            float dynamicAmp = Mth.clamp(0.18f + 0.82f * this.animatedLoudness * beatPulse, 0.10f, 1.0f);

            float minWaveH = 3.2f + 1.3f * this.animatedLoudness;
            float maxWaveH = 5.5f + 9.0f * this.animatedLoudness;
            float step = 0.8f;
            float segW = 1.3f;

            float voiceAmp = 0.15f + 0.85f * this.animatedLoudness;
            float jitterStrength = 0.22f * (this.animatedLoudness * this.animatedLoudness);

            for (float sx = waveX; sx < waveX + waveW; sx += step) {
                float u = (sx - waveX) / Math.max(1.0f, waveW);
                float bass = (float) Math.abs(Math.sin(waveTime * 2.2f + u * 8.5f) * 0.60f + Math.sin(waveTime * 1.2f - u * 4.2f) * 0.40f);
                float voice = (float) Math.abs(Math.sin(waveTime * 5.2f + u * 17.5f) * 0.55f + Math.cos(waveTime * 8.0f - u * 27.0f) * 0.35f) * voiceAmp;
                float jitter = (float) Math.abs(Math.sin(waveTime * 12.0f + u * 36.0f) * 0.65f + Math.sin(waveTime * 17.5f - u * 52.0f) * 0.35f) * jitterStrength;
                float envelope = (float) Math.sin(u * Math.PI);
                envelope = 0.45f + 0.55f * (float) Math.sqrt(Math.max(0.0f, envelope));
                float rawVal = (bass * 0.50f + voice * 0.35f + jitter) * envelope;
                float waveFactor = Mth.clamp(rawVal * 1.35f, 0.10f, 1.0f);
                float waveH = minWaveH + (maxWaveH - minWaveH) * waveFactor * dynamicAmp;
                float sy = bottomY - waveH;

                int sliceCol = (sx <= headX) ? playedColor : unplayedColor;
                float segR = (sx <= waveX + step || sx + segW >= waveX + waveW) ? 1.2f : 0.6f;
                Draw2DProcessor.INSTANCE.drawRect(mat, sx, sy, segW, waveH, segR, sliceCol);
            }

            float knobR = 3.6f;
            Draw2DProcessor.INSTANCE.drawRect(mat, headX - knobR, waveCenterY - knobR, knobR * 2.0f, knobR * 2.0f, knobR, ColorUtil.withAlphaFloat(0xFFFFFFFF, expandedAlpha));

            int btnColor = ColorUtil.withAlphaFloat(0xFFB0B0B8, expandedAlpha);
            drawSkipPrevVector(mat, btnPrevX, waveCenterY, btnColor);
            drawSkipNextVector(mat, btnNextX, waveCenterY, btnColor);
        }

        DrawBatcher.flushPending();
        if (customIslandScale) {
            context.pose().popMatrix();
        }
    }

    private void drawMarqueeText(Matrix3x2f mat, String text, float x, float y, float size, int color, float maxW, boolean isBold) {
        if (text == null || text.isEmpty() || maxW <= 0.0f) return;
        float textW = isBold ? Fonts.d.a(text, size) : Fonts.b.a(text, size);
        if (textW <= maxW) {
            if (isBold) {
                Fonts.d.a(mat, text, x, y, size, color);
            } else {
                Fonts.b.a(mat, text, x, y, size, color);
            }
            return;
        }

        float overflow = textW - maxW;
        float speed = 22.0f;
        float scrollDuration = overflow / speed;
        float pauseStart = 1.8f;
        float pauseEnd = 1.4f;
        float totalCycle = pauseStart + scrollDuration + pauseEnd + scrollDuration;

        long cycleMs = Math.max(100L, (long) (totalCycle * 1000L));
        float timeInCycle = (float) (System.currentTimeMillis() % cycleMs) / 1000.0f;
        float offset;
        if (timeInCycle < pauseStart) {
            offset = 0.0f;
        } else if (timeInCycle < pauseStart + scrollDuration) {
            float progress = (timeInCycle - pauseStart) / scrollDuration;
            float eased = 0.5f - 0.5f * (float) Math.cos(progress * Math.PI);
            offset = overflow * eased;
        } else if (timeInCycle < pauseStart + scrollDuration + pauseEnd) {
            offset = overflow;
        } else {
            float progress = (timeInCycle - (pauseStart + scrollDuration + pauseEnd)) / scrollDuration;
            float eased = 0.5f - 0.5f * (float) Math.cos(progress * Math.PI);
            offset = overflow * (1.0f - eased);
        }

        ScissorUtil.a(mat, x, y - 2.0f, maxW, size + 8.0f);
        try {
            if (isBold) {
                Fonts.d.a(mat, text, x - offset, y, size, color);
            } else {
                Fonts.b.a(mat, text, x - offset, y, size, color);
            }
        } finally {
            ScissorUtil.a(mat);
        }
    }

    private void drawPlayIconVector(Matrix3x2f mat, float cx, float cy, float size, int color) {
        float half = size * 0.5f;
        int steps = (int) size;
        float sliceW = size / Math.max(1, steps);
        float startX = cx - half * 0.6f;
        for (int i = 0; i < steps; i++) {
            float t = (steps - 1 - i + 0.6f) / (float) steps;
            float sliceH = Math.max(1.2f, size * t);
            float sx = startX + i * sliceW;
            float sy = cy - sliceH * 0.5f;
            Draw2DProcessor.INSTANCE.drawRect(mat, sx, sy, sliceW + 0.3f, sliceH, 0.4f, color);
        }
    }

    private void drawSkipPrevVector(Matrix3x2f mat, float x, float cy, int color) {
        float barW = 1.4f;
        float h = 8.0f;
        Draw2DProcessor.INSTANCE.drawRect(mat, x, cy - h * 0.5f, barW, h, 0.5f, color);
        drawLeftTriangleVector(mat, x + barW + 1.2f, cy, 3.8f, h, color);
        drawLeftTriangleVector(mat, x + barW + 5.2f, cy, 3.8f, h, color);
    }

    private void drawSkipNextVector(Matrix3x2f mat, float x, float cy, int color) {
        float h = 8.0f;
        drawRightTriangleVector(mat, x, cy, 3.8f, h, color);
        drawRightTriangleVector(mat, x + 4.0f, cy, 3.8f, h, color);
        float barW = 1.4f;
        Draw2DProcessor.INSTANCE.drawRect(mat, x + 8.2f, cy - h * 0.5f, barW, h, 0.5f, color);
    }

    private void drawLeftTriangleVector(Matrix3x2f mat, float x, float cy, float w, float h, int color) {
        int steps = 4;
        float sliceW = w / (float) steps;
        for (int i = 0; i < steps; i++) {
            float t = (i + 0.6f) / (float) steps;
            float sliceH = Math.max(1.2f, h * t);
            float sx = x + i * sliceW;
            float sy = cy - sliceH * 0.5f;
            Draw2DProcessor.INSTANCE.drawRect(mat, sx, sy, sliceW + 0.3f, sliceH, 0.3f, color);
        }
    }

    private void drawRightTriangleVector(Matrix3x2f mat, float x, float cy, float w, float h, int color) {
        int steps = 4;
        float sliceW = w / (float) steps;
        for (int i = 0; i < steps; i++) {
            float t = (steps - 1 - i + 0.6f) / (float) steps;
            float sliceH = Math.max(1.2f, h * t);
            float sx = x + i * sliceW;
            float sy = cy - sliceH * 0.5f;
            Draw2DProcessor.INSTANCE.drawRect(mat, sx, sy, sliceW + 0.3f, sliceH, 0.3f, color);
        }
    }

    private void drawChevronUpVector(Matrix3x2f mat, float cx, float cy, int color) {
        Draw2DProcessor.INSTANCE.drawRect(mat, cx - 3.5f, cy + 1.5f, 1.5f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx - 2.2f, cy + 0.3f, 1.4f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx - 0.9f, cy - 0.9f, 1.4f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx, cy - 1.8f, 1.4f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx + 0.9f, cy - 0.9f, 1.4f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx + 2.2f, cy + 0.3f, 1.4f, 1.3f, 0.3f, color);
        Draw2DProcessor.INSTANCE.drawRect(mat, cx + 3.5f, cy + 1.5f, 1.4f, 1.3f, 0.3f, color);
    }

    private String formatTime(long ms) {
        if (ms <= 0L) return "0:00";
        long totalSec = ms / 1000L;
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        return min + ":" + (sec < 10L ? "0" : "") + sec;
    }

    private String formatRemainingTime(long positionMs, long durationMs) {
        if (durationMs <= 0L) return "-0:00";
        long remMs = Math.max(0L, durationMs - positionMs);
        return "-" + formatTime(remMs);
    }

    private boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void seekWave(double mouseX) {
        if (lastWaveW <= 1.0f) return;
        float pct = Mth.clamp((float) (mouseX - lastWaveX) / lastWaveW, 0.0f, 1.0f);
        if (currentDurationMs > 0L) {
            long targetMs = (long) (currentDurationMs * pct);
            currentPositionMs = targetMs;
            if (OptMedia.init() && OptMedia.INSTANCE != null) {
                try {
                    OptMedia.INSTANCE.SeekToMs(targetMs);
                } catch (Throwable ignored) {}
            }
        }
    }

    private void pollMedia() {
        long now = System.currentTimeMillis();
        if (now - lastMediaPollTime < 400L) return;
        lastMediaPollTime = now;

        MEDIA_EXECUTOR.submit(() -> {
            try {
                if (OptMedia.init() && OptMedia.INSTANCE != null) {
                    try {
                        float v = OptMedia.INSTANCE.GetVolume();
                        if (v >= 0.0f && v <= 1.0f) {
                            currentMediaVolume = v;
                        }
                    } catch (Throwable ignored) {}
                    boolean ok = OptMedia.INSTANCE.GetCurrentMediaInfo(artistStruct);
                    if (ok && artistStruct.getTitle() != null && !artistStruct.getTitle().trim().isEmpty() && artistStruct.isPlaying()) {
                        hasActiveMedia = true;
                        currentMediaTitle = artistStruct.getTitle().trim();
                        currentMediaArtist = artistStruct.getArtist().trim();
                        isMediaPlaying = artistStruct.isPlaying();
                        currentDurationMs = Math.max(0L, artistStruct.durationMs);
                        if (!isSeeking) {
                            currentPositionMs = Math.max(0L, artistStruct.positionMs);
                        }

                        String trackKey = currentMediaTitle + "|" + currentMediaArtist;
                        boolean trackChanged = !trackKey.equals(lastTrackKey);
                        if (trackChanged) {
                            if (!lastTrackKey.isEmpty() && isMediaPlaying) {
                                trackChangeExpandUntil = System.currentTimeMillis() + 3800L;
                            }
                            lastTrackKey = trackKey;
                        }

                        byte[] art = artistStruct.getAlbumArt();
                        if (art != null && art.length > 0) {
                            pendingCoverBytes = art;
                        } else if (trackChanged) {
                            pendingCoverBytes = null;
                            hasCoverArt = false;
                        }

                        try {
                            OptMedia.INSTANCE.FreeMediaInfo(artistStruct);
                            artistStruct.albumArtPng = null;
                            artistStruct.albumArtSize = 0;
                        } catch (Throwable ignored) {}
                        return;
                    }
                }
            } catch (Throwable ignored) {}

            MediaTracker mt = MediaTracker.getInstance();
            if (mt != null && mt.isPlaying()) {
                hasActiveMedia = true;
                currentMediaTitle = mt.getTrackTitle();
                currentMediaArtist = mt.getTrackArtist();
                isMediaPlaying = true;
                currentDurationMs = Math.max(0L, mt.getTrackDurationSec() * 1000L);
                if (!isSeeking) {
                    currentPositionMs = Math.max(0L, mt.getTrackElapsedMs());
                }
            } else {
                hasActiveMedia = false;
                isMediaPlaying = false;
                currentMediaTitle = "";
                currentMediaArtist = "";
                currentDurationMs = 0L;
                currentPositionMs = 0L;
                hasCoverArt = false;
                pendingCoverBytes = null;
            }
        });
    }

    private void updateCoverTexture() {
        if (pendingCoverBytes != null) {
            byte[] bytes = pendingCoverBytes;
            pendingCoverBytes = null;
            int hash = Arrays.hashCode(bytes);
            if (hash == currentCoverHash && hasCoverArt) return;

            try {
                NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes));
                if (img != null) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getTextureManager() != null) {
                        TextureManager tm = mc.getTextureManager();
                        if (coverTexture != null) {
                            tm.release(ALBUM_ART_ID);
                            coverTexture.close();
                        }

                        dominantAccentColor = extractVibrantAccent(img);

                        coverTexture = new DynamicTexture(() -> "album_art", img);
                        coverTexture.upload();
                        tm.register(ALBUM_ART_ID, coverTexture);
                        currentCoverHash = hash;
                        hasCoverArt = true;
                    }
                }
            } catch (Throwable ignored) {
                hasCoverArt = false;
            }
        }
    }

    public static int extractVibrantAccent(com.mojang.blaze3d.platform.NativeImage img) {
        if (img == null) return 0xFF3888FF;

        int width = img.getWidth();
        int height = img.getHeight();
        int stepX = Math.max(1, width / 24);
        int stepY = Math.max(1, height / 24);

        int binCount = 18;
        float[] binScores = new float[binCount];
        long[] binR = new long[binCount];
        long[] binG = new long[binCount];
        long[] binB = new long[binCount];
        int[] binSamples = new int[binCount];

        float maxScore = 0.0f;
        int bestBin = -1;

        long fallbackR = 0, fallbackG = 0, fallbackB = 0;
        int fallbackSamples = 0;

        for (int py = 0; py < height; py += stepY) {
            for (int px = 0; px < width; px += stepX) {
                int argb = img.getPixel(px, py);
                int a = (argb >> 24) & 0xFF;
                if (a < 128) continue;

                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;

                float rf = r / 255.0f;
                float gf = g / 255.0f;
                float bf = b / 255.0f;

                float max = Math.max(rf, Math.max(gf, bf));
                float min = Math.min(rf, Math.min(gf, bf));
                float delta = max - min;

                float v = max;
                float s = (max > 1.0e-4f) ? (delta / max) : 0.0f;

                if (v < 0.16f || (v > 0.94f && s < 0.16f)) continue;

                fallbackR += r;
                fallbackG += g;
                fallbackB += b;
                fallbackSamples++;

                if (s < 0.22f) continue;

                float h = 0.0f;
                if (delta > 1.0e-4f) {
                    if (max == rf) {
                        h = ((gf - bf) / delta) % 6.0f;
                    } else if (max == gf) {
                        h = ((bf - rf) / delta) + 2.0f;
                    } else {
                        h = ((rf - gf) / delta) + 4.0f;
                    }
                    h /= 6.0f;
                    if (h < 0.0f) h += 1.0f;
                }

                int bin = Math.min(binCount - 1, (int) (h * binCount));

                float weight = 1.0f;
                float deg = h * 360.0f;
                if (deg >= 14.0f && deg <= 44.0f && s < 0.58f) {
                    weight = 0.12f;
                }

                float score = (s * s) * (float) Math.sqrt(v) * weight;
                binScores[bin] += score;
                binR[bin] += r;
                binG[bin] += g;
                binB[bin] += b;
                binSamples[bin]++;

                if (binScores[bin] > maxScore) {
                    maxScore = binScores[bin];
                    bestBin = bin;
                }
            }
        }

        int rawR, rawG, rawB;
        if (bestBin != -1 && binSamples[bestBin] > 0) {
            rawR = (int) (binR[bestBin] / binSamples[bestBin]);
            rawG = (int) (binG[bestBin] / binSamples[bestBin]);
            rawB = (int) (binB[bestBin] / binSamples[bestBin]);
        } else if (fallbackSamples > 0) {
            rawR = (int) (fallbackR / fallbackSamples);
            rawG = (int) (fallbackG / fallbackSamples);
            rawB = (int) (fallbackB / fallbackSamples);
        } else {
            return 0xFF3888FF;
        }

        return enhanceAccentVibrancy(rawR, rawG, rawB);
    }

    public static int enhanceAccentVibrancy(int r, int g, int b) {
        float rf = r / 255.0f;
        float gf = g / 255.0f;
        float bf = b / 255.0f;

        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;

        float v = max;
        float s = (max > 1.0e-4f) ? (delta / max) : 0.0f;
        float h = 0.0f;
        if (delta > 1.0e-4f) {
            if (max == rf) {
                h = ((gf - bf) / delta) % 6.0f;
            } else if (max == gf) {
                h = ((bf - rf) / delta) + 2.0f;
            } else {
                h = ((rf - gf) / delta) + 4.0f;
            }
            h /= 6.0f;
            if (h < 0.0f) h += 1.0f;
        }

        if (s < 0.12f) {
            return 0xFF00E5FF;
        }

        float boostS = Math.max(s * 1.55f, 0.82f);
        boostS = Math.min(boostS, 1.0f);

        float boostV = Math.max(v * 1.15f, 0.92f);
        boostV = Math.min(boostV, 1.0f);

        int hr = (int) (h * 6.0f);
        float f = h * 6.0f - hr;
        float p = boostV * (1.0f - boostS);
        float q = boostV * (1.0f - f * boostS);
        float t = boostV * (1.0f - (1.0f - f) * boostS);

        float outR = 0, outG = 0, outB = 0;
        switch (hr % 6) {
            case 0 -> { outR = boostV; outG = t; outB = p; }
            case 1 -> { outR = q; outG = boostV; outB = p; }
            case 2 -> { outR = p; outG = boostV; outB = t; }
            case 3 -> { outR = p; outG = q; outB = boostV; }
            case 4 -> { outR = t; outG = p; outB = boostV; }
            case 5 -> { outR = boostV; outG = p; outB = q; }
        }

        int finalR = net.minecraft.util.Mth.clamp((int) (outR * 255.0f), 0, 255);
        int finalG = net.minecraft.util.Mth.clamp((int) (outG * 255.0f), 0, 255);
        int finalB = net.minecraft.util.Mth.clamp((int) (outB * 255.0f), 0, 255);

        return 0xFF000000 | (finalR << 16) | (finalG << 8) | finalB;
    }

    private void drawBrandGradient(Matrix3x2f mat, String text, float x, float y, float size, float alphaFactor) {
        int col1 = brandThemeGradient.isEnabled() ? ColorUtil.interpolate(0xFFFFFFFF, Theme.getGradient1(), 0.35f) : titleColor1.get();
        int col2 = brandThemeGradient.isEnabled() ? ColorUtil.interpolate(0xFFFFFFFF, Theme.getGradient2(), 0.55f) : titleColor2.get();
        float time = (float) (System.currentTimeMillis() % 4000L) / 4000.0f;
        float curX = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            if (" ".equals(ch)) {
                curX += Fonts.e.a(" ", size);
                continue;
            }
            float progress = text.length() > 1 ? (float) i / (float) (text.length() - 1) : 0.0f;
            float wave = 0.5f + 0.5f * (float) Math.sin((progress * 2.2f) - (time * Math.PI * 2.0));
            int color = ColorUtil.interpolate(col1, col2, wave);
            int a = (int) (255 * alphaFactor);
            int rgb = color & 0x00FFFFFF;
            Fonts.e.a(mat, ch, curX, y, size, (a << 24) | rgb);
            curX += Fonts.e.a(ch, size);
        }
    }

    private List<WatermarkItem> collectItems(Minecraft mc) {
        List<WatermarkItem> list = new ArrayList<>();

        if (showNick.isEnabled()) {
            String username = (mc.player != null && mc.player.getName() != null)
                    ? mc.player.getName().getString()
                    : (mc.getUser() != null ? mc.getUser().getName() : "User");
            list.add(new WatermarkItem(username, "USER", null, "\uf007", null));
        }

        if (showServer.isEnabled()) {
            String serverName;
            Identifier serverIco = null;
            if (mc.isLocalServer()) {
                serverName = "Local";
            } else if (mc.getCurrentServer() != null) {
                String address = mc.getCurrentServer().ip.toLowerCase(Locale.ROOT);
                if (address.contains("funtime")) {
                    serverName = "FunTime";
                    serverIco = FUNTIME_ICON;
                } else if (address.contains("reallyworld")) {
                    serverName = "ReallyWorld";
                    serverIco = REALLYWORLD_ICON;
                } else if (address.contains("spacetime")) {
                    serverName = "SpaceTime";
                    serverIco = SPACETIME_ICON;
                } else {
                    serverName = mc.getCurrentServer().ip;
                }
            } else {
                serverName = "Local";
            }
            if (serverIco != null) {
                list.add(new WatermarkItem(serverName, null, serverIco, null, null));
            } else {
                list.add(new WatermarkItem(serverName, null, null, "\uf0ac", null));
            }
        }

        if (showFps.isEnabled()) {
            int fps = Math.round(animatedFps);
            list.add(new WatermarkItem(String.valueOf(fps), "FPS", null, "\uf624", fpsRolling));
        }

        if (showTps.isEnabled()) {
            float tpsVal = 20.0f;
            if (mc.level != null && mc.level.tickRateManager() != null) {
                tpsVal = mc.level.tickRateManager().tickrate();
            }
            int tpsInt = Math.round(tpsVal);
            list.add(new WatermarkItem(String.valueOf(tpsInt), "TPS", null, "\uf57d", tpsRolling));
        }

        if (showPing.isEnabled()) {
            int ping = Math.round(animatedPing);
            pingRolling.update(ping);
            list.add(new WatermarkItem(String.valueOf(ping), "PING", null, "\uf1eb", pingRolling));
        }

        if (showTime.isEnabled()) {
            String timeStr = LocalTime.now().format(TIME_FORMATTER);
            list.add(new WatermarkItem(timeStr, "TIME", null, "\uf017", null));
        }

        if (showCoords.isEnabled() && mc.player != null) {
            int px = (int) Math.floor(mc.player.getX());
            int py = (int) Math.floor(mc.player.getY());
            int pz = (int) Math.floor(mc.player.getZ());
            list.add(new WatermarkItem(px + " " + py + " " + pz, "XYZ", null, "\uf68f", null));
        }

        if (showSpeed.isEnabled()) {
            speedRolling.update(animatedSpeedBps, 1);
            list.add(new WatermarkItem(String.format(Locale.ROOT, "%.1f", animatedSpeedBps), "BPS", null, "\uf70c", speedRolling));
        }

        return list;
    }

    public void renderChatOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        var bounds = new HudSnapHelper.HudElementBounds("interface", lastX, lastY, lastW, lastH);
        int scalePercent = Math.round(hudScale.getValueFloat() * 100.0f);
        if (dragging) {
            onChatMouseDragged(mouseX, mouseY, 0);
            HudSnapHelper.renderDragOverlay(bounds, currentSnap, screenW, screenH, scalePercent);
        } else {
            HudSnapHelper.renderHoverOverlay(bounds, screenW, screenH, mouseX, mouseY, scalePercent);
        }

        if (showDynamicIsland.isEnabled() && hasActiveMedia && !islandExpanded) {
            var island = new HudSnapHelper.HudElementBounds("island", lastIslandX, lastIslandY, lastIslandW, lastIslandH);
            HudSnapHelper.renderHoverOverlay(island, screenW, screenH, mouseX, mouseY,
                    Math.round(islandScale.getValueFloat() * 100.0f));
        }

        if (isSeeking) {
            long window = Minecraft.getInstance().getWindow().handle();
            if (InputAccess.isMouseDown(InputConstants.MOUSE_BUTTON_LEFT)) {
                float curW = Mth.lerp(this.islandExpandAnim, 185.0f, 242.0f);
                float x = (screenW - curW) / 2.0f;
                float centerX = x + curW / 2.0f;
                float baseIslandS = islandScale.getValueFloat();
                float combatS = getCombatScaleFactor("island");
                float islandS = baseIslandS * combatS;
                float localMX = mouseX;
                if (Math.abs(islandS - 1.0f) > 0.001f && islandS > 0.01f) {
                    localMX = centerX + (localMX - centerX) / islandS;
                }
                seekWave(localMX);
            } else {
                isSeeking = false;
            }
        }

        if (contextMenu.isOpen()) {
            contextMenu.setScale(hudScale.getValueFloat());
            contextMenu.render(context, mouseX, mouseY);
        }

        DrawBatcher.flushPending();
    }

    public void onCombatHit() {
        lastCombatTime = System.currentTimeMillis();
    }

    public boolean isInCombat() {
        if (!combatMode.isEnabled()) return false;
        long timeoutMs = (long) (combatTimeout.getValueFloat() * 1000.0f);
        return (System.currentTimeMillis() - lastCombatTime) < timeoutMs;
    }

    public boolean isElementAffected(String element) {
        if (!combatMode.isEnabled()) return false;
        String targets = combatElements.get();
        if ("Все".equalsIgnoreCase(targets)) return true;
        if ("Только ватермарка".equalsIgnoreCase(targets)) return "watermark".equalsIgnoreCase(element);
        if ("Ватермарка + Поушены".equalsIgnoreCase(targets)) return "watermark".equalsIgnoreCase(element) || "potions".equalsIgnoreCase(element);
        if ("Ватермарка + Остров".equalsIgnoreCase(targets)) return "watermark".equalsIgnoreCase(element) || "island".equalsIgnoreCase(element);
        return true;
    }

    public float getCombatAlphaFactor(String element) {
        if (!isElementAffected(element)) return 1.0f;
        String action = combatAction.get();
        boolean changeOpacity = "Прозрачность".equalsIgnoreCase(action) || "Оба".equalsIgnoreCase(action);
        if (!changeOpacity) return 1.0f;
        float combatT = combatAnim.getValue();
        if (combatT <= 0.001f) return 1.0f;
        float opacityReduction = combatOpacity.getValueFloat() / 100.0f;
        float targetAlpha = Math.max(0.05f, 1.0f - opacityReduction);
        return net.minecraft.util.Mth.lerp(combatT, 1.0f, targetAlpha);
    }

    public float getCombatScaleFactor(String element) {
        if (!isElementAffected(element)) return 1.0f;
        String action = combatAction.get();
        boolean changeScale = "Размер".equalsIgnoreCase(action) || "Масштаб".equalsIgnoreCase(action) || "Оба".equalsIgnoreCase(action);
        if (!changeScale) return 1.0f;
        float combatT = combatAnim.getValue();
        if (combatT <= 0.001f) return 1.0f;
        float targetScale = combatScale.getValueFloat();
        return net.minecraft.util.Mth.lerp(combatT, 1.0f, targetScale);
    }

    public float getCombatAlphaFactor() {
        return getCombatAlphaFactor("watermark");
    }

    public float getCombatScaleFactor() {
        return getCombatScaleFactor("watermark");
    }

    public int getWatermarkBgColor() {
        int color = watermarkBgColor.get();
        return isHudBlurEnabled() && (color & 0xFFFFFF) == 0x14151E ? 0xFF030B0E : color;
    }

    public float getRounding() {
        return rounding.getValueFloat();
    }

    public boolean isHudThemeGradient() {
        return hudThemeGradient.isEnabled();
    }

    public boolean hasActiveMedia() {
        return this.hasActiveMedia;
    }

    public boolean hasCoverArt() {
        return this.hasCoverArt;
    }

    public int getDominantAccentColor() {
        return (this.dominantAccentColor & 0xFFFFFF) != 0 ? this.dominantAccentColor : 0xFF4A7CC4;
    }

    public void ensureMediaUpdated() {
        pollMedia();
        updateCoverTexture();
    }

    public boolean isMediaPlaying() {
        return this.isMediaPlaying;
    }

    public String getCurrentMediaTitle() {
        return this.currentMediaTitle;
    }

    public String getCurrentMediaArtist() {
        return this.currentMediaArtist;
    }

    public long getCurrentPositionMs() {
        return this.currentPositionMs;
    }

    public float getHudGradientStrength() {
        return hudGradientStrength.getValueFloat();
    }

    public int getHudGradientColor() {
        return hudGradientColor.get();
    }

    public int computeHudGradientColor(float strengthPercent, float alphaMultiplier) {
        float str = strengthPercent / 100.0f;
        int col = hudGradientColor.get();
        float pickerAlpha = ((col >> 24) & 0xFF) / 255.0f;
        if (pickerAlpha <= 0.0f) pickerAlpha = 1.0f;
        int a = (int) (str * 45.0f * pickerAlpha * alphaMultiplier);
        return ColorUtil.withAlpha(col, a);
    }

    public float getOpacityVal() {
        return opacity.getValueFloat() / 255.0f;
    }

    public static boolean isHudBlurEnabled() {
        return instance != null && instance.isEnabled() && instance.hudBlur.isEnabled();
    }

    public static float getHudBlurStrength() {
        return instance != null ? instance.hudBlurStrength.getValueFloat() : 14.0f;
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isEnabled()) return false;

        if (showDynamicIsland.isEnabled() && hasActiveMedia) {
            if (mouseX >= lastIslandX - 4.0f && mouseX <= lastIslandX + lastIslandW + 4.0f
                    && mouseY >= lastIslandY - 4.0f && mouseY <= lastIslandY + lastIslandH + 4.0f) {
                double cur = islandScale.getValue();
                double next = Math.clamp(cur + (amount > 0 ? 0.05 : -0.05), 0.5, 1.5);
                next = Math.round(next * 100.0) / 100.0;
                islandScale.setValue(next);
                ConfigManager.save();
                return true;
            }
        }

        if (mouseX >= lastX - 4.0f && mouseX <= lastX + lastW + 4.0f
                && mouseY >= lastY - 4.0f && mouseY <= lastY + lastH + 4.0f) {
            double cur = hudScale.getValue();
            double next = Math.clamp(cur + (amount > 0 ? 0.05 : -0.05), 0.5, 1.5);
            next = Math.round(next * 100.0) / 100.0;
            hudScale.setValue(next);
            ConfigManager.save();
            return true;
        }

        return false;
    }

    public boolean onChatMouseClicked(double mouseX, double mouseY, int button) {
        if (!isEnabled()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        if (showDynamicIsland.isEnabled() && hasActiveMedia && button == 0) {
            float collapsedW = 185.0f;
            float expandedW = 242.0f;
            float curW = Mth.lerp(this.islandExpandAnim, collapsedW, expandedW);
            float curH = Mth.lerp(this.islandExpandAnim, 30.0f, 70.0f);
            float x = (screenW - curW) / 2.0f;
            float y = this.lastIslandY;
            float centerX = x + curW / 2.0f;

            float baseIslandS = islandScale.getValueFloat();
            float combatS = getCombatScaleFactor("island");
            float islandS = baseIslandS * combatS;
            boolean customIslandScale = Math.abs(islandS - 1.0f) > 0.001f;

            float localMX = (float) mouseX;
            float localMY = (float) mouseY;
            if (customIslandScale && islandS > 0.01f) {
                localMX = centerX + (localMX - centerX) / islandS;
                localMY = y + (localMY - y) / islandS;
            }

            if (!islandExpanded) {
                if (localMX >= x && localMX <= x + curW && localMY >= y && localMY <= y + curH) {
                    islandExpanded = true;
                    return true;
                }
            } else {

                if (localMX >= lastArtX - 2.0f && localMX <= lastArtX + lastArtSize + 2.0f
                        && localMY >= lastArtY - 2.0f && localMY <= lastArtY + lastArtSize + 2.0f) {
                    if (OptMedia.init() && OptMedia.INSTANCE != null) {
                        try {
                            OptMedia.INSTANCE.TogglePlayPause();
                        } catch (Throwable ignored) {}
                    }
                    return true;
                }

                if (localMX >= lastCloseX - 8.0f && localMX <= x + curW + 4.0f
                        && localMY >= y && localMY <= y + 24.0f) {
                    islandExpanded = false;
                    trackChangeExpandUntil = 0L;
                    return true;
                }

                if (lastBtnNextX > 0.0f && localMX >= lastBtnNextX - 4.0f && localMX <= lastBtnNextX + 16.0f
                        && localMY >= lastRowY - 6.0f && localMY <= lastRowY + 18.0f) {
                    if (OptMedia.init() && OptMedia.INSTANCE != null) {
                        try {
                            OptMedia.INSTANCE.SkipNext();
                        } catch (Throwable ignored) {}
                    }
                    return true;
                }

                if (lastBtnPrevX > 0.0f && localMX >= lastBtnPrevX - 6.0f && localMX <= lastBtnPrevX + 10.0f
                        && localMY >= lastRowY - 6.0f && localMY <= lastRowY + 18.0f) {
                    if (OptMedia.init() && OptMedia.INSTANCE != null) {
                        try {
                            OptMedia.INSTANCE.SkipPrevious();
                        } catch (Throwable ignored) {}
                    }
                    return true;
                }

                if (lastWaveX > 0.0f && localMX >= lastWaveX - 4.0f && localMX <= lastWaveX + lastWaveW + 4.0f
                        && localMY >= lastRowY - 6.0f && localMY <= lastRowY + 18.0f) {
                    isSeeking = true;
                    seekWave(localMX);
                    return true;
                }

                if (localMX >= x && localMX <= x + curW && localMY >= y && localMY <= y + curH) {
                    return true;
                }
            }
        }

        if (contextMenu.isOpen()) {
            contextMenu.setScale(hudScale.getValueFloat());
            if (contextMenu.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }

        boolean inside = mouseX >= lastX - 2.0f && mouseX <= lastX + lastW + 2.0f && mouseY >= lastY - 2.0f && mouseY <= lastY + lastH + 2.0f;
        if (inside) {
            if (button == 1) {
                contextMenu.openSmart("interface", lastX, lastY, lastW, lastH, (float) mouseX, (float) mouseY, hudScale.getValueFloat());
                return true;
            } else if (button == 0) {
                dragging = true;
                dragOffsetX = (float) mouseX - lastX;
                dragOffsetY = (float) mouseY - lastY;
                return true;
            }
        }

        return false;
    }

    public boolean onChatMouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (isSeeking) {
                isSeeking = false;
                return true;
            }
            if (dragging) {
                dragging = false;
                currentSnap = null;
                ConfigManager.save();
                return true;
            }
        }
        return false;
    }

    public boolean onChatMouseDragged(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return false;
            int screenW = mc.getWindow().getGuiScaledWidth();
            int screenH = mc.getWindow().getGuiScaledHeight();

            float proposedX = (float) mouseX - dragOffsetX;
            float proposedY = (float) mouseY - dragOffsetY;

            HudSnapHelper.SnapResult snap = HudSnapHelper.calculateSnap("interface", proposedX, proposedY, lastW, lastH, screenW, screenH);
            this.currentSnap = snap;

            float maxAvailX = Math.max(1.0f, screenW - lastW);
            float maxAvailY = Math.max(1.0f, screenH - lastH);

            (isCompact() ? compactX : posX).setValue(Math.clamp(snap.snappedX / maxAvailX, 0.0, 1.0));
            (isCompact() ? compactY : posY).setValue(Math.clamp(snap.snappedY / maxAvailY, 0.0, 1.0));
            return true;
        }
        return false;
    }

    public static class RollingNumber extends egg.client.util.RollingNumber {
        public RollingNumber() {
            super();
        }

        public RollingNumber(long durationMs) {
            super(durationMs);
        }
    }

    public boolean isTestMusic() {
        return false;
    }

    public boolean isIslandActive() {
        return isEnabled() && showDynamicIsland.isEnabled() && islandActive;
    }

    public float getLastIslandX() {
        return lastIslandX;
    }

    public float getLastIslandY() {
        return lastIslandY;
    }

    public float getLastIslandW() {
        return lastIslandW;
    }

    public float getLastIslandH() {
        return lastIslandH;
    }

    public float getIslandBottom() {
        return islandBottom;
    }

    public float belowIsland(float elemX, float elemY, float elemW) {
        float resY = elemY;
        if (isIslandActive()) {
            float ix = this.lastIslandX;
            float iw = this.lastIslandW;
            float ib = this.islandBottom;
            boolean islandOverlap = (elemX < ix + iw + 6.0f) && (elemX + elemW > ix - 6.0f);
            if (islandOverlap && resY < ib) {
                resY = ib;
            }
        }
        return resY;
    }

    public float getAdjustedY(float elemX, float elemY, float elemW, float elemH) {
        float resY = belowIsland(elemX,elemY,elemW);
        if (isEnabled() && this.lastW > 10.0f && this.lastH > 10.0f) {
            float wx = this.lastX;
            float ww = this.lastW;
            float wb = this.lastY + this.lastH + 6.0f;
            boolean wmOverlap = (elemX < wx + ww + 6.0f) && (elemX + elemW > wx - 6.0f);
            if (wmOverlap && resY < wb && elemY < wb) {
                resY = Math.max(resY, wb);
            }
        }
        return resY;
    }

    private static class WatermarkItem {
        final String valText;
        final String subText;
        final Identifier texture;
        final String iconGlyph;
        final RollingNumber rolling;

        WatermarkItem(String valText, String subText, Identifier texture, String iconGlyph, RollingNumber rolling) {
            this.valText = valText;
            this.subText = subText;
            this.texture = texture;
            this.iconGlyph = iconGlyph;
            this.rolling = rolling;
        }
    }
}
