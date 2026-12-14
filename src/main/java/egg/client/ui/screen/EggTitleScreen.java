package egg.client.ui.screen;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.ModuleManager;
import egg.client.module.misc.DiscordRPC;
import egg.client.module.render.Lyrics;
import egg.client.render.EggStartupAnimation;
import egg.client.render.StartupOverlayControl;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.ScissorUtil;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.Pipelines;
import egg.client.ui.ClickGuiScreen;
import egg.client.util.AccountManager;
import egg.client.util.ColorUtil;
import egg.client.util.EggUpdateChecker;
import egg.client.util.GuiSoundManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.joml.Matrix3x2f;

import org.lwjgl.system.MemoryUtil;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class EggTitleScreen extends Screen {
    private static final String SUPPORT_URL = "https://www.donationalerts.com/r/imireessa";
    private static final String TELEGRAM_URL = DiscordRPC.TELEGRAM_URL;

    private static final Identifier ICON_EGG = Identifier.fromNamespaceAndPath("egg", "textures/egg_logo.png");
    private static final Identifier ICON_SINGLEPLAYER = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_singleplayer.png");
    private static final Identifier ICON_MULTIPLAYER = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_multiplayer.png");
    private static final Identifier ICON_ACCOUNTS = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_accounts.png");
    private static final Identifier ICON_NEXT = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_chevron_right.png");
    private static final Identifier ICON_SLIDERS = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_sliders.png");
    private static final Identifier ICON_HEART = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_heart.png");
    private static final Identifier ICON_TG = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_tg.png");
    private static final Identifier ICON_DA = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_da.png");
    private static final Identifier ICON_GEAR = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_gear.png");
    private static final Identifier ICON_EXIT = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_exit.png");
    private static final Identifier ICON_CHANGELOG = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_changelog.png");
    private static final Identifier ICON_TRASH = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_trash.png");

    private static final String[] MAIN_LABELS = {"Одиночная игра", "Мультиплеер", "Аккаунты", "Настройки", "Пожертвовать"};
    private static final Identifier[] MAIN_ICONS = {ICON_SINGLEPLAYER, ICON_MULTIPLAYER, ICON_ACCOUNTS, ICON_SLIDERS, ICON_HEART};
    private static final Identifier[] CIRCLE_ICONS = {ICON_TG, ICON_DA, ICON_GEAR, ICON_EXIT};

    private static final float ACCOUNT_ROW_HEIGHT = 35f;
    private static final float ACCOUNT_ROW_STRIDE = 39f;
    private static final float ACCOUNT_DELETE_SIZE = 18f;
    private static final String RESTORE_ACCOUNT_LABEL = "Вернуть основной";

    private static final float CL_BTN_X = 14.0f;
    private static final float CL_BTN_Y = 14.0f;
    private static final float CL_BTN_SIZE = 24.0f;

    private static final int TAG_PLUS_COLOR = 0xFF72EE9A;
    private static final int TAG_MINUS_COLOR = 0xFFFF6670;
    private static final int TAG_CHANGE_COLOR = 0xFFFFD866;

    private static final List<ChangeDay> CHANGELOG_DAYS = List.of(
            new ChangeDay("ChangeLog 14.12.2026", List.of(
                    new ChangeItem("[+]", "Перенос на Minecraft 26.3 (Fabric / Java 25 / RenderPearl): адаптированы все шейдеры, миксины, рендереры и интерфейс, добавлен фикс совместимости FreeType на Lunar Client"),
                    new ChangeItem("[+]", "MainMenu & Multiplayer: экран выбора серверов и миров в стиле PlayStation со шрифтом Sony SST, звуками PS4, фоновым эмбиентом PS5, 3 шейдерными обоями (с выбором цвета для «Сияния»), поддержкой своих обоев и Wallpaper Engine (.pkg и живые .mp4), караоке в плеере, новогодней шапкой на 3D-яйце и обновлённым менеджером аккаунтов с 3D-кубиком и генератором ников"),
                    new ChangeItem("[+]", "Chess: встроенные шахматы вдвоём за одной доской или по сети через код комнаты"),
                    new ChangeItem("[+]", "Hotbar: новый модуль — стеклянный хотбар с плавным слайдером и приподнимающимся активным слотом"),
                    new ChangeItem("[+]", "Apple Skin: новый модуль — полоска насыщения над шкалой голода с прогнозом от еды в руке"),
                    new ChangeItem("[+]", "HandVapor: новый модуль — поднимающийся шейдерный пар под слоем руки и предмета с цветом от темы или предмета и настройками высоты, плотности и завихрения"),
                    new ChangeItem("[+]", "ChromeWorld: новый модуль — парящий в 3D-мире интерактивный экран с трансляцией Chrome и управлением мышью"),
                    new ChangeItem("[+]", "Cosmetics: динамический плащ с физикой ткани и обновлённая панель косметики"),
                    new ChangeItem("[+]", "Jump Circles: добавлен стиль «Иней» с разрастанием кристаллов от центра по веточкам и поднимающимися сверкающими льдинками"),
                    new ChangeItem("[+]", "Trail: добавлены стили «Северное сияние» (двойная 3D-занавесь с парообразными верхушками) и «Зима» (вихрь, снег и 4 палитры)"),
                    new ChangeItem("[+]", "KillEffect: добавлены режимы «Мама птица», «Fortnite», «Лотос» и «World Echo»; переработаны «Лёд» и «Пепел»"),
                    new ChangeItem("[+]", "TargetESP: добавлены стили «Молния», «Стрижи», обновлённый «Discharge» и переработанные 3D-«Цепи» со свечением"),
                    new ChangeItem("[+]", "BlockOverlay & BreakBlock: стили «Призма» и «Новый год» для обводки блоков и стиль «Разлом» с 3D-трещинами и осколками"),
                    new ChangeItem("[+]", "Trajectories & PearlPredict: 3D-портал разлома в точке приземления эндер-жемчуга, тематические траектории для лука и зелий и «Player Echo»"),
                    new ChangeItem("[+]", "ItemESP & TotemPop: «Лучи редкого лута» (Loot Pillars) с Important Items; стиль «Серафим» и переработанная «Душа» в TotemPop"),
                    new ChangeItem("[+]", "WorldTweaks: добавлены «Капли на экране» (ScreenDroplets); исправлены туман, лужи, отражения, снежный покров и звук дождя"),
                    new ChangeItem("[+]", "HMI: добавлен динамичный режим Punchy HMI"),
                    new ChangeItem("[//]", "ClickGUI & HUD: быстрая смена конфигов в GUI, открытие настроек по Enter, обновлённый дефолтный конфиг, матовое стекло в панели инвентаря и ShulkerPreview, блюр и стабилизация TargetHUD в мире, исправлены ПКМ-меню и тени HUD"),
                    new ChangeItem("[//]", "Исправления и оптимизация: исправлены ThirdPerson, 2-й слой скина в Fun, чёрная вспышка при смене экранов меню; ресурсы перенесены из assets/delta в assets/egg"),
                    new ChangeItem("[-]", "Удалено: модули ShiftTAP, AutoSwap, Fast Place, Rollback и стиль «Цепи» в TotemPop")
            ))
    );

    private static final long START_NANOS = System.nanoTime();
    private static final TitleMask TITLE_MASK = buildTitleMask();


    private final float[] mainHover = new float[5];
    private final float[] circleHover = new float[4];

    private final MenuLightRays lightRaysBatch = new MenuLightRays();
    private final AsciiEggBatch eggBatch = new AsciiEggBatch();
    private final MenuMusicPlayer musicPlayer = new MenuMusicPlayer();

    private long lastFrameNanos;
    private float tiltX;
    private float tiltY;


    private boolean changelogOpen;
    private float changelogAnim;
    private float changelogBtnHover;
    private float changelogScroll;
    private float changelogTargetScroll;
    private float changelogMaxScroll;
    private float cachedWrapWidth = -1.0f;
    private List<WrappedLine> cachedLines = List.of();
    private float cachedContentHeight;

    private boolean accountsOpen;
    private float accountsAnim;
    private final StringBuilder accountInput = new StringBuilder();
    private int accountCursor;
    private boolean accountInputFocused;
    private String previewName = "Player";
    private AccountModel accountModel;
    private boolean rotatingAccount;
    private boolean accountInputAllSelected;
    private float accountLoginHover;
    private float accountRandomHover;
    private boolean rollingNickname;
    private static final String REEL = "abcdeghkmnopqrstuvxyz23456789";
    private final egg.client.render.msdf.pipeline.AccountDie accountDie = new egg.client.render.msdf.pipeline.AccountDie();
    private float accountCloseHover;
    private float accountRestoreHover;
    private float accountScroll;
    private float accountTargetScroll;
    private String accountStatusMessage;
    private boolean accountStatusIsError;
    private long accountStatusUntilNanos;

    private boolean updateDismissed;
    private float updateAnim;
    private float updateHover;
    private float updateCloseHover;

    private boolean exitDialogOpen;
    private float exitDialogAnim;
    private float yesHover;
    private float noHover;
    private float yesOffX;
    private float yesOffY;
    private float yesTargetX;
    private float yesTargetY;
    private long lastDodgeNanos;

    public EggTitleScreen() {
        super(Component.literal("Egg Visuals"));
    }

    @Override
    protected void init() {
        super.init();
        accountModel = null;
        if (accountsOpen) focusNickname(accountInputFocused);
        lightRaysBatch.resetIntro();
        EggUpdateChecker.checkAsync();
        if (minecraft != null) {
            EggStartupAnimation.ensureAtlas(minecraft);
            AccountManager.getInstance().captureOriginal(minecraft);
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return exitDialogOpen || accountsOpen || changelogOpen;
    }

    @Override
    public void onClose() {
        if (exitDialogOpen) {
            closeExitDialog();
        } else if (accountsOpen) {
            closeAccountsDialog();
        } else if (changelogOpen) {
            changelogOpen = false;
        }
    }

    @Override
    public void removed() {
        if (accountInputFocused) focusNickname(false);
        rotatingAccount = false;
        super.removed();
        lightRaysBatch.close();
        eggBatch.close();
        accountDie.close();
        musicPlayer.close(minecraft);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    public void renderMenu(int mouseX, int mouseY) {
        if (minecraft == null || minecraft.getWindow() == null) return;

        float revealAlpha = 1.0f;
        boolean underOverlay = false;
        if (minecraft.gui.overlay() instanceof StartupOverlayControl startup) {
            revealAlpha = startup.egg$getMenuRevealOpacity();
            underOverlay = true;
            if (revealAlpha <= 0.002f) {
                return;
            }
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        float sw = width;
        float sh = height;
        float fbW = minecraft.getWindow().getWidth();
        float fbH = minecraft.getWindow().getHeight();

        float normMouseX = Mth.clamp((mouseX - sw * 0.5f) / Math.max(1.0f, sw * 0.5f), -1.0f, 1.0f);
        float normMouseY = Mth.clamp((mouseY - sh * 0.5f) / Math.max(1.0f, sh * 0.5f), -1.0f, 1.0f);
        float tiltBlend = 1.0f - (float) Math.exp(-dt * 7.5f);
        tiltX = Mth.lerp(tiltBlend, tiltX, normMouseX);
        tiltY = Mth.lerp(tiltBlend, tiltY, normMouseY);

        float hoverBlend = 1.0f - (float) Math.exp(-dt * 14.0f);
        EggUpdateChecker.UpdateInfo updateInfo = updateDismissed ? null : EggUpdateChecker.getAvailableUpdate();
        updateAnim = Mth.lerp(1.0f - (float) Math.exp(-dt * 11.0f), updateAnim, updateInfo != null ? 1.0f : 0.0f);
        if (updateInfo == null && updateAnim < 0.004f) {
            updateAnim = 0.0f;
        }
        changelogAnim = Mth.lerp(1.0f - (float) Math.exp(-dt * 12.0f), changelogAnim, changelogOpen ? 1.0f : 0.0f);
        if (!changelogOpen && changelogAnim < 0.004f) {
            changelogAnim = 0.0f;
        }
        changelogScroll = Mth.lerp(1.0f - (float) Math.exp(-dt * 16.0f), changelogScroll, changelogTargetScroll);
        if (Math.abs(changelogScroll - changelogTargetScroll) < 0.05f) {
            changelogScroll = changelogTargetScroll;
        }

        exitDialogAnim = Mth.lerp(1.0f - (float) Math.exp(-dt * 13.0f), exitDialogAnim, exitDialogOpen ? 1.0f : 0.0f);
        if (!exitDialogOpen && exitDialogAnim < 0.005f) {
            exitDialogAnim = 0.0f;
            yesOffX = 0.0f;
            yesOffY = 0.0f;
            yesTargetX = 0.0f;
            yesTargetY = 0.0f;
        }

        accountsAnim = Mth.lerp(1.0f - (float) Math.exp(-dt * 13.0f), accountsAnim, accountsOpen ? 1.0f : 0.0f);
        if (!accountsOpen && accountsAnim < 0.005f) {
            accountsAnim = 0.0f;
        }
        accountScroll = Mth.lerp(1.0f - (float) Math.exp(-dt * 16.0f), accountScroll, accountTargetScroll);
        if (Math.abs(accountScroll - accountTargetScroll) < 0.05f) {
            accountScroll = accountTargetScroll;
        }

        Layout layout = computeLayout(sw, sh);
        float eggCenterNormX = 0.31f;
        float eggHomeX = sw * eggCenterNormX;
        float musicMotion = musicPlayer.update(dt, !underOverlay);
        if (!underOverlay) {
            egg.client.util.PsMenuSounds.keepAmbientAlive(musicMotion > 0.05f);
        }
        float titleHeight = layout.titleW * TITLE_MASK.rows / TITLE_MASK.cols * (8f / 6f);
        float dockedEggWidth = 24f;
        float dockedEggGap = 9f;
        float mediaTitleWidth = Math.max(40f, layout.colW - dockedEggWidth - dockedEggGap);
        float mediaTitleHeight = titleHeight * mediaTitleWidth / layout.titleW;
        float headerCenterY = layout.titleY + titleHeight * 0.5f;

        egg.client.render.msdf.Font titleFont = Fonts.ROCKSTAR_BOLD;
        float baseTitleMeasure = Math.max(1.0f, titleFont.a("Egg Visuals", 20.0f));
        float targetTextW = Mth.lerp(musicMotion, layout.colW * 0.94f, mediaTitleWidth * 0.94f);
        float titleFontSize = Mth.clamp(20.0f * (targetTextW / baseTitleMeasure), 11.0f, 24.0f);
        float drawnTitleW = titleFont.a("Egg Visuals", titleFontSize);
        float dockedGroupW = dockedEggWidth + dockedEggGap + drawnTitleW;
        float dockedGroupLeft = layout.colX + (layout.colW - dockedGroupW) * 0.5f;
        float dockedEggCenterX = dockedGroupLeft + dockedEggWidth * 0.5f;
        float mediaTitleCenterX = dockedGroupLeft + dockedEggWidth + dockedEggGap + drawnTitleW * 0.5f;

        float gridWidth = EggStartupAnimation.COLUMNS * EggStartupAnimation.CELL_WIDTH;
        float gridHeight = EggStartupAnimation.ROWS * EggStartupAnimation.CELL_HEIGHT;
        float homeScale = Math.min(sh * 0.78f / gridHeight, sw * 0.44f / gridWidth);
        float eggX = Mth.lerp(musicMotion, eggHomeX, dockedEggCenterX);
        float eggY = Mth.lerp(musicMotion, sh * 0.49f, headerCenterY);
        float logoBlend = smooth((musicMotion - 0.58f) / 0.36f);
        double timeSec = (now - START_NANOS) / 1_000_000_000.0;

        float currentEggScale = Mth.lerp(musicMotion, homeScale, dockedEggWidth / gridWidth);
        float curTitleCenterX = Mth.lerp(musicMotion, layout.colX + layout.colW * 0.5f, mediaTitleCenterX);
        float curTitleTopY = Mth.lerp(musicMotion, layout.titleY, headerCenterY - mediaTitleHeight * 0.5f);
        float curTitleW = Mth.lerp(musicMotion, layout.titleW, mediaTitleWidth);
        float curTitleH = titleHeight * (curTitleW / layout.titleW);

        boolean prevBatch = DrawBatcher.isEnabled();
        DrawBatcher.setEnabledSilent(true);
        try {
            lightRaysBatch.queue(minecraft, sw, sh, fbW, fbH, mouseX, mouseY, dt, revealAlpha);
            eggBatch.queue(minecraft, sw, sh, eggX, eggY,
                    currentEggScale,
                    curTitleCenterX,
                    curTitleTopY,
                    curTitleW,
                    timeSec, tiltX, tiltY, revealAlpha, revealAlpha * (1f - logoBlend),
                    false);
            if (logoBlend > 0.002f) {
                float logoSize = Mth.lerp(logoBlend, dockedEggWidth * 1.15f, dockedEggWidth);
                Draw2DProcessor.INSTANCE.a(null, ICON_EGG,
                        eggX - logoSize * 0.5f, eggY - logoSize * 0.5f, logoSize, logoSize, 0f,
                        ColorUtil.withAlphaFloat(0xFFFFFFFF, revealAlpha * logoBlend));
            }
            if (!underOverlay) {
                DrawBatcher.flushPending();
                Draw2DProcessor.INSTANCE.getBlurPipeline().capture(11.0f, 1);
            }

            float titleX = curTitleCenterX - drawnTitleW * 0.5f;
            float titleTextY = titleFont.a("Egg Visuals", titleFontSize, curTitleTopY + curTitleH * 0.5f);
            int titleEndColor = 0xFFCFE4FF;
            var titleAtlas = egg.client.render.msdf.Font.getRenderer().getFont(titleFont.getName());
            if (titleAtlas != null) {
                var pipeline = egg.client.render.msdf.Font.getRenderer().getPipeline();
                pipeline.drawText(titleAtlas, "Egg Visuals", titleX, titleTextY + 1.2f, titleFontSize,
                        ColorUtil.withAlphaFloat(0x96040814, revealAlpha));
                pipeline.drawSweptText(titleAtlas, "Egg Visuals", titleX, titleTextY, titleFontSize,
                        ColorUtil.withAlphaFloat(titleEndColor, revealAlpha),
                        ColorUtil.withAlphaFloat(0xFFFFFFFF, revealAlpha),
                        drawnTitleW * 0.52f, Math.max(1.0f, drawnTitleW * 0.85f));
            } else {
                titleFont.a(null, "Egg Visuals", titleX, titleTextY + 1.2f, titleFontSize,
                        ColorUtil.withAlphaFloat(0x96040814, revealAlpha));
                titleFont.a(null, "Egg Visuals", titleX, titleTextY, titleFontSize,
                        ColorUtil.withAlphaFloat(0xFFF6F9FF, revealAlpha));
            }

            boolean allowMenuHover = !underOverlay && !exitDialogOpen && exitDialogAnim < 0.05f
                    && !accountsOpen && accountsAnim < 0.05f && mouseX >= 0 && mouseY >= 0;

            boolean hovClBtn = allowMenuHover && hitCircle(mouseX, mouseY,
                    CL_BTN_X + CL_BTN_SIZE * 0.5f, CL_BTN_Y + CL_BTN_SIZE * 0.5f, CL_BTN_SIZE * 0.5f);
            changelogBtnHover = Mth.lerp(hoverBlend, changelogBtnHover, hovClBtn ? 1.0f : 0.0f);

            ChangelogRect clRect = computeChangelogRect(sw, sh);
            float clPanelHovFactor = changelogOpen ? changelogAnim : 0.0f;
            boolean mouseBlockedByPanel = (clPanelHovFactor > 0.25f && hitRect(mouseX, mouseY, clRect.x, clRect.y, clRect.w, clRect.h));

            String currentUsername = AccountManager.getInstance().getCurrentUsername(minecraft);

            renderActions(layout, mouseX, mouseY, allowMenuHover && !mouseBlockedByPanel,
                    hoverBlend, revealAlpha, titleEndColor, currentUsername, sh);

            renderChangelogButton(revealAlpha, updateInfo != null || updateAnim > 0.01f);
            if (updateInfo != null && updateAnim > 0.01f) {
                renderUpdateBanner(updateInfo, mouseX, mouseY, allowMenuHover, revealAlpha, hoverBlend);
            }

            if (!underOverlay) {
                Lyrics lyrics = ModuleManager.getInstance().getModule(Lyrics.class);
                boolean musicInteractive = allowMenuHover && !changelogOpen && changelogAnim < 0.05f;
                musicPlayer.render(minecraft, layout.colX, sh, eggHomeX, musicMotion, revealAlpha, mouseX, mouseY,
                        musicInteractive, lyrics == null || lyrics.showsInMenu());
                if (lyrics != null && musicMotion < 0.13f) {
                    float captionWidth = 2f * (Math.min(eggHomeX, layout.colX - eggHomeX) - 12f);
                    float captionAlpha = revealAlpha * (1f - Math.max(changelogAnim, Math.max(accountsAnim, exitDialogAnim)));
                    lyrics.renderMenu(eggHomeX, sh - 28f, captionWidth, captionAlpha * (1f - musicMotion / 0.13f));
                }
            }

            Fonts.sfRegular.a(null, "Egg Visuals • " + net.minecraft.SharedConstants.getCurrentVersion().name(), 12.0f, sh - 17.0f, 8.2f,
                    ColorUtil.withAlphaFloat(0x888E96A8, revealAlpha));

            if (!underOverlay) {
                DrawBatcher.flushPending();
                if (changelogAnim > 0.005f) {
                    float clEase = smooth(changelogAnim);
                    Draw2DProcessor.INSTANCE.getBlurPipeline().capture(14.0f * clEase, 1);
                    renderChangelogPanel(clRect, clEase);
                    DrawBatcher.flushPending();
                }
                if (accountsAnim > 0.005f) {
                    Draw2DProcessor.INSTANCE.getBlurPipeline().capture(14.0f * accountsAnim, 1);
                    renderAccountsDialog(sw, sh, mouseX, mouseY, now, hoverBlend);
                    DrawBatcher.flushPending();
                }
                if (exitDialogAnim > 0.005f) {
                    Draw2DProcessor.INSTANCE.getBlurPipeline().capture(12.0f * exitDialogAnim, 1);
                    renderExitDialog(sw, sh, mouseX, mouseY, dt, now, hoverBlend);
                    DrawBatcher.flushPending();
                }
            }
        } finally {
            DrawBatcher.setEnabledSilent(underOverlay || prevBatch);
        }
    }

    private static final String[] SHORTCUT_NAMES = {"Telegram", "DonationAlerts", "Модули", "Выход"};

    private void renderActions(Layout l, float mx, float my, boolean interactive, float blend,
                               float alpha, int accent, String username, float sh) {
        var draw = Draw2DProcessor.INSTANCE;
        for (int i = 0; i < MAIN_LABELS.length; i++) {
            boolean over = interactive && l.hitButton(i, mx, my);
            float hover = mainHover[i] = Mth.lerp(blend, mainHover[i], over ? 1f : 0f);
            if (i < 2) {
                renderPlayTile(l, i, hover, alpha, accent);
                continue;
            }
            renderMenuAction(l, i, hover, alpha, accent, username);
        }

        for (int i = 0; i < CIRCLE_ICONS.length; i++) {
            float x = l.circleX(i), y = l.circleY, r = l.circleSize * .5f;
            boolean over = interactive && hitCircle(mx, my, x + r, y + r, r);
            float hover = circleHover[i] = Mth.lerp(blend, circleHover[i], over ? 1f : 0f);
            float size = (i <= 1 ? 13f : 11f) + hover;
            draw.a(null, CIRCLE_ICONS[i], x + r - size / 2, y + r - size / 2 - hover, size, size, 0,
                    ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha * (.72f + .28f * hover)));
            if (over) {
                String hint = SHORTCUT_NAMES[i];
                float w = Fonts.sfRegular.a(hint, 7.5f);
                float mid = y + l.circleSize + 12 < sh ? y + l.circleSize + 6 : y - 6;
                draw.drawRect(null, x + r - w / 2 - 5, mid - 6, w + 10, 12, 4,
                        ColorUtil.withAlphaFloat(0xEE10141D, alpha * hover));
                Fonts.sfRegular.a(null, hint, x + r - w / 2, Fonts.sfRegular.a(7.5f, mid), 7.5f,
                        ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha * hover));
            }
        }
    }

    private static void renderMenuAction(Layout l, int index, float hover, float alpha, int accent, String username) {
        var draw = Draw2DProcessor.INSTANCE;
        float x = l.buttonX(index), y = l.buttonY(index), w = l.buttonWidth(index), h = l.buttonHeight(index);
        float mid = y + h * .5f;
        boolean account = index == 2;
        int color = index == 4 ? 0xFFFFA3B7 : accent;
        float radius = Math.min(10, h * .30f);
        int base = ColorUtil.withAlphaFloat(0xDA0E131E, alpha);
        int edge = ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF131A26, color, .025f + hover * .065f), alpha);
        int glow = ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF131A26, color,
                (account ? .14f : .085f) + hover * .13f), alpha);
        draw.drawRoundedBlur(x, y, w, h, radius, alpha);
        draw.drawGradient(null, x, y, w, h, radius, glow, edge, base, edge);
        draw.drawOutline(null, x, y, w, h, radius, .6f,
                ColorUtil.withAlphaFloat(color, alpha * (.15f + hover * .36f)));
        if (account) {
            boolean named = username != null && !username.isBlank();
            float left = x + 39;
            if (named) {
                drawAccountAvatar(username, x + 9, mid - 11, alpha);
                String nick = trimTextToWidth(Fonts.b, username, 10.2f, w - 68);
                Fonts.b.a(null, nick, left, Fonts.b.a(10.2f, mid + 5), 10.2f, ColorUtil.withAlphaFloat(0xFFF4F8FF, alpha));
            } else {
                draw.a(null, MAIN_ICONS[index], x + 13, mid - 7, 14, 14, 0, ColorUtil.withAlphaFloat(accent, alpha));
            }
            float size = named ? 7.8f : 10f;
            Fonts.sfRegular.a(null, MAIN_LABELS[index], left, Fonts.sfRegular.a(size, named ? mid - 6 : mid),
                    size, ColorUtil.withAlphaFloat(accent, alpha * (.8f + .2f * hover)));
            draw.a(null, ICON_NEXT, x + w - 21 + 2 * hover, mid - 5, 10, 10, 0,
                    ColorUtil.withAlphaFloat(accent, alpha * (.64f + .36f * hover)));
            return;
        }
        String label = MAIN_LABELS[index];
        float icon = Math.min(12f, w * .14f);
        float size = Math.min(9.2f, 9.2f * (w - icon - 17f) / Fonts.b.a(label, 9.2f));
        float left = x + (w - icon - 5 - Fonts.b.a(label, size)) * .5f;
        float iconSize = icon + 1.4f * hover;
        draw.a(null, MAIN_ICONS[index], left - .7f * hover, mid - iconSize * .5f, iconSize, iconSize, 0,
                ColorUtil.withAlphaFloat(color, alpha));
        Fonts.b.a(null, label, left + icon + 5, Fonts.b.a(size, mid), size,
                ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFFE0E7F1, 0xFFFFFFFF, hover), alpha));
    }

    private void renderPlayTile(Layout l, int index, float hover, float alpha, int accent) {
        var draw = Draw2DProcessor.INSTANCE;
        float x = l.buttonX(index), y = l.startY, w = l.tileW(), h = l.tileH;
        int base = ColorUtil.withAlphaFloat(0xDC101620, alpha);
        int tint = ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF131A26, accent, .24f + hover * .19f), alpha);
        int edge = ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF18202D, accent, .06f + hover * .09f), alpha);
        draw.drawRoundedBlur(x, y, w, h, 10, alpha);
        draw.drawGradient(null, x, y, w, h, 10, edge, tint, base, edge);
        draw.drawOutline(null, x, y, w, h, 10, .65f, ColorUtil.withAlphaFloat(accent, alpha * (.19f + hover * .38f)));
        draw.a(null, MAIN_ICONS[index], x + 9, y + 6, 15, 15, 0, ColorUtil.withAlphaFloat(accent, alpha));
        // Echo the ASCII egg in the corner of each tile.
        float px = x + w - 17 + hover * 1.5f;
        for (int col = 0; col < 3; col++) {
            for (int row = 0; row < 3; row++) {
                float strength = (col + 3 - row) * .095f + hover * .22f;
                float dot = col == 1 && row == 1 ? 2f : 1.2f;
                draw.drawRect(null, px + col * 4 - dot / 2, y + 10 + row * 4 - dot / 2, dot, dot, .3f,
                        ColorUtil.withAlphaFloat(accent, strength * alpha));
            }
        }
        float size = Math.min(9.5f, 9.5f * (w - 17) / Fonts.b.a(MAIN_LABELS[index], 9.5f));
        Fonts.b.a(null, MAIN_LABELS[index], x + 9, Fonts.b.a(size, y + h - 10 - hover), size,
                ColorUtil.withAlphaFloat(0xFFF8FBFF, alpha));
    }

    private void renderChangelogButton(float revealAlpha, boolean hideLabel) {
        float active = Math.max(changelogBtnHover, changelogOpen ? 0.65f : 0.0f);
        int fill = ColorUtil.interpolate(
                ColorUtil.rgba(12, 16, 26, 182),
                ColorUtil.rgba(20, 26, 40, 200),
                active
        );
        int border = ColorUtil.interpolate(
                ColorUtil.rgba(255, 255, 255, 30),
                ColorUtil.rgba(255, 255, 255, 70),
                active
        );
        float radius = CL_BTN_SIZE * 0.5f;
        Draw2DProcessor.INSTANCE.drawRoundedBlur(CL_BTN_X, CL_BTN_Y, CL_BTN_SIZE, CL_BTN_SIZE, radius, revealAlpha);
        Draw2DProcessor.INSTANCE.drawRect(null, CL_BTN_X, CL_BTN_Y, CL_BTN_SIZE, CL_BTN_SIZE, radius,
                ColorUtil.withAlphaFloat(fill, revealAlpha));
        Draw2DProcessor.INSTANCE.drawOutline(null, CL_BTN_X, CL_BTN_Y, CL_BTN_SIZE, CL_BTN_SIZE, radius, .6f,
                ColorUtil.withAlphaFloat(border, revealAlpha));

        float iconSize = 11.5f;
        float iconX = CL_BTN_X + (CL_BTN_SIZE - iconSize) * 0.5f;
        float iconY = CL_BTN_Y + (CL_BTN_SIZE - iconSize) * 0.5f;
        int iconCol = ColorUtil.interpolate(0xFFD6DCE6, 0xFFFFFFFF, active);
        Draw2DProcessor.INSTANCE.a(null, ICON_CHANGELOG, iconX, iconY, iconSize, iconSize, 0.0f,
                ColorUtil.withAlphaFloat(iconCol, revealAlpha));

        if (!hideLabel) {
            float labelAlpha = Math.max(changelogBtnHover, changelogAnim * 0.9f) * revealAlpha;
            if (labelAlpha > 0.03f) {
                float labelY = Fonts.sfRegular.a(8.5f, CL_BTN_Y + CL_BTN_SIZE * 0.5f);
                Fonts.sfRegular.a(null, "ChangeLog", CL_BTN_X + CL_BTN_SIZE + 8.0f, labelY, 8.5f,
                        ColorUtil.withAlphaFloat(0xFFDDE3EE, labelAlpha));
            }
        }
    }

    private void renderUpdateBanner(EggUpdateChecker.UpdateInfo info, float mouseX, float mouseY,
                                    boolean allowHover, float revealAlpha, float hoverBlend) {
        float ease = smooth(updateAnim);
        float alpha = ease * revealAlpha;
        UpdateBannerRect rect = computeUpdateBannerRect(info, ease);

        boolean hovAll = allowHover && hitRect(mouseX, mouseY, rect.x, rect.y, rect.w, rect.h);
        boolean hovClose = allowHover && hitRect(mouseX, mouseY, rect.closeX, rect.y, rect.closeW, rect.h);
        updateHover = Mth.lerp(hoverBlend, updateHover, hovAll && !hovClose ? 1.0f : 0.0f);
        updateCloseHover = Mth.lerp(hoverBlend, updateCloseHover, hovClose ? 1.0f : 0.0f);

        int fill = ColorUtil.interpolate(
                ColorUtil.rgba(18, 44, 96, 184),
                ColorUtil.rgba(26, 62, 134, 204),
                updateHover
        );
        int border = ColorUtil.interpolate(
                ColorUtil.rgba(92, 152, 248, 130),
                ColorUtil.rgba(132, 184, 255, 190),
                updateHover
        );
        float radius = rect.h * 0.5f;
        Draw2DProcessor.INSTANCE.drawRoundedBlur(rect.x, rect.y, rect.w, rect.h, radius, alpha);
        Draw2DProcessor.INSTANCE.drawRect(null, rect.x, rect.y, rect.w, rect.h, radius,
                ColorUtil.withAlphaFloat(fill, alpha));
        Draw2DProcessor.INSTANCE.drawOutline(null, rect.x, rect.y, rect.w, rect.h, radius, 1.0f,
                ColorUtil.withAlphaFloat(border, alpha));

        float dotSize = 4.5f;
        Draw2DProcessor.INSTANCE.drawRect(null, rect.x + 10.0f, rect.y + (rect.h - dotSize) * 0.5f,
                dotSize, dotSize, dotSize * 0.5f, ColorUtil.withAlphaFloat(0xFF7EC0FF, alpha));

        float textX = rect.x + 19.0f;
        float mainY = Fonts.b.a(8.2f, rect.y + rect.h * 0.5f);
        Fonts.b.a(null, rect.title, textX, mainY, 8.2f, ColorUtil.withAlphaFloat(0xFFF3F8FF, alpha));

        float sufX = textX + rect.titleW;
        float sufY = Fonts.sfRegular.a(7.8f, rect.y + rect.h * 0.5f);
        Fonts.sfRegular.a(null, rect.suffix, sufX, sufY, 7.8f, ColorUtil.withAlphaFloat(0xFFBDD8FF, alpha));

        int closeCol = ColorUtil.interpolate(0xFF9AC0F5, 0xFFFFFFFF, updateCloseHover);
        float closeTw = Fonts.sfRegular.a("x", 8.2f);
        float closeY = Fonts.sfRegular.a(8.2f, rect.y + rect.h * 0.5f);
        Fonts.sfRegular.a(null, "x", rect.closeX + (rect.closeW - closeTw) * 0.5f - 1.5f, closeY, 8.2f,
                ColorUtil.withAlphaFloat(closeCol, alpha));
    }

    private UpdateBannerRect computeUpdateBannerRect(EggUpdateChecker.UpdateInfo info, float ease) {
        String title = "Доступно обновление " + info.version();
        String suffix = "  •  Скачать";
        float titleW = Fonts.b.a(title, 8.2f);
        float suffixW = Fonts.sfRegular.a(suffix, 7.8f);
        float closeW = 18.0f;
        float w = 19.0f + titleW + suffixW + 4.0f + closeW;
        float x = CL_BTN_X + CL_BTN_SIZE + 8.0f - (1.0f - ease) * 8.0f;
        float y = CL_BTN_Y;
        float h = CL_BTN_SIZE;
        return new UpdateBannerRect(x, y, w, h, x + w - closeW, closeW, title, suffix, titleW);
    }

    private void renderChangelogPanel(ChangelogRect rect, float ease) {
        Draw2DProcessor.INSTANCE.drawRoundedBlur(rect.x, rect.y, rect.w, rect.h, 10.0f, ease);
        Draw2DProcessor.INSTANCE.drawRect(null, rect.x, rect.y, rect.w, rect.h, 10.0f,
                ColorUtil.rgba(12, 16, 26, Math.round(184 * ease)));
        Draw2DProcessor.INSTANCE.drawOutline(null, rect.x, rect.y, rect.w, rect.h, 10.0f, 1.0f,
                ColorUtil.rgba(110, 145, 210, Math.round(92 * ease)));

        float padX = 12.0f;
        float headerH = 26.0f;
        float headerTitleY = Fonts.b.a(9.6f, rect.y + headerH * 0.5f);
        Fonts.b.a(null, "История изменений", rect.x + padX, headerTitleY, 9.6f,
                ColorUtil.withAlphaFloat(0xFFF2F5FA, ease));
        String span = "18.11 — 25.11.2026";
        float spanW = Fonts.sfRegular.a(span, 7.6f);
        Fonts.sfRegular.a(null, span, rect.x + rect.w - padX - spanW, Fonts.sfRegular.a(7.6f, rect.y + headerH * 0.5f),
                7.6f, ColorUtil.withAlphaFloat(0xFF8C96AC, ease));

        Draw2DProcessor.INSTANCE.drawRect(null, rect.x + padX, rect.y + headerH, rect.w - padX * 2.0f, 0.7f, 0.0f,
                ColorUtil.rgba(72, 80, 102, Math.round(135 * ease)));

        float bodyX = rect.x + 2.0f;
        float bodyY = rect.y + headerH + 4.0f;
        float bodyW = rect.w - 4.0f;
        float bodyH = rect.h - headerH - 10.0f;

        float textColX = rect.x + padX + 18.0f;
        float wrapW = Math.max(80.0f, rect.x + rect.w - padX - 8.0f - textColX);
        ensureChangelogLayout(wrapW);
        changelogMaxScroll = Math.max(0.0f, cachedContentHeight - bodyH);
        changelogTargetScroll = Mth.clamp(changelogTargetScroll, 0.0f, changelogMaxScroll);
        changelogScroll = Mth.clamp(changelogScroll, 0.0f, changelogMaxScroll);

        ScissorUtil.a((Matrix3x2f) null, bodyX, bodyY, bodyW, bodyH);
        try {
            float curY = bodyY + 4.0f - changelogScroll;
            float bottomLimit = bodyY + bodyH;
            for (WrappedLine line : cachedLines) {
                float lineY = curY + line.yOffset;
                if (lineY + line.height >= bodyY - 4.0f && lineY <= bottomLimit + 4.0f) {
                    if (line.isDayHeader) {
                        Fonts.b.a(null, line.prefix, rect.x + padX, lineY, 8.6f,
                                ColorUtil.withAlphaFloat(0xFFF4F7FD, ease));
                    } else {
                        if (line.tag != null) {
                            Fonts.b.a(null, line.tag, rect.x + padX, lineY + 0.3f, 7.4f,
                                    ColorUtil.withAlphaFloat(tagColor(line.tag), ease));
                        }
                        float drawX = textColX;
                        if (line.prefix != null && !line.prefix.isEmpty()) {
                            Fonts.b.a(null, line.prefix, drawX, lineY, 7.6f,
                                    ColorUtil.withAlphaFloat(0xFFEDF2FA, ease));
                            drawX += Fonts.b.a(line.prefix, 7.6f);
                        }
                        if (line.rest != null && !line.rest.isEmpty()) {
                            Fonts.sfRegular.a(null, line.rest, drawX, lineY, 7.6f,
                                    ColorUtil.withAlphaFloat(0xFFB8C2D4, ease));
                        }
                    }
                }
            }
        } finally {
            ScissorUtil.a((Matrix3x2f) null);
        }

        if (changelogMaxScroll > 1.0f && bodyH > 12.0f) {
            float trackX = rect.x + rect.w - 5.5f;
            float trackW = 2.0f;
            float ratio = Mth.clamp(bodyH / cachedContentHeight, 0.12f, 1.0f);
            float thumbH = Math.max(18.0f, bodyH * ratio);
            float thumbTravel = bodyH - thumbH;
            float thumbY = bodyY + (changelogScroll / changelogMaxScroll) * thumbTravel;
            Draw2DProcessor.INSTANCE.drawRect(null, trackX, bodyY, trackW, bodyH, 1.0f,
                    ColorUtil.rgba(35, 40, 52, Math.round(120 * ease)));
            Draw2DProcessor.INSTANCE.drawRect(null, trackX, thumbY, trackW, thumbH, 1.0f,
                    ColorUtil.rgba(148, 162, 192, Math.round(190 * ease)));
        }
    }

    private void ensureChangelogLayout(float wrapW) {
        if (Math.abs(cachedWrapWidth - wrapW) < 0.5f && !cachedLines.isEmpty()) return;
        cachedWrapWidth = wrapW;
        List<WrappedLine> lines = new ArrayList<>();
        float y = 0.0f;
        float lineH = 10.6f;

        for (int d = 0; d < CHANGELOG_DAYS.size(); d++) {
            ChangeDay day = CHANGELOG_DAYS.get(d);
            if (d > 0) y += 8.0f;
            lines.add(new WrappedLine(y, 13.0f, true, null, day.title, null));
            y += 14.0f;

            for (ChangeItem item : day.items) {
                String full = item.text;
                int colonIdx = full.indexOf(':');
                String head = colonIdx >= 0 ? full.substring(0, colonIdx + 1) : "";
                String tail = colonIdx >= 0 ? full.substring(colonIdx + 1) : full;

                if (!head.isEmpty() && Fonts.b.a(head, 7.6f) <= wrapW * 0.72f) {
                    float headW = Fonts.b.a(head, 7.6f);
                    List<String> wrapped = wrapAfterHead(tail, wrapW - headW, wrapW, 7.6f);
                    String firstRest = wrapped.isEmpty() ? "" : wrapped.get(0);
                    lines.add(new WrappedLine(y, lineH, false, item.tag, head, firstRest));
                    y += lineH;
                    for (int wi = 1; wi < wrapped.size(); wi++) {
                        lines.add(new WrappedLine(y, lineH, false, null, null, wrapped.get(wi)));
                        y += lineH;
                    }
                } else {
                    List<String> wrapped = wrapSegments(full, wrapW, 7.6f);
                    for (int li = 0; li < wrapped.size(); li++) {
                        lines.add(new WrappedLine(y, lineH, false, li == 0 ? item.tag : null, null, wrapped.get(li)));
                        y += lineH;
                    }
                }
                y += 2.5f;
            }
        }
        cachedLines = lines;
        cachedContentHeight = y + 6.0f;
    }

    private static List<String> wrapAfterHead(String tail, float firstLineW, float nextLineW, float fontSize) {
        List<String> out = new ArrayList<>();
        String trimmed = tail.stripLeading();
        if (trimmed.isEmpty()) {
            out.add("");
            return out;
        }
        String[] words = trimmed.split("\\s+");
        StringBuilder current = new StringBuilder();
        boolean firstLine = true;
        for (String word : words) {
            float limit = firstLine ? firstLineW : nextLineW;
            String candidate = current.isEmpty()
                    ? (firstLine ? " " + word : word)
                    : current + " " + word;
            if (!current.isEmpty() && Fonts.sfRegular.a(candidate, fontSize) > limit) {
                out.add(current.toString());
                current.setLength(0);
                current.append(word);
                firstLine = false;
            } else {
                current.setLength(0);
                current.append(candidate);
            }
        }
        if (!current.isEmpty()) {
            out.add(current.toString());
        }
        return out;
    }

    private static List<String> wrapSegments(String text, float maxWidth, float fontSize) {
        List<String> out = new ArrayList<>();
        String trimmed = text.stripLeading();
        if (trimmed.isEmpty()) {
            out.add("");
            return out;
        }
        String[] words = trimmed.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && Fonts.sfRegular.a(candidate, fontSize) > maxWidth) {
                out.add(current.toString());
                current.setLength(0);
                current.append(word);
            } else {
                current.setLength(0);
                current.append(candidate);
            }
        }
        if (!current.isEmpty()) {
            out.add(current.toString());
        }
        return out;
    }

    private static int tagColor(String tag) {
        return switch (tag) {
            case "[+]" -> TAG_PLUS_COLOR;
            case "[-]" -> TAG_MINUS_COLOR;
            default -> TAG_CHANGE_COLOR;
        };
    }

    private ChangelogRect computeChangelogRect(float sw, float sh) {
        float panelW = Mth.clamp(sw * 0.44f, 252.0f, 368.0f);
        float panelY = CL_BTN_Y + CL_BTN_SIZE + 6.0f;
        float panelH = Math.max(140.0f, sh - panelY - 26.0f);
        float ease = smooth(changelogAnim);
        float panelX = Mth.lerp(ease, -panelW - 16.0f, 14.0f);
        return new ChangelogRect(panelX, panelY, panelW, panelH);
    }

    private void renderExitDialog(float sw, float sh, float mouseX, float mouseY, float dt, long now, float hoverBlend) {
        Draw2DProcessor.INSTANCE.drawFullscreenBlur(sw, sh, exitDialogAnim);
        Draw2DProcessor.INSTANCE.drawRect(null, 0.0f, 0.0f, sw, sh, 0.0f,
                ColorUtil.rgba(6, 7, 11, (int) (132 * exitDialogAnim)));

        float ease = smooth(exitDialogAnim);
        float modalW = 192.0f;
        float modalH = 88.0f;
        float modalX = (sw - modalW) * 0.5f;
        float modalY = (sh - modalH) * 0.5f + (1.0f - ease) * 8.0f;

        int modalBg = ColorUtil.rgba(14, 18, 28, (int) (192 * ease));
        int modalBorder = ColorUtil.rgba(110, 145, 210, (int) (96 * ease));
        Draw2DProcessor.INSTANCE.drawRoundedBlur(modalX, modalY, modalW, modalH, 10.0f, ease);
        Draw2DProcessor.INSTANCE.drawRect(null, modalX, modalY, modalW, modalH, 10.0f, modalBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, modalX, modalY, modalW, modalH, 10.0f, 1.0f, modalBorder);

        String title = "Вы уверены?";
        float titleSize = 11.0f;
        float titleW = Fonts.b.a(title, titleSize);
        Fonts.b.a(null, title, modalX + (modalW - titleW) * 0.5f, modalY + 18.0f, titleSize,
                ColorUtil.withAlphaFloat(0xFFF2F5FA, ease));

        float btnW = 68.0f;
        float btnH = 22.0f;
        float btnGap = 14.0f;
        float btnsStartX = modalX + (modalW - (btnW * 2.0f + btnGap)) * 0.5f;
        float btnY = modalY + modalH - btnH - 16.0f;

        float noX = btnsStartX;
        float yesBaseX = btnsStartX + btnW + btnGap;
        float yesBaseY = btnY;

        updateYesEvasion(mouseX, mouseY, yesBaseX, yesBaseY, btnW, btnH, dt, now);

        float yesX = yesBaseX + yesOffX;
        float yesY = yesBaseY + yesOffY;

        boolean hovNo = exitDialogOpen && hitRect(mouseX, mouseY, noX, btnY, btnW, btnH);
        boolean hovYes = exitDialogOpen && hitRect(mouseX, mouseY, yesX, yesY, btnW, btnH);
        noHover = Mth.lerp(hoverBlend, noHover, hovNo ? 1.0f : 0.0f);
        yesHover = Mth.lerp(hoverBlend, yesHover, hovYes ? 1.0f : 0.0f);

        int noBg = ColorUtil.withAlphaFloat(ColorUtil.interpolate(ColorUtil.rgba(24, 27, 36, 240), ColorUtil.rgba(35, 39, 52, 250), noHover), ease);
        int noBrd = ColorUtil.withAlphaFloat(ColorUtil.interpolate(ColorUtil.rgba(52, 57, 72, 255), ColorUtil.rgba(96, 106, 132, 255), noHover), ease);
        Draw2DProcessor.INSTANCE.drawRect(null, noX, btnY, btnW, btnH, 6.0f, noBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, noX, btnY, btnW, btnH, 6.0f, 1.0f, noBrd);

        float btnFontSize = 9.5f;
        float noTw = Fonts.b.a("Нет", btnFontSize);
        Fonts.b.a(null, "Нет", noX + (btnW - noTw) * 0.5f, Fonts.b.a(btnFontSize, btnY + btnH * 0.5f),
                btnFontSize, ColorUtil.withAlphaFloat(0xFFEAEFF7, ease));

        int yesBg = ColorUtil.withAlphaFloat(ColorUtil.interpolate(ColorUtil.rgba(46, 22, 28, 242), ColorUtil.rgba(74, 28, 37, 252), yesHover), ease);
        int yesBrd = ColorUtil.withAlphaFloat(ColorUtil.interpolate(ColorUtil.rgba(128, 54, 66, 255), ColorUtil.rgba(204, 84, 98, 255), yesHover), ease);
        Draw2DProcessor.INSTANCE.drawRect(null, yesX, yesY, btnW, btnH, 6.0f, yesBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, yesX, yesY, btnW, btnH, 6.0f, 1.0f, yesBrd);

        float yesTw = Fonts.b.a("Да", btnFontSize);
        Fonts.b.a(null, "Да", yesX + (btnW - yesTw) * 0.5f, Fonts.b.a(btnFontSize, yesY + btnH * 0.5f),
                btnFontSize, ColorUtil.withAlphaFloat(0xFFFFD8DD, ease));
    }

    private void updateYesEvasion(float mouseX, float mouseY, float baseX, float baseY, float btnW, float btnH, float dt, long now) {
        if (!exitDialogOpen) return;

        float curCx = baseX + yesOffX + btnW * 0.5f;
        float curCy = baseY + yesOffY + btnH * 0.5f;
        float dx = curCx - mouseX;
        float dy = curCy - mouseY;
        float dist = (float) Math.hypot(dx, dy);

        float triggerRadius = 32.0f;
        if (dist < triggerRadius && (now - lastDodgeNanos) > 95_000_000L) {
            if (dist < 0.5f) {
                dx = 1.0f;
                dy = -0.35f;
                dist = (float) Math.hypot(dx, dy);
            }
            float dirX = dx / dist;
            float dirY = dy / dist;
            float nextX = Mth.clamp(yesTargetX + dirX * 18.0f, -6.0f, 44.0f);
            float nextY = Mth.clamp(yesTargetY + dirY * 14.0f, -20.0f, 22.0f);
            if (Math.abs(nextX - yesTargetX) > 1.0f || Math.abs(nextY - yesTargetY) > 1.0f) {
                yesTargetX = nextX;
                yesTargetY = nextY;
                lastDodgeNanos = now;
            }
        } else if (dist > 68.0f) {
            yesTargetX = Mth.lerp(Math.min(1.0f, dt * 2.5f), yesTargetX, 0.0f);
            yesTargetY = Mth.lerp(Math.min(1.0f, dt * 2.5f), yesTargetY, 0.0f);
        }

        float maxMove = 105.0f * dt;
        float stepX = yesTargetX - yesOffX;
        float stepY = yesTargetY - yesOffY;
        float stepLen = (float) Math.hypot(stepX, stepY);
        if (stepLen > maxMove && stepLen > 0.001f) {
            yesOffX += (stepX / stepLen) * maxMove;
            yesOffY += (stepY / stepLen) * maxMove;
        } else {
            yesOffX = yesTargetX;
            yesOffY = yesTargetY;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (accountsOpen && !exitDialogOpen && accountsAnim > 0.2f) {
            AccountsRect rect = computeAccountsModalRect(width, height);
            if (hitRect(mouseX, mouseY, rect.listX, rect.listY, rect.listW, rect.listH)) {
                accountTargetScroll = Mth.clamp(accountTargetScroll - (float) verticalAmount * ACCOUNT_ROW_STRIDE, 0.0f, rect.maxScroll);
                return true;
            }
            return true;
        }
        if (changelogOpen && !exitDialogOpen && changelogAnim > 0.2f) {
            ChangelogRect rect = computeChangelogRect(width, height);
            if (hitRect(mouseX, mouseY, rect.x, rect.y, rect.w, rect.h)) {
                changelogTargetScroll = Mth.clamp(changelogTargetScroll - (float) verticalAmount * 22.0f, 0.0f, changelogMaxScroll);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        if (egg.client.util.InputAccess.legacyMouseButton(click.button()) == 0 && minecraft != null && minecraft.gui.overlay() == null) {
            lightRaysBatch.onClick();
        }
        if (egg.client.util.InputAccess.legacyMouseButton(click.button()) != 0 || minecraft == null) return super.mouseClicked(click, bl);
        if (minecraft.gui.overlay() != null) return false;

        double mx = click.x();
        double my = click.y();

        if (exitDialogOpen) {
            float modalW = 192.0f;
            float modalH = 88.0f;
            float modalX = (width - modalW) * 0.5f;
            float modalY = (height - modalH) * 0.5f;
            float btnW = 68.0f;
            float btnH = 22.0f;
            float btnGap = 14.0f;
            float btnsStartX = modalX + (modalW - (btnW * 2.0f + btnGap)) * 0.5f;
            float btnY = modalY + modalH - btnH - 16.0f;

            float noX = btnsStartX;
            float yesX = btnsStartX + btnW + btnGap + yesOffX;
            float yesY = btnY + yesOffY;

            if (hitRect(mx, my, yesX, yesY, btnW, btnH)) {
                GuiSoundManager.playClick();
                minecraft.stop();
                return true;
            }
            if (hitRect(mx, my, noX, btnY, btnW, btnH) || !hitRect(mx, my, modalX, modalY, modalW, modalH)) {
                GuiSoundManager.playClick();
                closeExitDialog();
                return true;
            }
            return true;
        }

        if (accountsOpen) {
            AccountsRect rect = computeAccountsModalRect(width, height);
            if (!hitRect(mx, my, rect.x, rect.y, rect.w, rect.h)) {
                GuiSoundManager.playClick();
                closeAccountsDialog();
                return true;
            }
            if (hitRect(mx, my, rect.closeX, rect.closeY, rect.closeSize, rect.closeSize)) {
                GuiSoundManager.playClick();
                closeAccountsDialog();
                return true;
            }
            if (hitRect(mx, my, rect.previewX(), rect.inputY, rect.previewW(), rect.previewH())) {
                rotatingAccount = true;
                return true;
            }
            if (hitRect(mx, my, rect.inputX, rect.inputY, rect.inputW, rect.inputH)) {
                focusNickname(true);
                accountCursor = accountInput.length();
                accountInputAllSelected = bl;
                return true;
            }
            focusNickname(false);
            accountInputAllSelected = false;

            if (hitRect(mx, my, rect.loginX, rect.inputY, rect.loginW, rect.inputH)) {
                GuiSoundManager.playClick();
                submitAccountLogin(accountInput.toString());
                return true;
            }
            if (hitRect(mx, my, rect.randX, rect.inputY, rect.randW, rect.inputH)) {
                GuiSoundManager.playClick();
                accountDie.roll();
                String randomNick = AccountManager.getInstance().generateRandomName();
                accountInput.setLength(0);
                accountInput.append(randomNick);
                accountCursor = accountInput.length();
                focusNickname(true);
                rollingNickname = true;
                accountInputAllSelected = false;
                accountStatusMessage = null;
                return true;
            }
            if (rect.hasRestore && hitRect(mx, my, rect.restoreX, rect.restoreY, rect.restoreW, rect.restoreH)) {
                GuiSoundManager.playClick();
                AccountManager.getInstance().restoreOriginal(minecraft);
                chooseAccount(AccountManager.getInstance().getCurrentUsername(minecraft));
                accountStatusMessage = null;
                return true;
            }

            if (hitRect(mx, my, rect.listX, rect.listY, rect.rowWidth(), rect.listH)) {
                AccountManager mgr = AccountManager.getInstance();
                List<String> list = mgr.getAccounts();
                float scroll = Mth.clamp(accountScroll, 0.0f, rect.maxScroll);
                int index = (int) ((my - rect.listY + scroll) / ACCOUNT_ROW_STRIDE);
                float rowY = rect.rowY(index, scroll);
                if (index < list.size() && my < rowY + ACCOUNT_ROW_HEIGHT) {
                    String nick = list.get(index);
                    GuiSoundManager.playClick();
                    if (hitRect(mx, my, rect.deleteX(), rect.deleteY(rowY), ACCOUNT_DELETE_SIZE, ACCOUNT_DELETE_SIZE)) {
                        mgr.removeAccount(nick);
                        if (nick.equalsIgnoreCase(previewName)) {
                            previewName = mgr.getCurrentUsername(minecraft);
                            accountInput.setLength(0);
                            accountCursor = 0;
                        }
                        accountStatusMessage = null;
                    } else {
                        if (bl && nick.equalsIgnoreCase(previewName)) submitAccountLogin(nick);
                        else chooseAccount(nick);
                    }
                }
            }
            return true;
        }

        if (hitCircle(mx, my, CL_BTN_X + CL_BTN_SIZE * 0.5f, CL_BTN_Y + CL_BTN_SIZE * 0.5f, CL_BTN_SIZE * 0.5f)) {
            GuiSoundManager.playClick();
            changelogOpen = !changelogOpen;
            return true;
        }

        EggUpdateChecker.UpdateInfo updateInfo = updateDismissed ? null : EggUpdateChecker.getAvailableUpdate();
        if (updateInfo != null && updateAnim > 0.25f) {
            UpdateBannerRect rect = computeUpdateBannerRect(updateInfo, smooth(updateAnim));
            if (hitRect(mx, my, rect.closeX, rect.y, rect.closeW, rect.h)) {
                GuiSoundManager.playClick();
                updateDismissed = true;
                return true;
            }
            if (hitRect(mx, my, rect.x, rect.y, rect.w, rect.h)) {
                GuiSoundManager.playClick();
                openUrl(updateInfo.url());
                return true;
            }
        }

        if (changelogOpen && changelogAnim > 0.2f) {
            ChangelogRect rect = computeChangelogRect(width, height);
            if (hitRect(mx, my, rect.x, rect.y, rect.w, rect.h)) {
                return true;
            }
            changelogOpen = false;
        }

        if (changelogAnim < 0.05f && accountsAnim < 0.05f && exitDialogAnim < 0.05f && musicPlayer.click(mx, my)) {
            return true;
        }

        Layout layout = computeLayout(width, height);
        for (int i = 0; i < MAIN_LABELS.length; i++) {
            if (layout.hitButton(i, mx, my)) {
                GuiSoundManager.playClick();
                onMainAction(i);
                return true;
            }
        }

        for (int i = 0; i < 4; i++) {
            float cx = layout.circleX(i) + layout.circleSize * 0.5f;
            float cy = layout.circleY + layout.circleSize * 0.5f;
            if (hitCircle(mx, my, cx, cy, layout.circleSize * 0.5f)) {
                GuiSoundManager.playClick();
                onCircleAction(i);
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (accountsOpen && rotatingAccount) {
            if (accountModel != null) accountModel.rotate(click, dx, dy);
            return true;
        }
        return (egg.client.util.InputAccess.legacyMouseButton(click.button()) == 0 && musicPlayer.drag(click.x())) || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (rotatingAccount) {
            rotatingAccount = false;
            return true;
        }
        return (egg.client.util.InputAccess.legacyMouseButton(click.button()) == 0 && musicPlayer.release(click.x())) || super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (exitDialogOpen) {
                GuiSoundManager.playClick();
                closeExitDialog();
                return true;
            }
            if (accountsOpen) {
                GuiSoundManager.playClick();
                closeAccountsDialog();
                return true;
            }
            if (changelogOpen) {
                GuiSoundManager.playClick();
                changelogOpen = false;
                return true;
            }
        }
        if (accountsOpen && !exitDialogOpen) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                GuiSoundManager.playClick();
                submitAccountLogin(accountInput.toString());
                return true;
            }
            if (accountInputFocused) {
                rollingNickname = false;
                if (isCtrlPressed() && key == InputConstants.KEY_A) {
                    accountInputAllSelected = !accountInput.isEmpty();
                    accountCursor = accountInput.length();
                    return true;
                }
                if (isCtrlPressed() && key == InputConstants.KEY_V && minecraft != null && minecraft.keyboardHandler != null) {
                    String clip = minecraft.keyboardHandler.getClipboard();
                    if (clip != null && !clip.isEmpty()) {
                        insertFilteredAccountText(clip);
                    }
                    return true;
                }
                if (isCtrlPressed() && key == InputConstants.KEY_C && minecraft != null && minecraft.keyboardHandler != null) {
                    if (!accountInput.isEmpty()) {
                        minecraft.keyboardHandler.setClipboard(accountInput.toString());
                    }
                    return true;
                }
                if (key == InputConstants.KEY_BACKSPACE) {
                    if (accountInputAllSelected) {
                        accountInput.setLength(0);
                        accountCursor = 0;
                        accountInputAllSelected = false;
                    } else if (accountCursor > 0) {
                        accountInput.deleteCharAt(accountCursor - 1);
                        accountCursor--;
                    }
                    return true;
                }
                if (key == InputConstants.KEY_DELETE) {
                    if (accountInputAllSelected) {
                        accountInput.setLength(0);
                        accountCursor = 0;
                        accountInputAllSelected = false;
                    } else if (accountCursor < accountInput.length()) {
                        accountInput.deleteCharAt(accountCursor);
                    }
                    return true;
                }
                if (key == InputConstants.KEY_LEFT) {
                    accountInputAllSelected = false;
                    if (accountCursor > 0) accountCursor--;
                    return true;
                }
                if (key == InputConstants.KEY_RIGHT) {
                    accountInputAllSelected = false;
                    if (accountCursor < accountInput.length()) accountCursor++;
                    return true;
                }
                if (key == InputConstants.KEY_HOME) {
                    accountInputAllSelected = false;
                    accountCursor = 0;
                    return true;
                }
                if (key == InputConstants.KEY_END) {
                    accountInputAllSelected = false;
                    accountCursor = accountInput.length();
                    return true;
                }
            }
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (accountsOpen && !exitDialogOpen && accountInputFocused) {
            String str = input.codepointAsString();
            if (str != null && !str.isEmpty()) {
                insertFilteredAccountText(str);
            }
            return true;
        }
        return super.charTyped(input);
    }

    private void onMainAction(int index) {
        if (minecraft == null) return;
        switch (index) {
            case 0 -> minecraft.gui.setScreen(new PsMultiplayerScreen(this,true));
            case 1 -> minecraft.gui.setScreen(new PsMultiplayerScreen(this));
            case 2 -> openAccountsDialog();
            case 3 -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options));
            case 4 -> openUrl(SUPPORT_URL);
        }
    }

    private void onCircleAction(int index) {
        if (minecraft == null) return;
        switch (index) {
            case 0 -> openUrl(TELEGRAM_URL);
            case 1 -> openUrl(SUPPORT_URL);
            case 2 -> {
                ClickGuiScreen gui = ClickGuiScreen.getInstance();
                gui.setReturnScreen(this);
                minecraft.gui.setScreen(gui);
            }
            case 3 -> openExitDialog();
        }
    }

    private void openAccountsDialog() {
        changelogOpen = false;
        accountsOpen = true;
        focusNickname(true);
        accountInputAllSelected = false;
        accountScroll = 0.0f;
        accountTargetScroll = 0.0f;
        accountStatusMessage = null;
        if (minecraft != null) {
            AccountManager mgr = AccountManager.getInstance();
            mgr.captureOriginal(minecraft);
            previewName = mgr.getCurrentUsername(minecraft);
            accountInputAllSelected = !accountInput.isEmpty();
            String orig = mgr.getOriginalUsername();
            if (orig != null && AccountManager.isValidUsername(orig) && mgr.getAccounts().isEmpty()) {
                mgr.addOrPromote(orig);
            }
            accountCursor = accountInput.length();
        }
    }

    private void closeAccountsDialog() {
        accountsOpen = false;
        rotatingAccount = false;
        accountModel = null;
        focusNickname(false);
        accountInputAllSelected = false;
    }

    private void submitAccountLogin(String nick) {
        if (minecraft == null) return;
        String err = AccountManager.getInstance().loginOffline(minecraft, nick);
        if (err != null) {
            setAccountStatus(err, true);
            focusNickname(true);
        } else {
            previewName = AccountManager.getInstance().getCurrentUsername(minecraft);
            focusNickname(true);
            accountInput.setLength(0);
            accountCursor = 0;
            accountInputAllSelected = false;
            accountStatusMessage = null;
        }
    }

    private void setAccountStatus(String message, boolean error) {
        this.accountStatusMessage = message;
        this.accountStatusIsError = error;
        this.accountStatusUntilNanos = System.nanoTime() + 3_500_000_000L;
    }

    private void focusNickname(boolean focused) {
        rollingNickname = false;
        accountInputFocused = focused;
        if (minecraft != null) minecraft.textInputManager().onTextInputFocusChange(this, focused);
    }

    private void chooseAccount(String nick) {
        previewName = nick;
        accountInput.setLength(0);
        accountInput.append(nick);
        accountCursor = accountInput.length();
        accountInputAllSelected = true;
        accountStatusMessage = null;
        focusNickname(true);
    }

    // Use the native skin preview, which also works without a loaded world.
    private final class AccountModel extends net.minecraft.client.gui.components.PlayerSkinWidget {
        AccountModel() {
            super(1, 1, EggTitleScreen.this.minecraft.getEntityModels(),
                    () -> accountSkin(EggTitleScreen.this.previewName));
        }

        void rotate(MouseButtonEvent event, double dx, double dy) {
            onDrag(event, dx * .56, dy * .4);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        if (!accountsOpen || accountsAnim < .35f || exitDialogOpen || minecraft.gui.overlay() != null) return;
        AccountsRect rect = computeAccountsModalRect(width, height);
        if (accountModel == null) accountModel = new AccountModel();
        int w = Math.round(rect.previewW() - 6);
        int h = Math.min(Math.round(rect.previewH() - 36), Math.round(w * 1.53f));
        if (w < 10 || h < 10) return;
        accountModel.setSize(w, h);
        accountModel.setX(Math.round(rect.previewX() + 3));
        accountModel.setY(Math.round(rect.inputY + (rect.previewH()-h)*.5f));
        accountModel.extractRenderState(context, mouseX, mouseY, delta);
    }

    private void drawAccountPreview(AccountsRect rect, float ease, int accent) {
        var draw = Draw2DProcessor.INSTANCE;
        float x = rect.previewX(), y = rect.inputY, w = rect.previewW(), h = rect.previewH();
        float cx = x + w * .5f;
        int top = ColorUtil.withAlphaFloat(0xFF202C40, ease);
        int bottom = ColorUtil.withAlphaFloat(0xFF101722, ease);
        draw.drawGradient(null, x, y, w, h, 9, top, top, bottom, bottom);
        draw.drawOutline(null, x, y, w, h, 9, .6f, ColorUtil.withAlphaFloat(accent, .16f * ease));
        String label = trimTextToWidth(Fonts.b, previewName, 8.6f, w-10);
        Fonts.b.a(null, label, cx - Fonts.b.a(label, 8.6f)*.5f, Fonts.b.a(8.6f, y+11),
                8.6f, ColorUtil.withAlphaFloat(0xFFF0F5FF, ease));
        String hint = "ЛКМ  ·  Вращать";
        Fonts.sfRegular.a(null, hint, cx - Fonts.sfRegular.a(hint, 7.3f)*.5f, Fonts.sfRegular.a(7.3f,y+h-10),
                7.3f, ColorUtil.withAlphaFloat(accent, ease * (rotatingAccount ? 1f : .68f)));
    }

    private void insertFilteredAccountText(String raw) {
        rollingNickname = false;
        raw = raw.replaceAll("[^a-zA-Z0-9_]", "");
        if (raw.isEmpty()) {
            setAccountStatus("Используйте латинские буквы, цифры и _", true);
            return;
        }
        accountStatusMessage = null;
        if (accountInputAllSelected) {
            accountInput.setLength(0);
            accountCursor = 0;
            accountInputAllSelected = false;
        }
        int pos = Mth.clamp(accountCursor, 0, accountInput.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (accountInput.length() >= 16) break;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') {
                accountInput.insert(pos, c);
                pos++;
            }
        }
        accountCursor = pos;
    }

    private boolean isCtrlPressed() {
        if (minecraft == null || minecraft.getWindow() == null) return false;
        long handle = minecraft.getWindow().handle();
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    // Only the glyphs change. The input buffer always contains the final login.
    private static void drawNicknameRoll(String name, float x, float y, float width, float progress, float alpha) {
        float size = 8.4f;
        float slot = Math.min(7f, width / name.length());
        int tick = (int)(progress * 24);
        float finalX = x;
        for (int i = 0; i < name.length(); i++) {
            float stop = .19f + .72f * i / Math.max(1, name.length() - 1);
            float settle = smooth(Math.clamp((progress-stop)/.09f, 0f, 1f));
            String target = String.valueOf(name.charAt(i));
            boolean locked = progress >= stop;
            int index = Math.floorMod(name.hashCode() + 13*i + tick*(7 + i%5), REEL.length());
            String glyph = locked ? target : String.valueOf(REEL.charAt(index));
            float reelX = x + (i+.5f)*slot - Fonts.sfRegular.a(glyph, size)*.5f;
            float slide = smooth(Math.clamp((progress - stop + .16f)/.22f, 0f, 1f));
            float gx = Mth.lerp(slide, reelX, finalX);
            float gy = locked ? y - .85f*Mth.sin(settle*Mth.PI) : y + .55f*Mth.sin(i*1.7f + tick);
            int color = locked ? ColorUtil.interpolate(0xFF92D6FF, 0xFFECEFF7, settle) : 0xFFA8BBD9;
            Fonts.sfRegular.a(null, glyph, gx, gy, size, ColorUtil.withAlphaFloat(color, alpha*(locked ? 1f : .68f)));
            finalX += Fonts.sfRegular.a(target, size);
        }
    }

    private void renderAccountsDialog(float sw, float sh, float mouseX, float mouseY, long now, float hoverBlend) {
        Draw2DProcessor.INSTANCE.drawFullscreenBlur(sw, sh, accountsAnim);
        Draw2DProcessor.INSTANCE.drawRect(null, 0.0f, 0.0f, sw, sh, 0.0f,
                ColorUtil.rgba(6, 7, 11, (int) (132 * accountsAnim)));

        float ease = smooth(accountsAnim);
        AccountsRect rect = computeAccountsModalRect(sw, sh);

        var draw = Draw2DProcessor.INSTANCE;
        int accent = 0xFFDCEBFF;
        draw.drawRoundedBlur(rect.x, rect.y, rect.w, rect.h, 12f, ease);
        int base = ColorUtil.withAlphaFloat(0xE50D1018, ease);
        int highlight = ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF121722, accent, .105f), ease);
        draw.drawGradient(null, rect.x, rect.y, rect.w, rect.h, 12f, highlight, base, base, base);
        draw.drawOutline(null, rect.x, rect.y, rect.w, rect.h, 12f, .6f, ColorUtil.withAlphaFloat(0x30FFFFFF, ease));

        AccountManager mgr = AccountManager.getInstance();
        String currentName = mgr.getCurrentUsername(minecraft);
        float titleCenter = rect.closeY + rect.closeSize * .5f;
        draw.a(null, ICON_ACCOUNTS, rect.inputX, titleCenter - 6, 12, 12, 0, ColorUtil.withAlphaFloat(accent, ease));
        Fonts.b.a(null, "Аккаунты", rect.inputX + 17, Fonts.b.a(11f, titleCenter), 11f,
                ColorUtil.withAlphaFloat(0xFFF4F6FC, ease));

        drawAccountPreview(rect, ease, accent);
        boolean hovClose = accountsOpen && hitRect(mouseX, mouseY, rect.closeX, rect.closeY, rect.closeSize, rect.closeSize);
        accountCloseHover = Mth.lerp(hoverBlend, accountCloseHover, hovClose ? 1.0f : 0.0f);
        float crossW = Fonts.sfRegular.a("×", 10.0f);
        Fonts.sfRegular.a(null, "×", rect.closeX + (rect.closeSize - crossW) * 0.5f, Fonts.sfRegular.a(10.0f, titleCenter), 10.0f,
                ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFF9295A3, 0xFFF4F4FA, accountCloseHover), ease));

        draw.drawRect(null, rect.inputX, rect.inputY, rect.inputW, rect.inputH, 6f,
                ColorUtil.withAlphaFloat(0x70060910, ease));
        draw.drawOutline(null, rect.inputX, rect.inputY, rect.inputW, rect.inputH, 6f, .65f,
                ColorUtil.withAlphaFloat(accent, ease * (accountInputFocused ? .43f : .13f)));

        String typed = accountInput.toString();
        float roll = accountDie.progress(now);
        if (roll >= 1f || typed.isEmpty()) rollingNickname = false;
        float inputTextX = rect.inputX + 8.0f;
        float inputTextY = Fonts.sfRegular.a(8.4f, rect.inputY + rect.inputH * 0.5f);
        ScissorUtil.a((Matrix3x2f) null, rect.inputX + 4.0f, rect.inputY + 1.0f, rect.inputW - 8.0f, rect.inputH - 2.0f);
        try {
            if (typed.isEmpty()) {
                Fonts.sfRegular.a(null, "Новый никнейм", inputTextX, inputTextY, 8.4f,
                        ColorUtil.withAlphaFloat(0xFF9BA7BC, ease));
            } else if (rollingNickname) {
                drawNicknameRoll(typed, inputTextX, inputTextY, rect.inputW - 16, roll, ease);
            } else {
                if (accountInputFocused && accountInputAllSelected) {
                    float selW = Math.min(rect.inputW - 14.0f, Fonts.sfRegular.a(typed, 8.4f));
                    Draw2DProcessor.INSTANCE.drawRect(null, inputTextX - 1.0f, rect.inputY + 4.5f, selW + 2.0f, rect.inputH - 9.0f, 2.0f,
                            ColorUtil.rgba(86, 98, 128, (int) (95 * ease)));
                }
                Fonts.sfRegular.a(null, typed, inputTextX, inputTextY, 8.4f,
                        ColorUtil.withAlphaFloat(0xFFECEFF7, ease));
            }
            if (accountInputFocused && !rollingNickname && ((now / 500_000_000L) % 2L == 0L)) {
                String beforeCursor = typed.substring(0, Mth.clamp(accountCursor, 0, typed.length()));
                float curX = inputTextX + Fonts.sfRegular.a(beforeCursor, 8.4f);
                Draw2DProcessor.INSTANCE.drawRect(null, curX, rect.inputY + 5.0f, 1.0f, rect.inputH - 10.0f, 0.5f,
                        ColorUtil.withAlphaFloat(0xFFC4CDDF, ease));
            }
        } finally {
            ScissorUtil.a((Matrix3x2f) null);
        }

        boolean validTyped = AccountManager.isValidUsername(typed);
        boolean hovLogin = accountsOpen && hitRect(mouseX, mouseY, rect.loginX, rect.inputY, rect.loginW, rect.inputH);
        accountLoginHover = Mth.lerp(hoverBlend, accountLoginHover, hovLogin ? 1.0f : 0.0f);
        int loginBg = validTyped ? ColorUtil.interpolate(accent, 0xFFFFFFFF, .13f + .36f * accountLoginHover) : 0xFF29303D;
        Draw2DProcessor.INSTANCE.drawRect(null, rect.loginX, rect.inputY, rect.loginW, rect.inputH, 6f,
                ColorUtil.withAlphaFloat(loginBg, ease));
        float loginTw = Fonts.b.a("Войти", 8.2f);
        float loginTy = Fonts.b.a(8.2f, rect.inputY + rect.inputH * 0.5f);
        Fonts.b.a(null, "Войти", rect.loginX + (rect.loginW - loginTw) * 0.5f, loginTy, 8.2f,
                ColorUtil.withAlphaFloat(validTyped ? 0xFF212232 : 0xFF858898, ease));

        boolean hovRand = accountsOpen && hitRect(mouseX, mouseY, rect.randX, rect.inputY, rect.randW, rect.inputH);
        accountRandomHover = Mth.lerp(hoverBlend, accountRandomHover, hovRand ? 1.0f : 0.0f);
        int randBg = ColorUtil.interpolate(0xFF202839, 0xFF344662, accountRandomHover);
        draw.drawRect(null, rect.randX, rect.inputY, rect.randW, rect.inputH, 6f, ColorUtil.withAlphaFloat(randBg, ease));
        draw.drawOutline(null, rect.randX, rect.inputY, rect.randW, rect.inputH, 6f, .6f,
                ColorUtil.withAlphaFloat(accent, (.13f + .31f * accountRandomHover)*ease));
        accountDie.draw(rect.randX + rect.randW*.5f, rect.inputY + rect.inputH*.5f, accountRandomHover, ease);

        if (rect.hasError) {
            Fonts.sfRegular.a(null, trimTextToWidth(Fonts.sfRegular, accountStatusMessage, 7.3f, rect.listW),
                    rect.inputX, rect.inputY + rect.inputH + 4.0f, 7.3f,
                    ColorUtil.withAlphaFloat(0xFFFF7A88, ease));
        }

        List<String> list = mgr.getAccounts();
        accountTargetScroll = Mth.clamp(accountTargetScroll, 0.0f, rect.maxScroll);
        accountScroll = Mth.clamp(accountScroll, 0.0f, rect.maxScroll);

        if (rect.listH > 0.0f) {
            String heading = "Сохранённые  ·  " + list.size();
            float headingMid = rect.listY - 10;
            Fonts.sfRegular.a(null, heading, rect.listX, Fonts.sfRegular.a(7.7f, headingMid), 7.7f,
                    ColorUtil.withAlphaFloat(0xFFA9B3C6, ease));
            float lineX = Fonts.sfRegular.a(heading, 7.7f) + 7;
            draw.drawRect(null, rect.listX + lineX, headingMid, rect.listW - lineX, .5f, .25f,
                    ColorUtil.withAlphaFloat(0x23FFFFFF, ease));
            float rowWidth = rect.rowWidth();
            ScissorUtil.a((Matrix3x2f) null, rect.listX, rect.listY, rowWidth, rect.listH);
            try {
                boolean overList = accountsOpen && hitRect(mouseX, mouseY, rect.listX, rect.listY, rowWidth, rect.listH);
                for (int i = 0; i < list.size(); i++) {
                    float rowY = rect.rowY(i, accountScroll);
                    if (rowY + ACCOUNT_ROW_HEIGHT <= rect.listY) continue;
                    if (rowY >= rect.listY + rect.listH) break;

                    String nick = list.get(i);
                    boolean active = nick.equalsIgnoreCase(currentName);
                    boolean overRow = overList && hitRect(mouseX, mouseY, rect.listX, rowY, rowWidth, ACCOUNT_ROW_HEIGHT);
                    float deleteX = rect.deleteX();
                    float deleteY = rect.deleteY(rowY);
                    boolean overDelete = overRow && hitRect(mouseX, mouseY, deleteX, deleteY, ACCOUNT_DELETE_SIZE, ACCOUNT_DELETE_SIZE);
                    float centerY = rowY + ACCOUNT_ROW_HEIGHT * .5f;
                    boolean selected = nick.equalsIgnoreCase(previewName);
                    int tint = selected ? accent : 0xFFFFFFFF;
                    int left = ColorUtil.withAlphaFloat(tint, ease * ((selected ? .17f : .05f) + (overRow ? .05f : 0)));
                    int right = ColorUtil.withAlphaFloat(tint, ease * (overRow ? .09f : .035f));
                    draw.drawGradient(null, rect.listX, rowY, rowWidth, ACCOUNT_ROW_HEIGHT, 8, left, right, left, right);
                    if (selected) {
                        draw.drawOutline(null, rect.listX, rowY, rowWidth, ACCOUNT_ROW_HEIGHT, 8, .6f,
                                ColorUtil.withAlphaFloat(accent, .26f * ease));
                    }
                    drawAccountAvatar(nick, rect.listX + 6, centerY - 11, ease);
                    float nickX = rect.listX + 35;
                    String label = trimTextToWidth(Fonts.b, nick, 9.2f, deleteX - nickX - 5);
                    Fonts.b.a(null, label, nickX, Fonts.b.a(9.2f, centerY - 5), 9.2f,
                            ColorUtil.withAlphaFloat(0xFFF4F6FC, ease));
                    float subY = centerY + 6;
                    if (active) {
                        draw.drawRect(null, nickX, subY - 1.4f, 2.8f, 2.8f, 1.4f, ColorUtil.withAlphaFloat(0xFF78E0B8, ease));
                    }
                    String detail = active ? "Текущий аккаунт" : overRow && !overDelete ? "Двойной клик — войти" :
                            nick.equalsIgnoreCase(mgr.getOriginalUsername()) ? "Основной аккаунт" : "Локальный аккаунт";
                    Fonts.sfRegular.a(null, detail, nickX + (active ? 6 : 0), Fonts.sfRegular.a(7f, subY), 7f,
                            ColorUtil.withAlphaFloat(active ? 0xFF9AE6CA : 0xFFA0AABD, ease));
                    if (overDelete) {
                        draw.drawRect(null, deleteX, deleteY, ACCOUNT_DELETE_SIZE, ACCOUNT_DELETE_SIZE, 5,
                                ColorUtil.withAlphaFloat(0x21FF6478, ease));
                    }
                    float iconSize = 9f;
                    float iconInset = (ACCOUNT_DELETE_SIZE - iconSize) * 0.5f;
                    Draw2DProcessor.INSTANCE.a(null, ICON_TRASH, deleteX + iconInset, deleteY + iconInset, iconSize, iconSize, 0.0f,
                            ColorUtil.withAlphaFloat(overDelete ? 0xFFF2919B : 0xFF85889A, ease));
                }
            } finally {
                ScissorUtil.a((Matrix3x2f) null);
            }

            if (rect.maxScroll > 0.0f) {
                float thumbH = Math.min(rect.listH, Math.max(8.0f, rect.listH * rect.listH / (rect.listH + rect.maxScroll)));
                float trackX = rect.listX + rect.listW - 1.5f;
                float thumbY = rect.listY + (accountScroll / rect.maxScroll) * (rect.listH - thumbH);
                Draw2DProcessor.INSTANCE.drawRect(null, trackX, thumbY, 1.5f, thumbH, 0.75f,
                        ColorUtil.withAlphaFloat(0xFF646779, ease));
            }
        }

        if (rect.hasRestore) {
            boolean hovRes = accountsOpen && hitRect(mouseX, mouseY, rect.restoreX, rect.restoreY, rect.restoreW, rect.restoreH);
            accountRestoreHover = Mth.lerp(hoverBlend, accountRestoreHover, hovRes ? 1.0f : 0.0f);
            int resCol = ColorUtil.interpolate(0xFF7D8BA6, 0xFFD0DCF0, accountRestoreHover);
            Fonts.sfRegular.a(null, RESTORE_ACCOUNT_LABEL, rect.restoreX, rect.restoreY, 7.4f,
                    ColorUtil.withAlphaFloat(resCol, ease));
        }
    }

    private static net.minecraft.world.entity.player.PlayerSkin accountSkin(String nick) {
        Minecraft mc = Minecraft.getInstance();
        var skin = net.minecraft.client.resources.DefaultPlayerSkin.get(net.minecraft.core.UUIDUtil.createOfflinePlayerUUID(nick));
        if (AccountManager.isValidUsername(nick)) {
            var profile = AccountManager.getInstance().skinProfile(nick);
            var result = mc.playerSkinRenderCache().lookup(profile);
            if (result.isDone() && !result.isCompletedExceptionally()) {
                var ready = result.getNow(java.util.Optional.empty());
                if (ready.isPresent()) skin = ready.get().playerSkin();
            }
        }
        return skin;
    }

    private static void drawAccountAvatar(String nick, float x, float y, float alpha) {
        if (alpha <= 0f) return;
        Identifier texture = accountSkin(nick).body().texturePath();
        var draw = Draw2DProcessor.INSTANCE;
        int white = ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha);
        draw.drawRect(null, x, y, 22, 22, 5, ColorUtil.withAlphaFloat(0xFF101621, alpha));
        var textures = draw.getTexturePipeline();
        // Face and transparent outer head layer, in normalized 64x64 skin coordinates.
        textures.drawPixelTexture(texture, x+1, y+1, 20, 8/64f, 8/64f, 8/64f, white, 4);
        textures.drawPixelTexture(texture, x, y, 22, 40/64f, 8/64f, 8/64f, white, 5);
        draw.drawOutline(null, x, y, 22, 22, 5, .55f, ColorUtil.withAlphaFloat(0x35FFFFFF, alpha));
    }

    private static String trimTextToWidth(Font font, String text, float size, float maxWidth) {
        if (text == null || font.a(text, size) <= maxWidth) return text;
        String dots = "..";
        float dotsW = font.a(dots, size);
        int len = text.length();
        while (len > 1 && font.a(text.substring(0, len), size) + dotsW > maxWidth) {
            len--;
        }
        return text.substring(0, len) + dots;
    }

    private AccountsRect computeAccountsModalRect(float sw, float sh) {
        AccountManager mgr = AccountManager.getInstance();
        List<String> list = mgr.getAccounts();
        String orig = mgr.getOriginalUsername();
        boolean hasRestore = orig != null && !mgr.isOriginalActive(minecraft) && list.stream().noneMatch(orig::equalsIgnoreCase);
        boolean hasError = accountStatusIsError && accountStatusMessage != null && System.nanoTime() < accountStatusUntilNanos;

        float w = Math.min(392f, sw - 14f);
        float padX = 10.0f;
        float innerW = w - padX * 2.0f - 10f - Math.min(132f, w * .305f);
        float headerH = 32f;
        float inputH = 23f;
        float errorH = hasError ? 12.0f : 0.0f;
        float listGap = list.isEmpty() ? 0f : 22f;
        float restoreH = hasRestore ? 13.0f : 0.0f;
        float fixedH = headerH + inputH + errorH + listGap + restoreH + 9.0f;
        float contentH = list.isEmpty() ? 0.0f : (list.size() - 1) * ACCOUNT_ROW_STRIDE + ACCOUNT_ROW_HEIGHT;
        float maxListH = 4 * ACCOUNT_ROW_STRIDE + ACCOUNT_ROW_HEIGHT;
        float listH = Math.min(contentH, Math.min(maxListH, Math.max(0.0f, sh - fixedH - 14.0f)));
        float h = Math.max(fixedH + listH, Math.min(227f, sh - 14f));

        float ease = smooth(accountsAnim);
        float x = (sw - w) * 0.5f;
        float y = (sh - h) * 0.5f + (1.0f - ease) * 5.0f;
        float closeSize = 14.0f;
        float closeX = x + w - padX - closeSize + 2.0f;
        float closeY = y + 9f;

        float inputY = y + headerH;
        float randW = inputH;
        float loginW = 42f;
        float gap = 4.0f;
        float inputW = innerW - loginW - randW - gap * 2.0f;
        float inputX = x + padX;
        float randX = inputX + inputW + gap;
        float loginX = randX + randW + gap;

        float listY = inputY + inputH + errorH + listGap;
        float restoreW = hasRestore ? Fonts.sfRegular.a(RESTORE_ACCOUNT_LABEL, 7.4f) : 0.0f;
        float restoreX = x + padX;
        float restoreY = listY + listH + 4.0f;

        return new AccountsRect(
                x, y, w, h,
                closeX, closeY, closeSize,
                inputX, inputY, inputW, inputH,
                loginX, loginW,
                randX, randW,
                x + padX, listY, innerW, listH, Math.max(0.0f, contentH - listH),
                hasError, hasRestore, restoreX, restoreY, restoreW, 10.0f
        );
    }

    private void openExitDialog() {
        exitDialogOpen = true;
        yesOffX = 0.0f;
        yesOffY = 0.0f;
        yesTargetX = 0.0f;
        yesTargetY = 0.0f;
        lastDodgeNanos = 0L;
    }

    private void closeExitDialog() {
        exitDialogOpen = false;
    }

    private static void openUrl(String url) {
        try {
            org.lwjgl.sdl.SDLMisc.SDL_OpenURL(url);
        } catch (Exception ignored) {
        }
    }

    private Layout computeLayout(float sw, float sh) {
        float colW = Math.min(sw * .54f, Mth.clamp(sw * .225f, 164f, 206f));
        float titleW = Math.max(colW * 1.14f, 184.0f);
        float titleCellW = titleW / TITLE_MASK.cols;
        float titleH = TITLE_MASK.rows * (titleCellW * (8.0f / 6.0f));
        boolean compact = sh < 285.0f;
        float titleGap = compact ? 11.0f : 15.0f;
        float btnH = compact ? 26f : 31f;
        float accountH = compact ? 32f : 40f;
        float tileH = compact ? 39f : 49f;
        float gap = compact ? 5f : 7f;
        float circleSize = compact ? 21f : 24f;
        float buttonsH = tileH + 3 * gap + accountH + btnH + circleSize;
        float colX = sw * .72f - colW * .5f;
        float titleY = (sh - titleH - titleGap - buttonsH) * .5f;
        float startY = titleY + titleH + titleGap;
        float circleY = startY + buttonsH - circleSize;
        return new Layout(colX, startY, colW, btnH, accountH, gap, circleY, circleSize, tileH, titleY, titleW);
    }

    private static boolean hitRect(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static boolean hitCircle(double mx, double my, float cx, float cy, float r) {
        double dx = mx - cx;
        double dy = my - cy;
        return dx * dx + dy * dy <= r * r;
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static TitleMask buildTitleMask() {
        java.awt.Font awtFont;
        try (var stream = EggTitleScreen.class.getResourceAsStream("/assets/egg/font/sf_bold.ttf")) {
            if (stream != null) {
                awtFont = java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, stream).deriveFont(java.awt.Font.BOLD, 64.0f);
            } else {
                awtFont = new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 64);
            }
        } catch (Exception ignored) {
            awtFont = new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 64);
        }

        BufferedImage probe = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g0 = probe.createGraphics();
        FontMetrics fm = g0.getFontMetrics(awtFont);
        int rawW = fm.stringWidth("Egg Visuals") + 24;
        int rawH = fm.getHeight() + 24;
        int ascent = fm.getAscent();
        g0.dispose();

        BufferedImage hi = new BufferedImage(rawW, rawH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = hi.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(awtFont);
        g.setColor(Color.WHITE);
        g.drawString("Egg Visuals", 12, ascent + 12);
        g.dispose();

        int minX = rawW, minY = rawH, maxX = 0, maxY = 0;
        for (int y = 0; y < rawH; y++) {
            for (int x = 0; x < rawW; x++) {
                if (((hi.getRGB(x, y) >>> 24) & 255) > 20) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        int cw = Math.max(1, maxX - minX + 1);
        int ch = Math.max(1, maxY - minY + 1);
        int rows = 15;
        int cols = Math.max(48, Math.round((float) cw / ch * rows * (8.0f / 6.0f)));
        BufferedImage grid = new BufferedImage(cols, rows, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = grid.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(hi.getSubimage(minX, minY, cw, ch), 0, 0, cols, rows, null);
        g2.dispose();

        float[] levels = new float[cols * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int al = (grid.getRGB(c, r) >>> 24) & 255;
                levels[r * cols + c] = al < 55 ? 0.0f : al / 255.0f;
            }
        }
        return new TitleMask(cols, rows, levels);
    }

    private record ChangeItem(String tag, String text) {}

    private record ChangeDay(String title, List<ChangeItem> items) {}

    private record AccountsRect(
            float x, float y, float w, float h,
            float closeX, float closeY, float closeSize,
            float inputX, float inputY, float inputW, float inputH,
            float loginX, float loginW,
            float randX, float randW,
            float listX, float listY, float listW, float listH, float maxScroll,
            boolean hasError, boolean hasRestore, float restoreX, float restoreY, float restoreW, float restoreH
    ) {
        private float previewX() { return listX + listW + 10f; }
        private float previewW() { return x + w - 10f - previewX(); }
        private float previewH() { return y + h - 10f - inputY; }

        private float rowWidth() {
            return listW - (maxScroll > 0.0f ? 5.0f : 0.0f);
        }

        private float rowY(int index, float scroll) {
            return listY + index * ACCOUNT_ROW_STRIDE - scroll;
        }

        private float deleteX() {
            return listX + rowWidth() - ACCOUNT_DELETE_SIZE - 3.0f;
        }

        private float deleteY(float rowY) {
            return rowY + (ACCOUNT_ROW_HEIGHT - ACCOUNT_DELETE_SIZE) * 0.5f;
        }
    }

    private record WrappedLine(float yOffset, float height, boolean isDayHeader, String tag, String prefix, String rest) {}

    private record ChangelogRect(float x, float y, float w, float h) {}

    private record UpdateBannerRect(float x, float y, float w, float h, float closeX, float closeW,
                                    String title, String suffix, float titleW) {}

    private record TitleMask(int cols, int rows, float[] levels) {}

    private record Layout(float colX, float startY, float colW, float btnH, float accountH, float gap,
                          float circleY, float circleSize, float tileH, float titleY, float titleW) {
        float tileW() { return (colW - gap) * .5f; }

        float buttonX(int index) { return index == 1 || index == 4 ? colX + tileW() + gap : colX; }

        float buttonWidth(int index) { return index == 2 ? colW : tileW(); }
        float buttonHeight(int index) { return index < 2 ? tileH : index == 2 ? accountH : btnH; }

        float buttonY(int index) {
            return index < 2 ? startY : startY + tileH + gap + (index == 2 ? 0 : accountH + gap);
        }

        boolean hitButton(int index, double mx, double my) {
            return hitRect(mx, my, buttonX(index), buttonY(index),
                    buttonWidth(index), buttonHeight(index));
        }

        float circleX(int index) {
            return colX + colW * .5f + (index - 1.5f) * (circleSize + 9) - circleSize * .5f;
        }
    }

    private static final class AsciiEggBatch implements DrawBatcher.Batched {
        private static final int GRID_COLS = 77;
        private static final int GRID_ROWS = 63;
        private static final byte MAT_EGG = 0;
        private static final byte MAT_HAT_RED = 1;
        private static final byte MAT_HAT_FUR = 2;

        private record HatPoint(double x, double y, double z, double nx, double ny, double nz, double grain, byte mat) {}
        private static final HatPoint[] SANTA_HAT = buildSantaHat();

        private final double[] depth = new double[GRID_COLS * GRID_ROWS];
        private final float[] light = new float[depth.length];
        private final byte[] material = new byte[depth.length];

        private static HatPoint[] buildSantaHat() {
            List<HatPoint> pts = new ArrayList<>(8000);

            // 1. Fluffy white fur brim sitting snugly around the upper egg crown (y ~ 0.66)
            int brimTubeSegs = 22;
            int brimRingSegs = 96;
            double brimY = 0.65;
            double brimMajor = 0.49;
            double brimMinor = 0.115;
            for (int i = 0; i < brimRingSegs; i++) {
                double lon = i * Math.TAU / brimRingSegs;
                double cosL = Math.cos(lon);
                double sinL = Math.sin(lon);
                double fluff = 0.014 * Math.sin(lon * 7.0) + 0.008 * Math.cos(lon * 13.0);
                for (int j = 0; j < brimTubeSegs; j++) {
                    double phi = j * Math.TAU / brimTubeSegs;
                    double cosP = Math.cos(phi);
                    double sinP = Math.sin(phi);
                    double r = brimMajor + (brimMinor + fluff) * cosP;
                    double x = r * cosL;
                    double y = brimY + (brimMinor * 0.92 + fluff) * sinP;
                    double z = r * sinL;
                    double nx = cosP * cosL;
                    double ny = sinP;
                    double nz = cosP * sinL;
                    double grain = Math.sin(x * 38.0 + y * 31.0) * Math.cos(z * 36.0 - y * 24.0);
                    pts.add(new HatPoint(x, y, z, nx, ny, nz, grain, MAT_HAT_FUR));
                }
            }

            // 2. Curved red Santa cone drooping gracefully to the side
            int coneRings = 54;
            int coneSegs = 72;
            double baseY = 0.69;
            for (int r = 0; r <= coneRings; r++) {
                double t = r / (double) coneRings;
                double cx = 0.62 * Math.pow(t, 1.75);
                double cy = baseY + 0.84 * Math.sin(t * 2.18);
                double cz = 0.12 * Math.sin(t * Math.PI);

                double dt = 0.002;
                double t2 = Math.min(1.0, t + dt);
                double tx = (0.62 * Math.pow(t2, 1.75) - cx);
                double ty = (baseY + 0.84 * Math.sin(t2 * 2.18) - cy);
                double tz = (0.12 * Math.sin(t2 * Math.PI) - cz);
                double tLen = Math.max(1e-6, Math.sqrt(tx * tx + ty * ty + tz * tz));
                tx /= tLen; ty /= tLen; tz /= tLen;

                // Orthonormal frame (u, v) perpendicular to the cone spine
                double ux = -ty, uy = tx, uz = 0.0;
                double uLen = Math.hypot(ux, uy);
                if (uLen < 1e-4) { ux = 1.0; uy = 0.0; uLen = 1.0; }
                ux /= uLen; uy /= uLen;
                double vx = uy * tz - uz * ty;
                double vy = uz * tx - ux * tz;
                double vz = ux * ty - uy * tx;
                double vLen = Math.max(1e-6, Math.sqrt(vx * vx + vy * vy + vz * vz));
                vx /= vLen; vy /= vLen; vz /= vLen;

                double rad = 0.46 * Math.pow(1.0 - t, 0.88) + 0.035;
                for (int s = 0; s < coneSegs; s++) {
                    double ang = (s + (r % 2) * 0.5) * Math.TAU / coneSegs;
                    double ca = Math.cos(ang);
                    double sa = Math.sin(ang);
                    double nx = ux * ca + vx * sa;
                    double ny = uy * ca + vy * sa;
                    double nz = uz * ca + vz * sa;
                    double x = cx + nx * rad;
                    double y = cy + ny * rad;
                    double z = cz + nz * rad;
                    double grain = Math.sin(x * 26.0 + t * 14.0) * Math.sin(z * 22.0 - y * 16.0);
                    pts.add(new HatPoint(x, y, z, nx, ny, nz, grain, MAT_HAT_RED));
                }
            }

            // 3. Fluffy white pom-pom sphere at the tip of the drooping cone
            double tipX = 0.62;
            double tipY = baseY + 0.84 * Math.sin(2.18);
            double tipZ = 0.0;
            double pomR = 0.155;
            int pomRings = 22;
            int pomSegs = 40;
            for (int r = 0; r <= pomRings; r++) {
                double a = r * Math.PI / pomRings;
                double sa = Math.sin(a);
                double ca = Math.cos(a);
                for (int s = 0; s < pomSegs; s++) {
                    double lon = (s + (r % 2) * 0.5) * Math.TAU / pomSegs;
                    double nx = sa * Math.cos(lon);
                    double ny = ca;
                    double nz = sa * Math.sin(lon);
                    double fluff = 1.0 + 0.07 * Math.sin(lon * 6.0 + a * 5.0);
                    double x = tipX + nx * pomR * fluff;
                    double y = tipY + ny * pomR * fluff;
                    double z = tipZ + nz * pomR * fluff;
                    double grain = Math.sin(x * 42.0 + y * 36.0) * Math.cos(z * 40.0);
                    pts.add(new HatPoint(x, y, z, nx, ny, nz, grain, MAT_HAT_FUR));
                }
            }

            return pts.toArray(new HatPoint[0]);
        }
        private ByteBufferBuilder allocator;
        private GpuBuffer vertexBuffer;
        private int indexCount;
        private boolean hasData;
        private float sw;
        private float sh;
        private float centerX;
        private float centerY;
        private float eggScale;
        private float titleCenterX;
        private float titleTopY;
        private float titleWidth;
        private double seconds;
        private float tiltX;
        private float tiltY;
        private float alpha;
        private float eggAlpha;
        private boolean warmPalette;

        void queue(Minecraft client, float sw, float sh, float centerX, float centerY, float eggScale,
                   float titleCenterX, float titleTopY, float titleWidth,
                   double seconds, float tiltX, float tiltY, float alpha, float eggAlpha, boolean warmPalette) {
            EggStartupAnimation.ensureAtlas(client);
            this.sw = sw;
            this.sh = sh;
            this.centerX = centerX;
            this.centerY = centerY;
            this.eggScale = eggScale;
            this.titleCenterX = titleCenterX;
            this.titleTopY = titleTopY;
            this.titleWidth = titleWidth;
            this.seconds = seconds;
            this.tiltX = tiltX;
            this.tiltY = tiltY;
            this.alpha = alpha;
            this.eggAlpha = eggAlpha;
            this.warmPalette = warmPalette;
            this.hasData = alpha > 0.002f && sw > 0 && sh > 0;
            if (this.hasData) {
                DrawBatcher.register(this);
            }
        }

        @Override
        public int batchLayer() {
            return -2;
        }

        @Override
        public void uploadBatch(CommandEncoder encoder) {
            indexCount = 0;
            if (!hasData) return;

            float atlasW = EggStartupAnimation.GLYPH_BITS.length * EggStartupAnimation.CELL_WIDTH;
            float atlasH = 6.0f;

            int maxQuads = GRID_COLS * GRID_ROWS + TITLE_MASK.cols * TITLE_MASK.rows;
            if (allocator == null) allocator = new ByteBufferBuilder(maxQuads * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
            try {
                BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                if (eggAlpha > 0.002f) {
                    shadeEgg();
                    emitEgg(mesh, atlasW, atlasH);
                }

                MeshData built = mesh.build();
                if (built != null) {
                    try {
                        ByteBuffer raw = built.vertexBuffer();
                        int bytes = raw.remaining();
                        if (vertexBuffer == null || vertexBuffer.size() < bytes) {
                            if (vertexBuffer != null) vertexBuffer.close();
                            vertexBuffer = RenderSystem.getDevice().createBuffer(
                                    () -> "egg:menu_glyphs_vbo",
                                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                                    Math.max(bytes, 4096)
                            );
                        }
                        encoder.writeToBuffer(vertexBuffer.slice(0, bytes), raw);
                        indexCount = built.drawState().indexCount();
                    } finally {
                        built.close();
                    }
                }
            } finally {
                allocator.discard();
            }
        }

        private void shadeEgg() {
            Arrays.fill(depth, Double.NEGATIVE_INFINITY);
            Arrays.fill(material, MAT_EGG);
            double yaw = seconds * 0.68 + tiltX * 0.34;
            double lean = -0.37 + tiltX * 0.16 + Math.sin(seconds * 1.05) * 0.04;
            double pitch = -tiltY * 0.22 + Math.sin(seconds * 0.85) * 0.10;
            double cosYaw = Math.cos(yaw);
            double sinYaw = Math.sin(yaw);
            double cosLean = Math.cos(lean);
            double sinLean = Math.sin(lean);
            double cosPitch = Math.cos(pitch);
            double sinPitch = Math.sin(pitch);

            for (EggStartupAnimation.ShellPoint p : EggStartupAnimation.SHELL) {
                projectPoint(p.x(), p.y(), p.z(), p.nx(), p.ny(), p.nz(), p.grain(), MAT_EGG,
                        cosYaw, sinYaw, cosLean, sinLean, cosPitch, sinPitch);
            }
            for (HatPoint p : SANTA_HAT) {
                projectPoint(p.x(), p.y(), p.z(), p.nx(), p.ny(), p.nz(), p.grain(), p.mat(),
                        cosYaw, sinYaw, cosLean, sinLean, cosPitch, sinPitch);
            }
        }

        private void projectPoint(double px, double py, double pz, double pnx, double pny, double pnz,
                                  double grain, byte mat,
                                  double cosYaw, double sinYaw, double cosLean, double sinLean,
                                  double cosPitch, double sinPitch) {
            double spinX = px * cosYaw + pz * sinYaw;
            double spinZ = pz * cosYaw - px * sinYaw;
            double tiltPosY = py * cosPitch - spinZ * sinPitch;
            double z = spinZ * cosPitch + py * sinPitch;
            double perspective = 1.0 / (1.0 - z * 0.17);
            int col = (int) Math.round((GRID_COLS - 1) * 0.5
                    + (spinX * cosLean - tiltPosY * sinLean) * perspective / EggStartupAnimation.CELL_DEPTH_X);
            int row = (int) Math.round((GRID_ROWS - 1) * 0.5
                    - (tiltPosY * cosLean + spinX * sinLean) * perspective / EggStartupAnimation.CELL_DEPTH_Y);
            if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return;
            int cell = row * GRID_COLS + col;
            if (z <= depth[cell]) return;
            depth[cell] = z;
            material[cell] = mat;

            double normalX = pnx * cosYaw + pnz * sinYaw;
            double normalZ = pnz * cosYaw - pnx * sinYaw;
            double normalY = pny * cosPitch - normalZ * sinPitch;
            double nz = normalZ * cosPitch + pny * sinPitch;
            double nx = normalX * cosLean - normalY * sinLean;
            double ny = normalY * cosLean + normalX * sinLean;
            double diffuse = Math.max(0.0, -nx * 0.48 + ny * 0.58 + nz * 0.65);
            double gloss = Math.pow(Math.max(0.0, -nx * 0.30 + ny * 0.39 + nz * 0.87), mat == MAT_HAT_FUR ? 5 : 13);
            double rim = Math.pow(1.0 - Math.max(0.0, nz), 3) * Math.max(0.0, (ny - nx * 0.5) * 0.55 + 0.18);
            double bounce = Math.max(0.0, nx * 0.62 - ny * 0.38 + nz * 0.18);
            double baseBoost = mat == MAT_HAT_FUR ? 0.24 : (mat == MAT_HAT_RED ? 0.16 : 0.12);
            double shade = baseBoost + diffuse * 0.57 + gloss * 0.32 + rim * 0.40 + bounce * 0.22 + grain * 0.11;
            if (mat == MAT_EGG && py > 0.38 && py < 0.72) {
                // Soft contact shadow cast by the Santa hat brim onto the egg shell right below it
                double distBelowBrim = Math.abs(py - 0.54) / 0.15;
                double ao = Mth.clamp(distBelowBrim, 0.0, 1.0);
                shade *= (0.32 + 0.68 * (ao * ao));
            } else if (mat == MAT_HAT_FUR && pny < -0.15) {
                // Slight underside shadow on the bottom of the fur brim for crisp 3D separation
                shade *= (0.62 + 0.38 * Mth.clamp(1.0 + pny, 0.0, 1.0));
            }
            light[cell] = (float) Mth.clamp(shade, 0.04, 1.0);
        }

        private void emitEgg(BufferBuilder mesh, float atlasW, float atlasH) {
            for (int row = 0; row < GRID_ROWS; row++) {
                for (int col = 0; col < GRID_COLS; col++) {
                    int cell = row * GRID_COLS + col;
                    if (depth[cell] == Double.NEGATIVE_INFINITY) continue;

                    float gx = (col - (GRID_COLS - 1) * 0.5f) * EggStartupAnimation.CELL_WIDTH - 2.0f;
                    float gy = (row - (GRID_ROWS - 1) * 0.5f) * EggStartupAnimation.CELL_HEIGHT - 2.0f;
                    float sx = centerX + gx * eggScale;
                    float sy = centerY + gy * eggScale;
                    float sizePx = 5.0f * eggScale;

                    float seed = cellNoise(cell);
                    float brightness = Mth.clamp(light[cell] + (seed - 0.5f) * 0.18f, 0.0f, 1.0f);
                    emitGlyphQuad(mesh, sx, sy, sizePx, sizePx, brightness, eggAlpha, atlasW, atlasH, material[cell]);
                }
            }
        }

        private void emitGlyphQuad(BufferBuilder mesh, float sx, float sy, float wPx, float hPx,
                                   float brightness, float alpha, float atlasW, float atlasH, byte mat) {
            int glyph = Math.min(EggStartupAnimation.GLYPH_BITS.length - 1,
                    (int) (brightness * EggStartupAnimation.GLYPH_BITS.length));
            float smoothB = smooth(brightness * 1.35f);
            int r, g, b;
            if (mat == MAT_HAT_RED) {
                // Festive crimson-red ASCII shading matching the egg's depth & highlights
                r = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 148, 255)), 0, 255);
                g = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 22, 108)), 0, 255);
                b = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 34, 120)), 0, 255);
            } else if (mat == MAT_HAT_FUR) {
                // Warm creamy-snow fur brim & pom-pom (contrasts cleanly with the cool silver-blue egg)
                r = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 224, 255)), 0, 255);
                g = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 210, 248)), 0, 255);
                b = Mth.clamp(Math.round(Mth.lerpInt(smoothB, 196, 236)), 0, 255);
            } else {
                int lowR = warmPalette ? 178 : 138;
                int lowG = warmPalette ? 168 : 178;
                int lowB = warmPalette ? 164 : 240;
                r = Mth.clamp(Math.round(Mth.lerpInt(smoothB, lowR, 255)), 0, 255);
                g = Mth.clamp(Math.round(Mth.lerpInt(smoothB, lowG, 255)), 0, 255);
                b = Mth.clamp(Math.round(Mth.lerpInt(smoothB, lowB, 255)), 0, 255);
            }
            int a = Mth.clamp(Math.round((0.76f + brightness * 0.24f) * alpha * 255.0f), 0, 255);

            float u0 = (glyph * EggStartupAnimation.CELL_WIDTH) / atlasW;
            float u1 = (glyph * EggStartupAnimation.CELL_WIDTH + 5.0f) / atlasW;
            float v0 = 0.0f;
            float v1 = 5.0f / atlasH;

            float nx0 = (sx / sw) * 2.0f - 1.0f;
            float nx1 = ((sx + wPx) / sw) * 2.0f - 1.0f;
            float ny0 = 1.0f - (sy / sh) * 2.0f;
            float ny1 = 1.0f - ((sy + hPx) / sh) * 2.0f;

            mesh.addVertex(nx0, ny0, 0.0f).setUv(u0, v0).setColor(r, g, b, a);
            mesh.addVertex(nx0, ny1, 0.0f).setUv(u0, v1).setColor(r, g, b, a);
            mesh.addVertex(nx1, ny1, 0.0f).setUv(u1, v1).setColor(r, g, b, a);
            mesh.addVertex(nx1, ny0, 0.0f).setUv(u1, v0).setColor(r, g, b, a);
        }

        @Override
        public void drawBatch(RenderPass pass) {
            if (!hasData || indexCount <= 0 || vertexBuffer == null) return;
            Minecraft client = Minecraft.getInstance();
            if (client == null) return;
            AbstractTexture texture = client.getTextureManager().getTexture(EggStartupAnimation.GLYPHS);
            if (texture == null) return;
            var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.MENU_GLYPHS));
            pass.setUniform("Sampler0", texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setVertexBuffer(0, vertexBuffer.slice());
            pass.setIndexBuffer(indices.getBuffer(indexCount), indices.type());
            pass.drawIndexed(indexCount, 1, 0, 0, 0);
        }

        @Override
        public void discardBatch() {
            hasData = false;
            indexCount = 0;
        }

        void close() {
            discardBatch();
            if (vertexBuffer != null) {
                vertexBuffer.close();
                vertexBuffer = null;
            }
            if (allocator != null) {
                allocator.close();
                allocator = null;
            }
        }

        private static float cellNoise(int cell) {
            int hash = (cell + 1) * 0x9E3779B9;
            hash = (hash ^ (hash >>> 16)) * 0x85EBCA6B;
            return ((hash ^ (hash >>> 13)) & 0xFFFF) / 65535.0f;
        }
    }
}
