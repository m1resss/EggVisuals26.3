package egg.client.compat;

import egg.client.EggClient;
import egg.client.cosmetic.watch.WatchAnimator;
import egg.client.module.render.HMI;
import egg.client.module.render.SwingAnimation;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.function.BooleanSupplier;

public final class PunchyHmi {
    private static boolean registered;

    private PunchyHmi() {
    }

    public static boolean isInstalled() {
        return FabricLoader.getInstance().isModLoaded("punchy");
    }

    public static void register() {
        if (registered || !isInstalled()) {
            return;
        }
        try {
            Class<?> api = Class.forName("punchy.api.PunchyApi");
            BooleanSupplier disabled = () -> {
                HMI module = HMI.getInstance();
                return module == null || !module.isEnabled();
            };
            BooleanSupplier yieldHands = () -> WatchAnimator.getInstance().isActive()
                    || (SwingAnimation.getInstance() != null && SwingAnimation.getInstance().isEnabled());

            api.getMethod("disable", String.class, BooleanSupplier.class)
                    .invoke(null, EggClient.MOD_ID, disabled);
            api.getMethod("useMinecraftHands", String.class, BooleanSupplier.class)
                    .invoke(null, EggClient.MOD_ID, yieldHands);
            registered = true;
            EggClient.LOGGER.info("HMI подключён к API Punchy");
        } catch (ReflectiveOperationException | LinkageError error) {
            EggClient.LOGGER.warn("Не удалось подключить HMI к API установленной версии Punchy", error);
        }
    }

    public static void openSettings() {
        if (!isInstalled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        try {
            Class<?> screenClass = Class.forName("punchy.client.config.PunchyConfigScreen");
            Screen screen = (Screen) screenClass.getConstructor(Screen.class).newInstance(mc.gui.screen());
            mc.gui.setScreen(screen);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            EggClient.LOGGER.warn("Не удалось открыть экран настроек Punchy", error);
        }
    }
}
