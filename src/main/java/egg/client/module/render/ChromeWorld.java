package egg.client.module.render;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BindSetting;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ButtonSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.module.setting.StringSetting;
import egg.client.render.DynamicGuiTextures;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.ui.screen.VrBrowserInputScreen;
import egg.client.ui.theme.Theme;
import egg.client.util.ChromeWindowCapture;
import egg.client.util.ColorUtil;
import egg.client.util.GuiSoundManager;
import egg.client.util.InputAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.sdl.SDLMouse;

import java.io.File;

/**
 * Meta Quest Horizon OS style spatial multi-window VR workspace in world space:
 * mirrors up to 2 desktop windows (Browser/YouTube + Discord/Telegram/Spotify) with
 * dynamic 4-zone Ambilight glow, floating glass Quest dock icons (Back, Refresh,
 * Keyboard, Switch Window, Launch), and full empty-hand control.
 */
public class ChromeWorld extends Module {
    private static final Identifier SCREEN_TEX_0 = Identifier.fromNamespaceAndPath("egg", "dynamic/chrome_world_screen_0");
    private static final Identifier SCREEN_TEX_1 = Identifier.fromNamespaceAndPath("egg", "dynamic/chrome_world_screen_1");
    private static final Identifier AMBI_BLOOM_TEX = Identifier.fromNamespaceAndPath("egg", "textures/target/bloom.png");
    private static final int CURVE_SEGMENTS = 14;
    private static final float CURVE_ARC_RAD = 0.35f;

    private final ModeSetting anchorMode = new ModeSetting(
            "Привязка", "В мире",
            "Закрепить плашку в точке мира или следовать за игроком",
            "В мире", "За игроком"
    );
    private final SliderSetting size = new SliderSetting("Размер экрана", 2.00, 0.80, 4.20, 0.05, "Ширина главного VR-экрана в блоках");
    private final SliderSetting distance = new SliderSetting("Дистанция", 2.40, 1.20, 5.50, 0.10, "Начальная дистанция перед игроком");
    private final SliderSetting opacity = new SliderSetting("Прозрачность", 0.98, 0.35, 1.00, 0.01, "Прозрачность VR-экранов");
    private final SliderSetting fps = new SliderSetting("FPS трансляции", 25.0, 5.0, 30.0, 1.0, "Частота захвата окон");
    private final BooleanSetting curved = new BooleanSetting("Изогнутый экран", true, "Лёгкий изгиб экрана вокруг игрока как в Meta Quest");
    private final BooleanSetting facePlayer = new BooleanSetting("Поворот к игроку", true, "Плавно поворачивать экраны лицом к камере");
    private final BooleanSetting throughWalls = new BooleanSetting("Сквозь блоки", false, "Отображать VR-экраны поверх блоков");
    private final BooleanSetting scrollEmptyHand = new BooleanSetting("Скролл пустой рукой", true, "Колёсико мыши крутит страницу или меняет дистанцию при перетаскивании");
    private final BooleanSetting ambilight = new BooleanSetting("Ambilight-подсветка", true, "Мягкое фоновое свечение за экраном в цвет видео и сайта");
    private final SliderSetting ambilightIntensity = new SliderSetting("Яркость Ambilight", 0.85, 0.15, 1.50, 0.05, "Интенсивность свечения за экраном");
    private final BooleanSetting secondScreen = new BooleanSetting("Второе окно", false, "Добавить 2-й VR-экран сбоку (Discord / Telegram / Spotify / Браузер)");
    private final SliderSetting secondSize = new SliderSetting("Размер 2-го окна", 1.45, 0.70, 3.20, 0.05, "Ширина второго VR-экрана в блоках");
    private final BindSetting dragKey = new BindSetting("Кнопка перетаскивания", InputConstants.KEY_G, () -> {}, "Зажмите для перемещения экрана взглядом (или СКМ)");
    private final BindSetting typeKey = new BindSetting("Кнопка ввода текста", InputConstants.KEY_Y, this::openTypingOverlayForFocus, "Открывает режим ввода с клавиатуры в выбранный VR-экран");
    private final StringSetting startUrl = new StringSetting("Стартовый URL", "https://www.youtube.com", "Какой сайт открывать при запуске VR-браузера");
    private final ButtonSetting launchVrBtn = new ButtonSetting("Запустить VR-Браузер (YouTube фикс)", "Открывает отдельное окно браузера без серого экрана в видео", this::launchVrBrowserWithVideoFix);
    private final ButtonSetting recenterBtn = new ButtonSetting("Вернуть перед собой", "Перемещает VR-экраны прямо перед взглядом", this::recenterInFront);

    private final VrScreen[] screens = new VrScreen[]{
            new VrScreen(0, SCREEN_TEX_0, false),
            new VrScreen(1, SCREEN_TEX_1, true)
    };

    private ByteBufferBuilder allocator;
    private long lastFrameNanos = 0L;
    private int focusedScreenIndex = 0;
    private int typingScreenIndex = 0;

    public ChromeWorld() {
        super("ChromeWorld", "VR-рабочее пространство в мире: мульти-экран, Ambilight и Meta Quest док", Category.ESP);
        this.ambilightIntensity.setVisible(this.ambilight::isEnabled);
        this.secondSize.setVisible(this.secondScreen::isEnabled);
        addSettings(
                this.anchorMode,
                this.size,
                this.distance,
                this.opacity,
                this.fps,
                this.curved,
                this.facePlayer,
                this.throughWalls,
                this.scrollEmptyHand,
                this.ambilight,
                this.ambilightIntensity,
                this.secondScreen,
                this.secondSize,
                this.dragKey,
                this.typeKey,
                this.startUrl,
                this.launchVrBtn,
                this.recenterBtn
        );
    }

    @Override
    public void onEnable() {
        super.onEnable();
        lastFrameNanos = 0L;
        focusedScreenIndex = 0;
        typingScreenIndex = 0;
        int targetFps = (int) Math.round(fps.getValueFloat());
        for (VrScreen s : screens) {
            s.resetState();
        }
        recenterInFront();
        screens[0].capture.setTargetFps(targetFps);
        screens[0].startCapture();
        if (secondScreen.isEnabled()) {
            screens[1].capture.setTargetFps(targetFps);
            screens[1].startCapture();
        }
    }

    @Override
    public void onDisable() {
        super.onDisable();
        for (VrScreen s : screens) {
            if (s.browserLeftHeld) {
                s.capture.sendMouseButton(s.hoverU, s.hoverV, 0, false);
                s.browserLeftHeld = false;
            }
            s.stopCapture();
            s.resetState();
            s.releaseTexture();
        }
        lastFrameNanos = 0L;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    public void openTypingOverlayForFocus() {
        openTypingOverlay(focusedScreenIndex);
    }

    public void openTypingOverlay(int screenIdx) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc == null) return;
        this.typingScreenIndex = Math.clamp(screenIdx, 0, screens.length - 1);
        mc.execute(() -> {
            if (isEnabled() && mc.gui.screen() == null) {
                mc.gui.setScreen(new VrBrowserInputScreen(this));
            }
        });
    }

    public String getTypingTargetLabel() {
        VrScreen s = screens[Math.clamp(typingScreenIndex, 0, screens.length - 1)];
        String title = s.capture.getActiveTitle();
        if (title != null && title.length() > 28) {
            title = title.substring(0, 25) + "...";
        }
        String base = "Окно " + (s.index + 1);
        return (title == null || title.isEmpty()) ? base : (base + " (" + title + ")");
    }

    public void sendBrowserChar(char ch) {
        screens[Math.clamp(typingScreenIndex, 0, screens.length - 1)].capture.sendChar(ch);
    }

    public void sendBrowserVirtualKey(int vk, boolean down) {
        screens[Math.clamp(typingScreenIndex, 0, screens.length - 1)].capture.sendVirtualKey(vk, down);
    }

    public void sendBrowserScroll(double vertical) {
        VrScreen s = screens[Math.clamp(typingScreenIndex, 0, screens.length - 1)];
        s.capture.sendMouseWheel(s.hoverU, s.hoverV, vertical);
    }

    public boolean onWorldMouseButton(int button, boolean down) {
        if (!isEnabled()) return false;
        if (button == 0) {
            if (down) {
                for (int i = 0; i < getActiveScreenCount(); i++) {
                    VrScreen s = screens[i];
                    if (s.hoverDockBtn >= 0) {
                        handleDockClick(s, s.hoverDockBtn);
                        GuiSoundManager.playClick();
                        return true;
                    }
                    if (s.hitPanel) {
                        s.browserLeftHeld = true;
                        focusedScreenIndex = i;
                        s.capture.sendMouseButton(s.hoverU, s.hoverV, 0, true);
                        return true;
                    }
                }
                return false;
            } else {
                boolean released = false;
                for (VrScreen s : screens) {
                    if (s.browserLeftHeld) {
                        s.browserLeftHeld = false;
                        s.capture.sendMouseButton(s.hoverU, s.hoverV, 0, false);
                        released = true;
                    }
                }
                return released;
            }
        }
        if (button == 1) {
            for (VrScreen s : screens) {
                if (s.hitPanel && !s.hitGrabBar && s.hoverDockBtn < 0) {
                    s.capture.sendMouseButton(s.hoverU, s.hoverV, 1, down);
                    return true;
                }
            }
        }
        return false;
    }

    private void handleDockClick(VrScreen s, int btnIdx) {
        VrScreen other = screens[s.index == 0 ? 1 : 0];
        switch (btnIdx) {
            case 0 -> s.capture.sendBrowserBack();
            case 1 -> s.capture.sendBrowserRefresh();
            case 2 -> openTypingOverlay(s.index);
            case 3 -> s.capture.cycleWindow(secondScreen.isEnabled() ? other.capture.getActiveHwnd() : 0L);
            case 4 -> launchVrBrowserWithVideoFix();
        }
    }

    public boolean onWorldMouseScroll(double vertical) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc == null || mc.gui.screen() != null || mc.player == null) return false;
        if (!scrollEmptyHand.isEnabled()) return false;

        // While dragging a VR screen, wheel adjusts hold distance cleanly
        for (VrScreen s : screens) {
            if (s.dragging) {
                s.dragHoldDistance = (float) Mth.clamp(s.dragHoldDistance - vertical * 0.22, 1.15, 6.2);
                return true;
            }
        }

        if (!mc.player.getMainHandItem().isEmpty()) return false;
        for (VrScreen s : screens) {
            if (s.hitPanel) {
                s.capture.sendMouseWheel(s.hoverU, s.hoverV, vertical);
                return true;
            }
        }
        return false;
    }

    public void recenterInFront() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            for (VrScreen s : screens) {
                s.anchorPos = null;
                s.followOffset = null;
            }
            return;
        }
        Vec3 eye = mc.player.getEyePosition(1.0f);
        Vec3 look = mc.player.getLookAngle().normalize();
        float dist = distance.getValueFloat();

        placeScreenAtAngle(screens[0], eye, look, dist, 0.0f);
        placeSecondaryCockpit(eye, look, dist);
    }

    private void placeSecondaryCockpit(Vec3 eye, Vec3 look, float dist) {
        // Place Screen 2 neatly to the right in a curved Meta Quest cockpit arc (~36 deg)
        placeScreenAtAngle(screens[1], eye, look, dist * 0.96f, 0.62f);
    }

    private static void placeScreenAtAngle(VrScreen s, Vec3 eye, Vec3 look, float dist, float yawOffsetRad) {
        Vec3 horiz = new Vec3(look.x, 0.0, look.z);
        Vec3 dir;
        if (horiz.lengthSqr() > 1.0e-5 && yawOffsetRad != 0.0f) {
            double c = Math.cos(yawOffsetRad);
            double sn = Math.sin(yawOffsetRad);
            double rx = look.x * c - look.z * sn;
            double rz = look.x * sn + look.z * c;
            dir = new Vec3(rx, look.y, rz).normalize();
        } else {
            dir = look;
        }
        Vec3 target = eye.add(dir.scale(dist));
        s.anchorPos = target;
        if (s.smoothPos == null) s.smoothPos = target;
        s.followOffset = target.subtract(eye);
        s.fixedYaw = (float) Math.atan2(eye.x - target.x, eye.z - target.z);
        s.smoothYaw = s.fixedYaw;
        s.smoothPitch = (float) Math.asin(Mth.clamp((eye.y - target.y) / Math.max(0.25, dist), -0.75, 0.75));
        s.dragHoldDistance = dist;
    }

    public void launchVrBrowserWithVideoFix() {
        String raw = startUrl.get() == null ? "" : startUrl.get().trim();
        String url = raw.isEmpty() ? "https://www.youtube.com" : (raw.startsWith("http") ? raw : "https://" + raw);

        Minecraft mc = Minecraft.getInstance();
        File profileDir = mc != null
                ? new File(mc.gameDirectory, "egg/vr_browser_profile")
                : new File("egg/vr_browser_profile");
        if (!profileDir.exists()) {
            profileDir.mkdirs();
        }

        Thread launcher = new Thread(() -> {
            ChromeWindowCapture cap = screens[0].capture;
            long oldPid = cap.getPreferredPid();
            if (oldPid > 0L) {
                ProcessHandle.of(oldPid).ifPresent(ph -> {
                    ph.descendants().forEach(ProcessHandle::destroy);
                    ph.destroy();
                });
                cap.setPreferredPid(-1L);
                try {
                    Thread.sleep(300L);
                } catch (InterruptedException ignored) {
                }
            }

            String localApp = System.getenv("LOCALAPPDATA") != null ? System.getenv("LOCALAPPDATA") : "";
            String[] candidates = {
                    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
                    "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
                    localApp + "\\Google\\Chrome\\Application\\chrome.exe",
                    localApp + "\\Yandex\\YandexBrowser\\Application\\browser.exe",
                    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
                    "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe"
            };
            for (String exe : candidates) {
                if (exe.isEmpty()) continue;
                File f = new File(exe);
                if (!f.isFile()) continue;
                try {
                    Process proc = new ProcessBuilder(
                            exe,
                            "--user-data-dir=" + profileDir.getAbsolutePath(),
                            "--disable-direct-composition",
                            "--disable-direct-composition-video-overlays",
                            "--disable-backgrounding-occluded-windows",
                            "--disable-renderer-backgrounding",
                            "--disable-background-timer-throttling",
                            "--autoplay-policy=no-user-gesture-required",
                            "--disable-features=CalculateNativeWinOcclusion,BackgroundVideoTrackOptimization,IntensiveWakeUpThrottling,DirectCompositionVideoOverlays,UseSurfaceLayerForVideo,MediaFoundationD3D11VideoCapture",
                            "--window-size=1280,720",
                            url
                    ).start();
                    cap.setPreferredPid(proc.pid());
                    cap.start();
                    return;
                } catch (Exception ignored) {
                }
            }
            try {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            } catch (Exception ignored) {
            }
        }, "Egg-VrBrowserLauncher");
        launcher.setDaemon(true);
        launcher.start();
    }

    private int getActiveScreenCount() {
        return secondScreen.isEnabled() ? 2 : 1;
    }

    public void renderWorld3D(Camera camera, float tickDelta, Vec3 camPos) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null || camera == null) return;

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.05f);
        lastFrameNanos = now;

        int targetFps = (int) Math.round(fps.getValueFloat());
        boolean twoScreens = secondScreen.isEnabled();

        // Sync Screen 2 lifecycle dynamically
        if (twoScreens) {
            if (!screens[1].captureActive) {
                screens[1].capture.setTargetFps(targetFps);
                placeSecondaryCockpit(mc.player.getEyePosition(tickDelta), mc.player.getViewVector(tickDelta).normalize(), distance.getValueFloat());
                screens[1].startCapture();
            }
            screens[0].capture.setExcludeHwnd(screens[1].capture.getActiveHwnd());
            screens[1].capture.setExcludeHwnd(screens[0].capture.getActiveHwnd());
        } else {
            if (screens[1].captureActive) {
                screens[1].stopCapture();
                screens[1].resetState();
                screens[1].releaseTexture();
            }
            screens[0].capture.setExcludeHwnd(0L);
        }

        Vec3 eye = mc.player.getEyePosition(tickDelta);
        Vec3 look = mc.player.getViewVector(tickDelta).normalize();
        boolean followPlayer = "За игроком".equals(anchorMode.get());
        boolean inWorldControl = mc.gui.screen() == null;
        boolean emptyHand = mc.player.getMainHandItem().isEmpty();

        int count = getActiveScreenCount();
        for (int i = 0; i < count; i++) {
            VrScreen s = screens[i];
            s.capture.setTargetFps(targetFps);
            s.ensureTextureUploaded(mc);
            s.updateAmbilightColors(dt);
            updateSpatialAndRaycast(s, eye, look, dt, followPlayer);
        }

        // Resolve overlapping raycast hits so only the closest screen receives pointer focus
        int winnerIdx = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            VrScreen s = screens[i];
            if (s.rawHitAny && s.rawHitDist < bestDist) {
                bestDist = s.rawHitDist;
                winnerIdx = i;
            }
        }

        boolean anyDragging = false;
        for (int i = 0; i < count; i++) {
            VrScreen s = screens[i];
            boolean isWinner = (i == winnerIdx);
            s.hitPanel = isWinner && s.rawHitPanel;
            s.hitGrabBar = isWinner && s.rawHitGrab;
            s.hoverDockBtn = isWinner ? s.rawHoverDockBtn : -1;
            if (isWinner) {
                focusedScreenIndex = i;
            }

            if ((s.hitPanel || s.browserLeftHeld) && inWorldControl && emptyHand) {
                if (Math.abs(s.hoverU - s.lastSentU) > 0.002f || Math.abs(s.hoverV - s.lastSentV) > 0.002f) {
                    s.lastSentU = s.hoverU;
                    s.lastSentV = s.hoverV;
                    s.capture.sendMouseMove(s.hoverU, s.hoverV, s.browserLeftHeld);
                }
            }
            if (s.dragging) anyDragging = true;
        }

        // Handle dragging (only one screen drags at a time)
        boolean keyDrag = dragKey.getKey() > 0 && InputConstants.isKeyDown(dragKey.getKey());
        boolean middleDrag = InputAccess.isMouseDown(SDLMouse.SDL_BUTTON_MIDDLE);
        boolean rightGrabDrag = InputAccess.isMouseDown(SDLMouse.SDL_BUTTON_RIGHT) && emptyHand;

        for (int i = 0; i < count; i++) {
            VrScreen s = screens[i];
            boolean canStartDrag = !anyDragging && (i == winnerIdx);
            boolean wantsDrag = inWorldControl && (
                    (keyDrag && (s.dragging || canStartDrag))
                            || (middleDrag && (s.dragging || (canStartDrag && (s.hitPanel || s.hitGrabBar || s.hoverDockBtn >= 0))))
                            || (rightGrabDrag && (s.dragging || (canStartDrag && s.hitGrabBar)))
            );
            if (wantsDrag) {
                if (!s.dragging) {
                    s.dragging = true;
                    anyDragging = true;
                    s.dragHoldDistance = (float) Mth.clamp(s.anchorPos.distanceTo(eye), 1.15, 6.2);
                }
                s.anchorPos = eye.add(look.scale(s.dragHoldDistance));
                s.followOffset = s.anchorPos.subtract(eye);
                s.fixedYaw = (float) Math.atan2(eye.x - s.anchorPos.x, eye.z - s.anchorPos.z);
            } else {
                s.dragging = false;
            }

            float posFactor = 1.0f - (float) Math.exp(-(s.dragging ? 18.0f : 11.0f) * dt);
            s.smoothPos = s.smoothPos.lerp(s.anchorPos, posFactor);
            s.dragGlowAnim = Mth.lerp(1.0f - (float) Math.exp(-14.0f * dt), s.dragGlowAnim, s.dragging ? 1.0f : 0.0f);
            s.hoverGlowAnim = Mth.lerp(1.0f - (float) Math.exp(-14.0f * dt), s.hoverGlowAnim, (s.hitGrabBar || s.dragging) ? 1.0f : 0.0f);
        }

        if (allocator == null) {
            allocator = new ByteBufferBuilder(8192);
        }

        float alpha = Mth.clamp(opacity.getValueFloat(), 0.25f, 1.0f);
        RenderPipeline pipeline = throughWalls.isEnabled() ? Pipelines.AURA_TEXTURE : Pipelines.AURA_TEXTURE_DEPTH;
        int accent = Theme.getAccent();

        for (int i = 0; i < count; i++) {
            renderScreenMesh(screens[i], camPos, alpha, pipeline, accent, inWorldControl);
        }
    }

    private void updateSpatialAndRaycast(VrScreen s, Vec3 eye, Vec3 look, float dt, boolean followPlayer) {
        if (s.anchorPos == null || (!followPlayer && s.anchorPos.distanceTo(eye) > 36.0)) {
            if (s.index == 0) {
                placeScreenAtAngle(s, eye, look, distance.getValueFloat(), 0.0f);
            } else {
                placeSecondaryCockpit(eye, look, distance.getValueFloat());
            }
        }
        if (followPlayer && s.followOffset != null && !s.dragging) {
            s.anchorPos = eye.add(s.followOffset);
        }
        if (s.smoothPos == null) s.smoothPos = s.anchorPos;

        float panelW = s.index == 0 ? size.getValueFloat() : secondSize.getValueFloat();
        float panelH = panelW * ((float) ChromeWindowCapture.TEX_H / (float) ChromeWindowCapture.TEX_W);
        s.panelW = panelW;
        s.panelH = panelH;

        Vec3 toEye = eye.subtract(s.smoothPos);
        double horizDist = Math.hypot(toEye.x, toEye.z);
        float targetYaw = facePlayer.isEnabled()
                ? (horizDist > 0.02 ? (float) Math.atan2(toEye.x, toEye.z) : s.smoothYaw)
                : s.fixedYaw;
        float targetPitch = facePlayer.isEnabled() && horizDist > 0.02
                ? (float) Math.atan2(toEye.y, horizDist)
                : 0.0f;

        s.smoothYaw = lerpAngle(s.smoothYaw, targetYaw, 1.0f - (float) Math.exp(-10.0f * dt));
        s.smoothPitch = Mth.lerp(1.0f - (float) Math.exp(-10.0f * dt), s.smoothPitch, Mth.clamp(targetPitch, -0.68f, 0.68f));

        s.forward.set(
                Mth.sin(s.smoothYaw) * Mth.cos(s.smoothPitch),
                Mth.sin(s.smoothPitch),
                Mth.cos(s.smoothYaw) * Mth.cos(s.smoothPitch)
        ).normalize();
        s.right.set(0.0f, 1.0f, 0.0f).cross(s.forward).normalize();
        s.up.set(s.forward).cross(s.right).normalize();

        // Dock & grab layout geometry
        int btnCount = s.index == 0 ? 5 : 4;
        float btnR = Mth.clamp(panelH * 0.040f, 0.028f, 0.056f);
        float btnStep = btnR * 2.55f;
        float dockW = btnCount * btnStep + btnR * 0.9f;
        float dockH = btnR * 2.55f;
        float dockCenterY = -panelH * 0.5f - (0.042f + panelH * 0.032f) - dockH * 0.5f;

        float grabW = Math.max(0.28f, panelW * 0.24f);
        float grabH = Math.max(0.028f, panelH * 0.034f);
        float grabCenterY = dockCenterY - dockH * 0.5f - (0.022f + panelH * 0.015f) - grabH * 0.5f;

        s.btnCount = btnCount;
        s.btnR = btnR;
        s.btnStep = btnStep;
        s.dockW = dockW;
        s.dockH = dockH;
        s.dockCenterY = dockCenterY;
        s.grabW = grabW;
        s.grabH = grabH;
        s.grabCenterY = grabCenterY;

        s.rawHitAny = false;
        s.rawHitPanel = false;
        s.rawHitGrab = false;
        s.rawHoverDockBtn = -1;
        s.rawHitDist = Double.MAX_VALUE;

        float arcRadius = curved.isEnabled() ? (panelW / CURVE_ARC_RAD) : 0.0f;
        double denom = look.x * s.forward.x + look.y * s.forward.y + look.z * s.forward.z;
        if (Math.abs(denom) <= 1.0e-4) return;

        Vec3 diff = s.smoothPos.subtract(eye);
        double tPlane = (diff.x * s.forward.x + diff.y * s.forward.y + diff.z * s.forward.z) / denom;
        if (tPlane <= 0.30 || tPlane >= 9.0) return;

        Vec3 hitWorld = eye.add(look.scale(tPlane));
        Vec3 relHit = hitWorld.subtract(s.smoothPos);
        float lx = (float) (relHit.x * s.right.x + relHit.y * s.right.y + relHit.z * s.right.z);
        float ly = (float) (relHit.x * s.up.x + relHit.y * s.up.y + relHit.z * s.up.z);
        float lz = 0.0f;

        if (curved.isEnabled()) {
            float approxZ = (1.0f - Mth.cos(Mth.clamp(lx / arcRadius, -0.5f, 0.5f))) * arcRadius;
            double tRefined = tPlane + (approxZ / denom);
            if (tRefined > 0.30 && tRefined < 9.0) {
                Vec3 h2 = eye.add(look.scale(tRefined));
                Vec3 r2 = h2.subtract(s.smoothPos);
                lx = (float) (r2.x * s.right.x + r2.y * s.right.y + r2.z * s.right.z);
                ly = (float) (r2.x * s.up.x + r2.y * s.up.y + r2.z * s.up.z);
                float ang = Mth.clamp(lx / arcRadius, -CURVE_ARC_RAD * 0.52f, CURVE_ARC_RAD * 0.52f);
                lz = (1.0f - Mth.cos(ang)) * arcRadius;
                tPlane = tRefined;
            }
        }

        s.hitLocalX = lx;
        s.hitLocalY = ly;
        s.hitLocalZ = lz;

        if (Math.abs(lx) <= panelW * 0.50f && Math.abs(ly) <= panelH * 0.50f) {
            s.rawHitAny = true;
            s.rawHitPanel = true;
            s.rawHitDist = tPlane;
            s.hoverU = Mth.clamp(lx / panelW + 0.5f, 0.0f, 1.0f);
            s.hoverV = Mth.clamp(0.5f - ly / panelH, 0.0f, 1.0f);
        }

        if (Math.abs(lx) <= dockW * 0.52f && Math.abs(ly - dockCenterY) <= dockH * 0.72f) {
            for (int b = 0; b < btnCount; b++) {
                float bx = (b - (btnCount - 1) * 0.5f) * btnStep;
                if (Math.hypot(lx - bx, ly - dockCenterY) <= btnR * 1.25f) {
                    s.rawHitAny = true;
                    s.rawHoverDockBtn = b;
                    s.rawHitDist = tPlane;
                    break;
                }
            }
        }

        if (Math.abs(lx) <= grabW * 0.65f && Math.abs(ly - grabCenterY) <= grabH * 2.2f) {
            s.rawHitAny = true;
            s.rawHitGrab = true;
            s.rawHitDist = tPlane;
        }
    }

    private void renderScreenMesh(VrScreen s, Vec3 camPos, float alpha, RenderPipeline pipeline,
                                  int accent, boolean inWorldControl) {
        float cx = (float) (s.smoothPos.x - camPos.x);
        float cy = (float) (s.smoothPos.y - camPos.y);
        float cz = (float) (s.smoothPos.z - camPos.z);

        Vector3f p00 = new Vector3f();
        Vector3f p10 = new Vector3f();
        Vector3f p11 = new Vector3f();
        Vector3f p01 = new Vector3f();

        float panelW = s.panelW;
        float panelH = s.panelH;
        float arcRadius = curved.isEnabled() ? (panelW / CURVE_ARC_RAD) : 0.0f;

        try {
            // 1. Multi-zone soft Ambilight glow behind the screen
            if (ambilight.isEnabled()) {
                float ambAlpha = Mth.clamp(ambilightIntensity.getValueFloat(), 0.05f, 1.6f) * alpha;
                float backZ = -0.028f;
                int avgRgb = ColorUtil.lerp(ColorUtil.lerp(s.ambLeft, s.ambRight, 0.5f),
                        ColorUtil.lerp(s.ambTop, s.ambBot, 0.5f), 0.5f);

                BufferBuilder ambMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                // Center atmospheric wash
                emitBloomQuad(ambMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        0.0f, 0.0f, backZ - 0.012f, panelW * 0.88f, panelH * 0.92f,
                        ColorUtil.withAlphaFloat(avgRgb, Mth.clamp(0.26f * ambAlpha, 0.0f, 0.75f)));
                // Left edge zone
                emitBloomQuad(ambMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        -panelW * 0.38f, 0.0f, backZ, panelW * 0.55f, panelH * 0.78f,
                        ColorUtil.withAlphaFloat(s.ambLeft, Mth.clamp(0.42f * ambAlpha, 0.0f, 0.85f)));
                // Right edge zone
                emitBloomQuad(ambMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        panelW * 0.38f, 0.0f, backZ, panelW * 0.55f, panelH * 0.78f,
                        ColorUtil.withAlphaFloat(s.ambRight, Mth.clamp(0.42f * ambAlpha, 0.0f, 0.85f)));
                // Top edge zone
                emitBloomQuad(ambMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        0.0f, panelH * 0.36f, backZ, panelW * 0.76f, panelH * 0.55f,
                        ColorUtil.withAlphaFloat(s.ambTop, Mth.clamp(0.42f * ambAlpha, 0.0f, 0.85f)));
                // Bottom edge zone
                emitBloomQuad(ambMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        0.0f, -panelH * 0.36f, backZ, panelW * 0.76f, panelH * 0.55f,
                        ColorUtil.withAlphaFloat(s.ambBot, Mth.clamp(0.40f * ambAlpha, 0.0f, 0.85f)));

                MeshData builtAmb = ambMesh.build();
                if (builtAmb != null) {
                    MeshDrawUtil.drawLabeledTextured(pipeline, builtAmb, "egg chrome ambilight", AMBI_BLOOM_TEX);
                }
            }

            // 2. Main VR display surface
            BufferBuilder screenMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int screenTint = ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha);
            int segs = curved.isEnabled() ? CURVE_SEGMENTS : 1;
            float halfH = panelH * 0.5f;

            for (int i = 0; i < segs; i++) {
                float u0 = i / (float) segs;
                float u1 = (i + 1) / (float) segs;
                float lx0, lz0, lx1, lz1;
                if (curved.isEnabled()) {
                    float a0 = (u0 - 0.5f) * CURVE_ARC_RAD;
                    float a1 = (u1 - 0.5f) * CURVE_ARC_RAD;
                    lx0 = Mth.sin(a0) * arcRadius;
                    lz0 = (1.0f - Mth.cos(a0)) * arcRadius;
                    lx1 = Mth.sin(a1) * arcRadius;
                    lz1 = (1.0f - Mth.cos(a1)) * arcRadius;
                } else {
                    lx0 = (u0 - 0.5f) * panelW;
                    lx1 = (u1 - 0.5f) * panelW;
                    lz0 = 0.0f;
                    lz1 = 0.0f;
                }

                setLocalPoint(p00, cx, cy, cz, s.right, s.up, s.forward, lx0, -halfH, lz0);
                setLocalPoint(p10, cx, cy, cz, s.right, s.up, s.forward, lx1, -halfH, lz1);
                setLocalPoint(p11, cx, cy, cz, s.right, s.up, s.forward, lx1, halfH, lz1);
                setLocalPoint(p01, cx, cy, cz, s.right, s.up, s.forward, lx0, halfH, lz0);
                emitTexturedQuad(screenMesh, p00, p10, p11, p01, u0, u1, 1.0f, 0.0f, screenTint);
            }

            MeshData builtScreen = screenMesh.build();
            if (builtScreen != null) {
                MeshDrawUtil.drawLabeledTextured(pipeline, builtScreen, "egg chrome world screen", s.screenTexId);
            }

            // 3. Meta Quest Frosted Glass Dock Capsule + Icon Buttons
            float dockZ = curved.isEnabled() ? 0.012f : 0.004f;
            BufferBuilder dockBgMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int dockBgCol = ColorUtil.withAlphaFloat(0xFF0E121C, 0.80f * alpha);
            emitRect(dockBgMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                    0.0f, s.dockCenterY, dockZ, s.dockW * 0.5f, s.dockH * 0.5f, dockBgCol);
            MeshData builtDockBg = dockBgMesh.build();
            if (builtDockBg != null) {
                MeshDrawUtil.drawLabeledTextured(pipeline, builtDockBg, "egg chrome dock bg",
                        DynamicGuiTextures.getCapsule(160, 32));
            }

            BufferBuilder dockOutMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int dockRimRgb = ColorUtil.lerp(0xFF4C5973, accent, Math.max(s.dragGlowAnim, s.hoverDockBtn >= 0 ? 0.65f : 0.15f));
            int dockRimCol = ColorUtil.withAlphaFloat(dockRimRgb, 0.72f * alpha);
            emitRect(dockOutMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                    0.0f, s.dockCenterY, dockZ + 0.001f, s.dockW * 0.5f, s.dockH * 0.5f, dockRimCol);
            MeshData builtDockOut = dockOutMesh.build();
            if (builtDockOut != null) {
                MeshDrawUtil.drawLabeledTextured(pipeline, builtDockOut, "egg chrome dock outline",
                        DynamicGuiTextures.getCapsuleOutline(160, 32));
            }

            Identifier circleTex = DynamicGuiTextures.getCircle(18);
            Identifier circleRimTex = DynamicGuiTextures.getCircleOutline(18);
            BufferBuilder btnBgMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            BufferBuilder btnRimMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            boolean hasRim = false;

            for (int b = 0; b < s.btnCount; b++) {
                float bx = (b - (s.btnCount - 1) * 0.5f) * s.btnStep;
                boolean hovered = (s.hoverDockBtn == b);
                float rScale = hovered ? 1.12f : 1.0f;
                int baseRgb = switch (b) {
                    case 4 -> s.capture.isChromeFound() ? 0xFF1F8F54 : 0xFFB87E26;
                    case 2 -> hovered ? accent : 0xFF28314A;
                    default -> hovered ? accent : 0xFF1D2333;
                };
                int circleCol = ColorUtil.withAlphaFloat(hovered ? ColorUtil.lerp(baseRgb, accent, 0.65f) : baseRgb,
                        (hovered ? 0.94f : 0.78f) * alpha);
                emitRect(btnBgMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        bx, s.dockCenterY, dockZ + 0.002f, s.btnR * rScale, s.btnR * rScale, circleCol);
                if (hovered) {
                    emitRect(btnRimMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                            bx, s.dockCenterY, dockZ + 0.003f, s.btnR * rScale, s.btnR * rScale,
                            ColorUtil.withAlphaFloat(0xFFFFFFFF, 0.88f * alpha));
                    hasRim = true;
                }
            }
            MeshData builtBtnBg = btnBgMesh.build();
            if (builtBtnBg != null) {
                MeshDrawUtil.drawLabeledTextured(pipeline, builtBtnBg, "egg chrome dock btns", circleTex);
            }
            if (hasRim) {
                MeshData builtBtnRim = btnRimMesh.build();
                if (builtBtnRim != null) {
                    MeshDrawUtil.drawLabeledTextured(pipeline, builtBtnRim, "egg chrome dock btn rim", circleRimTex);
                }
            } else {
                MeshData unused = btnRimMesh.build();
                if (unused != null) unused.close();
            }

            // Crisp dock icons (one small textured draw per button)
            for (int b = 0; b < s.btnCount; b++) {
                float bx = (b - (s.btnCount - 1) * 0.5f) * s.btnStep;
                boolean hovered = (s.hoverDockBtn == b);
                float iconR = s.btnR * (hovered ? 0.68f : 0.62f);
                Identifier iconTex = switch (b) {
                    case 0 -> DynamicGuiTextures.getVrBackIcon();
                    case 1 -> DynamicGuiTextures.getRefreshIcon();
                    case 2 -> DynamicGuiTextures.getVrKeyboardIcon();
                    case 3 -> DynamicGuiTextures.getVrSwapIcon();
                    default -> DynamicGuiTextures.getVrGlobeIcon();
                };
                int iconCol = ColorUtil.withAlphaFloat(0xFFFFFFFF, (hovered ? 1.0f : 0.90f) * alpha);
                BufferBuilder iconMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                emitRect(iconMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        bx, s.dockCenterY, dockZ + 0.0045f, iconR, iconR, iconCol);
                MeshData builtIcon = iconMesh.build();
                if (builtIcon != null) {
                    MeshDrawUtil.drawLabeledTextured(pipeline, builtIcon, "egg chrome dock icon", iconTex);
                }
            }

            // 4. Bottom Meta Quest home grab pill
            float curGrabW = s.grabW * (1.0f + s.hoverGlowAnim * 0.08f + s.dragGlowAnim * 0.14f);
            int grabBaseCol = ColorUtil.lerp(0xFFD0D5E2, accent, Math.max(s.dragGlowAnim, s.hoverGlowAnim * 0.72f));
            int grabTint = ColorUtil.withAlphaFloat(grabBaseCol, Mth.lerp(Math.max(s.hoverGlowAnim, s.dragGlowAnim), 0.56f, 0.96f) * alpha);

            BufferBuilder grabMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emitRect(grabMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                    0.0f, s.grabCenterY, dockZ, curGrabW * 0.5f, s.grabH * 0.5f, grabTint);
            MeshData builtGrab = grabMesh.build();
            if (builtGrab != null) {
                MeshDrawUtil.drawLabeledTextured(pipeline, builtGrab, "egg chrome world grab",
                        DynamicGuiTextures.getCapsule(120, 14));
            }

            // 5. VR cursor laser dot on the aimed screen/dock/grab bar
            if ((s.hitPanel || s.hitGrabBar || s.hoverDockBtn >= 0) && inWorldControl) {
                float dotZ = s.hitLocalZ + 0.011f;
                float dotR = (s.dragging || s.browserLeftHeld) ? 0.019f : 0.013f;
                int dotCol = ColorUtil.withAlphaFloat((s.dragging || s.browserLeftHeld || s.hoverDockBtn >= 0) ? accent : 0xFFFFFFFF, 0.94f * alpha);

                BufferBuilder dotMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                emitRect(dotMesh, p00, p10, p11, p01, cx, cy, cz, s.right, s.up, s.forward,
                        s.hitLocalX, s.hitLocalY, dotZ, dotR, dotR, dotCol);
                MeshData builtDot = dotMesh.build();
                if (builtDot != null) {
                    MeshDrawUtil.drawLabeledTextured(Pipelines.AURA_TEXTURE, builtDot, "egg chrome world cursor",
                            DynamicGuiTextures.getCircle(10));
                }
            }
        } finally {
            allocator.discard();
        }
    }

    private static void emitBloomQuad(BufferBuilder buf, Vector3f p00, Vector3f p10, Vector3f p11, Vector3f p01,
                                      float cx, float cy, float cz, Vector3f right, Vector3f up, Vector3f forward,
                                      float ox, float oy, float oz, float hw, float hh, int color) {
        emitRect(buf, p00, p10, p11, p01, cx, cy, cz, right, up, forward, ox, oy, oz, hw, hh, color);
    }

    private static void emitRect(BufferBuilder buf, Vector3f p00, Vector3f p10, Vector3f p11, Vector3f p01,
                                 float cx, float cy, float cz, Vector3f right, Vector3f up, Vector3f forward,
                                 float ox, float oy, float oz, float hw, float hh, int color) {
        setLocalPoint(p00, cx, cy, cz, right, up, forward, ox - hw, oy - hh, oz);
        setLocalPoint(p10, cx, cy, cz, right, up, forward, ox + hw, oy - hh, oz);
        setLocalPoint(p11, cx, cy, cz, right, up, forward, ox + hw, oy + hh, oz);
        setLocalPoint(p01, cx, cy, cz, right, up, forward, ox - hw, oy + hh, oz);
        emitTexturedQuad(buf, p00, p10, p11, p01, 0.0f, 1.0f, 1.0f, 0.0f, color);
    }

    private static void setLocalPoint(Vector3f out, float cx, float cy, float cz,
                                      Vector3f right, Vector3f up, Vector3f forward,
                                      float lx, float ly, float lz) {
        out.set(cx, cy, cz)
                .fma(lx, right)
                .fma(ly, up)
                .fma(lz, forward);
    }

    private static void emitTexturedQuad(BufferBuilder buf, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                                         float u0, float u1, float v0, float v1, int color) {
        buf.addVertex(a.x, a.y, a.z).setUv(u0, v0).setColor(color);
        buf.addVertex(b.x, b.y, b.z).setUv(u1, v0).setColor(color);
        buf.addVertex(c.x, c.y, c.z).setUv(u1, v1).setColor(color);
        buf.addVertex(d.x, d.y, d.z).setUv(u0, v1).setColor(color);
    }

    private static float lerpAngle(float current, float target, float t) {
        float diff = target - current;
        while (diff > Mth.PI) diff -= Mth.TWO_PI;
        while (diff < -Mth.PI) diff += Mth.TWO_PI;
        return current + diff * t;
    }

    private static final class VrScreen {
        final int index;
        final Identifier screenTexId;
        final ChromeWindowCapture capture;
        final int[] pixelBuffer = new int[ChromeWindowCapture.TEX_W * ChromeWindowCapture.TEX_H];

        DynamicTexture screenTexture;
        NativeImage screenImage;
        boolean standbyUploaded = false;
        boolean wasConnected = false;
        boolean captureActive = false;

        Vec3 anchorPos = null;
        Vec3 smoothPos = null;
        Vec3 followOffset = null;
        float fixedYaw = 0.0f;
        float smoothYaw = 0.0f;
        float smoothPitch = 0.0f;
        float dragHoldDistance = 2.4f;
        boolean dragging = false;
        float dragGlowAnim = 0.0f;
        float hoverGlowAnim = 0.0f;

        final Vector3f forward = new Vector3f(0.0f, 0.0f, 1.0f);
        final Vector3f right = new Vector3f(1.0f, 0.0f, 0.0f);
        final Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f);

        float panelW = 2.0f;
        float panelH = 1.125f;
        int btnCount = 5;
        float btnR = 0.045f;
        float btnStep = 0.115f;
        float dockW = 0.62f;
        float dockH = 0.115f;
        float dockCenterY = -0.68f;
        float grabW = 0.48f;
        float grabH = 0.036f;
        float grabCenterY = -0.80f;

        boolean rawHitAny = false;
        boolean rawHitPanel = false;
        boolean rawHitGrab = false;
        int rawHoverDockBtn = -1;
        double rawHitDist = Double.MAX_VALUE;
        float hitLocalX = 0.0f;
        float hitLocalY = 0.0f;
        float hitLocalZ = 0.0f;

        volatile boolean hitPanel = false;
        volatile boolean hitGrabBar = false;
        volatile int hoverDockBtn = -1;
        volatile float hoverU = 0.5f;
        volatile float hoverV = 0.5f;
        float lastSentU = -1.0f;
        float lastSentV = -1.0f;
        boolean browserLeftHeld = false;

        int ambLeft = 0xFF1A2236;
        int ambRight = 0xFF1A2236;
        int ambTop = 0xFF1A2236;
        int ambBot = 0xFF1A2236;

        VrScreen(int index, Identifier screenTexId, boolean preferCompanion) {
            this.index = index;
            this.screenTexId = screenTexId;
            this.capture = new ChromeWindowCapture(preferCompanion);
        }

        void startCapture() {
            captureActive = true;
            capture.start();
        }

        void stopCapture() {
            captureActive = false;
            capture.stop();
        }

        void resetState() {
            standbyUploaded = false;
            wasConnected = false;
            anchorPos = null;
            smoothPos = null;
            followOffset = null;
            dragging = false;
            browserLeftHeld = false;
            hitPanel = false;
            hitGrabBar = false;
            hoverDockBtn = -1;
            dragGlowAnim = 0.0f;
            hoverGlowAnim = 0.0f;
            ambLeft = 0xFF1A2236;
            ambRight = 0xFF1A2236;
            ambTop = 0xFF1A2236;
            ambBot = 0xFF1A2236;
        }

        void updateAmbilightColors(float dt) {
            int[] cols = capture.getAmbilightColors();
            float blend = 1.0f - (float) Math.exp(-6.5f * dt);
            int def = Theme.getAccent();
            boolean active = capture.isChromeFound();
            int tL = active ? cols[0] : ColorUtil.lerp(0xFF141824, def, 0.28f);
            int tR = active ? cols[1] : ColorUtil.lerp(0xFF141824, def, 0.28f);
            int tT = active ? cols[2] : ColorUtil.lerp(0xFF141824, def, 0.22f);
            int tB = active ? cols[3] : ColorUtil.lerp(0xFF141824, def, 0.22f);
            ambLeft = ColorUtil.lerp(ambLeft, tL, blend);
            ambRight = ColorUtil.lerp(ambRight, tR, blend);
            ambTop = ColorUtil.lerp(ambTop, tT, blend);
            ambBot = ColorUtil.lerp(ambBot, tB, blend);
        }

        void ensureTextureUploaded(Minecraft mc) {
            if (mc == null || mc.getTextureManager() == null) return;
            if (screenImage == null || screenTexture == null) {
                screenImage = new NativeImage(ChromeWindowCapture.TEX_W, ChromeWindowCapture.TEX_H, false);
                screenTexture = new DynamicTexture(screenTexId::toString, screenImage);
                mc.getTextureManager().register(screenTexId, screenTexture);
                standbyUploaded = false;
            }

            if (!captureActive) startCapture();

            boolean dirty = false;
            if (capture.pollFrame(pixelBuffer)) {
                dirty = true;
                wasConnected = true;
                standbyUploaded = false;
            } else if (!capture.isChromeFound() && (wasConnected || !standbyUploaded)) {
                ChromeWindowCapture.fillStandbyFrame(pixelBuffer, index > 0);
                dirty = true;
                wasConnected = false;
                standbyUploaded = true;
            }

            if (dirty) {
                for (int y = 0; y < ChromeWindowCapture.TEX_H; y++) {
                    int row = y * ChromeWindowCapture.TEX_W;
                    for (int x = 0; x < ChromeWindowCapture.TEX_W; x++) {
                        screenImage.setPixel(x, y, pixelBuffer[row + x]);
                    }
                }
                screenTexture.upload();
            }
        }

        void releaseTexture() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                try {
                    mc.getTextureManager().release(screenTexId);
                } catch (Exception ignored) {
                }
            }
            screenTexture = null;
            if (screenImage != null) {
                try {
                    screenImage.close();
                } catch (Exception ignored) {
                }
                screenImage = null;
            }
        }
    }
}
