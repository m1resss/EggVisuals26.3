package egg.client.module.misc;

import egg.client.EggClient;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.ButtonSetting;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public class ZakoOptimization extends Module {

    private int tickCounter = 0;

    private static final String[] UNSAFE_FEATURE_NAMES = new String[]{
            "FAST_BLIT",
            "FBO_SHARE",
            "LAZY_CLEAR",
            "HUD_CACHE",
            "GUI_ANIMATED_ITEMS",
            "RENDER_SCALE",
            "IMMEDIATE_RING",
            "RING_ZERO_COPY",
            "LUNAR_MULTIDRAW",
            "FRAME_FENCE",
            "SKIN_ATLAS",
            "PLAYER_LOD",
            "ENTITY_LOD"
    };

    private static final String[] UNSAFE_CONFIG_KEYS = new String[]{
            "hudCache",
            "guiAnimatedItems",
            "fboShare",
            "fastBlit",
            "lazyClear",
            "renderScale",
            "immediateRing",
            "immediateRingForce",
            "ringZeroCopy",
            "lunarMultiDraw",
            "frameFence",
            "skinAtlas",
            "playerLod",
            "entityLod"
    };

    private final ButtonSetting settingsBtn = new ButtonSetting("Настроить", "Открыть панель настроек Zako Optimization", () -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            try {
                Class<?> screenClass = Class.forName("zako.opt.ZakoOptScreen");
                Screen current = mc.gui.screen();
                Constructor<?> ctor = null;
                for (Constructor<?> c : screenClass.getConstructors()) {
                    if (c.getParameterCount() == 1) {
                        ctor = c;
                        break;
                    }
                }
                if (ctor != null) {
                    Screen screen = (Screen) ctor.newInstance(current);
                    mc.gui.setScreen(screen);
                }
            } catch (Throwable t) {
                EggClient.LOGGER.error("[Egg Visual] Failed to open Zako Optimization screen", t);
            }
        }
    });

    public ZakoOptimization() {
        super("Zako Optimization", "Оптимизирует отрисовку сущностей и частиц для повышения частоты кадров", Category.MISC);
        settingsBtn.setVisible(ZakoOptimization::isInstalled);
        addSettings(settingsBtn);
        setEnabled(true);
        sanitizeUnsafeFeatures();
        java.util.concurrent.CompletableFuture.runAsync(this::sanitizeConfigFile);
    }

    private static boolean isInstalled() {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("zakoopt");
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void onEnable() {
        setZakoOptEnabled(true);
        java.util.concurrent.CompletableFuture.runAsync(this::sanitizeConfigFile);
    }

    @Override
    public void onDisable() {
        setZakoOptEnabled(false);
    }

    @Override
    public void onTick(Minecraft mc) {
        tickCounter++;
        if (tickCounter >= 40) {
            tickCounter = 0;
            sanitizeUnsafeFeatures();
        }
    }

    private void sanitizeUnsafeFeatures() {
        try {
            Class<?> featuresClass = Class.forName("zako.opt.feature.Features");
            for (String featName : UNSAFE_FEATURE_NAMES) {
                try {
                    var fField = featuresClass.getField(featName);
                    Object feat = fField.get(null);
                    if (feat != null) {
                        feat.getClass().getField("value").setBoolean(feat, false);
                        feat.getClass().getField("on").setBoolean(feat, false);
                        try {
                            feat.getClass().getField("broken").setBoolean(feat, true);
                        } catch (Throwable ignored) {}
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private void sanitizeConfigFile() {
        List<Path> paths = new ArrayList<>();
        try {
            paths.add(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("zakoopt.json"));
        } catch (Throwable ignored) {}

        paths.add(Path.of("config", "zakoopt.json"));

        for (Path p : paths) {
            try {
                if (Files.exists(p)) {
                    String content = Files.readString(p);
                    String updated = content;
                    for (String key : UNSAFE_CONFIG_KEYS) {
                        updated = updated.replaceAll("\"" + key + "\"\\s*:\\s*true", "\"" + key + "\": false");
                    }
                    if (!updated.equals(content)) {
                        Files.writeString(p, updated);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private void setZakoOptEnabled(boolean enabled) {
        try {
            Class<?> configClass = Class.forName("zako.opt.ZakoOptConfig");
            var field = configClass.getField("enabled");
            field.setBoolean(null, enabled);
            sanitizeUnsafeFeatures();
            var saveMethod = configClass.getMethod("save");
            saveMethod.invoke(null);
            var refreshMethod = configClass.getMethod("refresh");
            refreshMethod.invoke(null);
        } catch (Throwable ignored) {}
    }
}
