package egg.client.config;

import com.google.gson.*;
import egg.client.EggClient;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.misc.ClientSettings;
import egg.client.module.setting.*;
import egg.client.util.InputAccess;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;

import java.io.File;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ConfigManager {
    private static final String KEY_FORMAT = "sdl-scancode";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File CONFIG_DIR;
    private static final File ACTIVE_CONFIG_FILE;
    private static boolean loaded;
    private static String currentConfig = "test1";

    private static final ScheduledExecutorService AUTOSAVE_EXECUTOR = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Egg-Config-AutoSave");
        t.setDaemon(true);
        return t;
    });

    static {
        Path gameDir = FabricLoader.getInstance().getGameDir();
        CONFIG_DIR = gameDir.resolve("egg").resolve("configs").toFile();
        if (!CONFIG_DIR.exists()) {
            CONFIG_DIR.mkdirs();
        }
        ACTIVE_CONFIG_FILE = new File(CONFIG_DIR, "active_config.txt");

        File defaultFile = new File(CONFIG_DIR, "default.json");
        if (!defaultFile.exists()) {
            File legacyFile = FabricLoader.getInstance().getConfigDir().resolve("egg_client.json").toFile();
            if (legacyFile.exists()) {
                try {
                    java.nio.file.Files.copy(legacyFile.toPath(), defaultFile.toPath());
                    EggClient.LOGGER.info("[Egg Visual] Migrated legacy egg_client.json to egg/configs/default.json");
                } catch (Exception e) {
                    EggClient.LOGGER.error("[Egg Visual] Failed to migrate legacy config", e);
                }
            } else {
                try (java.io.InputStream in = ConfigManager.class.getResourceAsStream("/assets/egg/default_config.json")) {
                    if (in != null) {
                        java.nio.file.Files.copy(in, defaultFile.toPath());
                        File test1File = new File(CONFIG_DIR, "test1.json");
                        if (!test1File.exists()) {
                            java.nio.file.Files.copy(defaultFile.toPath(), test1File.toPath());
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        if (ACTIVE_CONFIG_FILE.exists()) {
            try {
                String saved = java.nio.file.Files.readString(ACTIVE_CONFIG_FILE.toPath()).trim();
                if (!saved.isEmpty() && getConfigFile(saved).exists()) {
                    currentConfig = saved;
                }
            } catch (Exception ignored) {}
        } else if (new File(CONFIG_DIR, "test1.json").exists()) {
            currentConfig = "test1";
        } else if (new File(CONFIG_DIR, "default.json").exists()) {
            currentConfig = "default";
        }

        AUTOSAVE_EXECUTOR.scheduleAtFixedRate(() -> {
            try {
                save();
                EggClient.LOGGER.info("[Egg Visual] Config autosaved: " + currentConfig);
            } catch (Throwable t) {
                EggClient.LOGGER.error("[Egg Visual] Background autosave failed", t);
            }
        }, 2, 2, TimeUnit.MINUTES);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                save();
                egg.client.inventory.InventoryLayoutManager.getInstance().save();
            } catch (Throwable ignored) {}
        }, "Egg-Config-ShutdownSave"));
    }

    private static void persistActiveConfig(String name) {
        try {
            if (!CONFIG_DIR.exists()) {
                CONFIG_DIR.mkdirs();
            }
            java.nio.file.Files.writeString(ACTIVE_CONFIG_FILE.toPath(), name);
        } catch (Exception ignored) {}
    }

    public static File getConfigDir() {
        if (!CONFIG_DIR.exists()) {
            CONFIG_DIR.mkdirs();
        }
        return CONFIG_DIR;
    }

    public static String getCurrentConfig() {
        return currentConfig;
    }

    public static String sanitizeName(String name) {
        if (name == null) return "";
        String cleaned = name.trim().replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "");
        while (cleaned.startsWith(".") || cleaned.startsWith(" ")) {
            cleaned = cleaned.substring(1);
        }
        while (cleaned.endsWith(".") || cleaned.endsWith(" ")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned;
    }

    public static File getConfigFile(String name) {
        String clean = sanitizeName(name);
        if (clean.isEmpty()) clean = "default";
        return new File(getConfigDir(), clean + ".json");
    }

    public static boolean exists(String name) {
        String clean = sanitizeName(name);
        return !clean.isEmpty() && getConfigFile(clean).exists();
    }

    public static synchronized boolean save() {
        return loaded && save(currentConfig);
    }

    public static synchronized boolean save(String name) {
        if (name == null || name.trim().isEmpty()) {
            name = currentConfig;
        }
        String cleanName = sanitizeName(name);
        if (cleanName.isEmpty()) cleanName = "default";

        File file = getConfigFile(cleanName);
        if (!loaded && file.exists()) return false;
        try {
            JsonObject root = new JsonObject();
            JsonObject modulesObj = new JsonObject();

            for (Module m : ModuleManager.getInstance().getModules()) {
                JsonObject mObj = new JsonObject();
                mObj.addProperty("enabled", m.isEnabled());
                mObj.addProperty("favorite", m.isFavorite());
                mObj.addProperty("key", m.getKey());

                JsonObject settingsObj = new JsonObject();
                for (Setting s : m.getSettings()) {
                    if (s instanceof BooleanSetting b) {
                        settingsObj.addProperty(s.getName(), b.get());
                    } else if (s instanceof SliderSetting sl) {
                        settingsObj.addProperty(s.getName(), sl.get());
                    } else if (s instanceof ModeSetting md) {
                        settingsObj.addProperty(s.getName(), md.get());
                    } else if (s instanceof ColorSetting cs) {
                        settingsObj.addProperty(s.getName(), cs.get());
                    } else if (s instanceof StringSetting ss) {
                        settingsObj.addProperty(s.getName(), ss.get());
                    } else if (s instanceof BindSetting bs) {
                        settingsObj.addProperty(s.getName(), bs.getKey());
                    }
                }
                mObj.add("settings", settingsObj);
                modulesObj.add(m.getName(), mObj);
            }

            root.addProperty("keyFormat", KEY_FORMAT);
            root.add("modules", modulesObj);

            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }

            Path target = file.toPath();
            Path pending = Files.createTempFile(target.getParent(), cleanName + "-", ".tmp");
            try {
                Files.writeString(pending, GSON.toJson(root));
                if (Files.exists(target) && Files.mismatch(target, pending) == -1) {
                    currentConfig = cleanName;
                    persistActiveConfig(cleanName);
                    return true;
                }
                if (Files.exists(target)) Files.copy(target, target.resolveSibling(file.getName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(pending);
            }
            loaded = true;
            currentConfig = cleanName;
            persistActiveConfig(cleanName);
            return true;
        } catch (Exception e) {
            EggClient.LOGGER.error("[Egg Visual] Failed to save config: " + file.getName(), e);
            return false;
        }
    }

    private static boolean usesLegacyGlfwKeys(JsonObject modules) {
        ClientSettings clientSettings = ModuleManager.getInstance().getModule(ClientSettings.class);
        if (clientSettings == null) return false;
        JsonElement module = modules.get(clientSettings.getName());
        if (module == null || !module.isJsonObject()) return false;
        JsonElement values = module.getAsJsonObject().get("settings");
        if (values == null || !values.isJsonObject()) return false;
        JsonElement openKey = values.getAsJsonObject().get(clientSettings.getOpenKeySetting().getName());
        return openKey instanceof JsonPrimitive key && key.isNumber() && InputAccess.isLegacyGlfwKey(key.getAsInt());
    }

    private static int readKey(JsonElement value, boolean unmarkedKeys, boolean legacyGlfwKeys) {
        int key = value.getAsInt();
        return legacyGlfwKeys || (unmarkedKeys && InputAccess.isLegacyGlfwKey(key))
                ? InputAccess.fromGlfwKey(key)
                : key;
    }

    public static synchronized boolean load() {
        return load(currentConfig);
    }

    public static synchronized boolean load(String name) {
        if (name == null || name.trim().isEmpty()) {
            name = currentConfig;
        }
        String cleanName = sanitizeName(name);
        if (cleanName.isEmpty()) cleanName = "default";

        File file = getConfigFile(cleanName);
        if (!file.exists()) {

            if (!cleanName.equals("default")) {
                return false;
            }
            return false;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (!root.has("modules") || !root.get("modules").isJsonObject()) return false;
            loaded = false;
            JsonObject modulesObj = root.getAsJsonObject("modules");
            boolean unmarkedKeys = !new JsonPrimitive(KEY_FORMAT).equals(root.get("keyFormat"));
            boolean legacyGlfwKeys = unmarkedKeys && usesLegacyGlfwKeys(modulesObj);
            for (Module m : ModuleManager.getInstance().getModules()) {
                if (modulesObj.has(m.getName())) {
                    JsonObject mObj = modulesObj.getAsJsonObject(m.getName());
                    if (mObj.has("favorite")) {
                        m.setFavorite(mObj.get("favorite").getAsBoolean());
                    }
                    if (mObj.has("enabled")) {
                        m.setEnabled(mObj.get("enabled").getAsBoolean());
                    }
                    if (mObj.has("key")) {
                        m.setKey(readKey(mObj.get("key"), unmarkedKeys, legacyGlfwKeys));
                    }
                    if (mObj.has("settings")) {
                        JsonObject settingsObj = mObj.getAsJsonObject("settings");
                        for (Setting s : m.getSettings()) {
                            if (settingsObj.has(s.getName())) {
                                JsonElement el = settingsObj.get(s.getName());
                                if (s instanceof BooleanSetting b && el.isJsonPrimitive()) {
                                    b.set(el.getAsBoolean());
                                } else if (s instanceof SliderSetting sl && el.isJsonPrimitive()) {
                                    sl.set(el.getAsDouble());
                                } else if (s instanceof ModeSetting md && el.isJsonPrimitive()) {
                                    md.set(el.getAsString());
                                } else if (s instanceof ColorSetting cs && el.isJsonPrimitive()) {
                                    cs.set(el.getAsInt());
                                } else if (s instanceof StringSetting ss && el.isJsonPrimitive()) {
                                    ss.set(el.getAsString());
                                } else if (s instanceof BindSetting bs && el.isJsonPrimitive()) {
                                    bs.setKey(readKey(el, unmarkedKeys, legacyGlfwKeys));
                                }
                            }
                        }
                    }
                }
            }

            loaded = true;
            currentConfig = cleanName;
            persistActiveConfig(cleanName);
            try {
                egg.client.inventory.InventoryLayoutManager.getInstance().load();
                egg.client.module.player.InventorySorter.getInstance().updatePresetModes();
            } catch (Throwable ignored) {}
            return true;
        } catch (Exception e) {
            EggClient.LOGGER.error("[Egg Visual] Failed to load config: " + file.getName(), e);
            return false;
        }
    }

    public static synchronized boolean createNew(String name) {
        String cleanName = sanitizeName(name);
        if (cleanName.isEmpty() || getConfigFile(cleanName).exists()) {
            return false;
        }
        return save(cleanName);
    }

    public static synchronized boolean rename(String oldName, String newName) {
        String oldClean = sanitizeName(oldName);
        String newClean = sanitizeName(newName);
        if (oldClean.isEmpty() || newClean.isEmpty()) return false;
        if (oldClean.equals(newClean)) return true;

        File oldFile = getConfigFile(oldClean);
        File newFile = getConfigFile(newClean);
        if (!oldFile.exists() || newFile.exists()) return false;

        try {
            Files.move(oldFile.toPath(), newFile.toPath());
            Files.deleteIfExists(oldFile.toPath().resolveSibling(oldFile.getName() + ".bak"));
            if (oldClean.equals(currentConfig)) {
                currentConfig = newClean;
                persistActiveConfig(newClean);
            }
            return true;
        } catch (Exception e) {
            EggClient.LOGGER.error("[Egg Visual] Failed to rename config: " + oldClean + " -> " + newClean, e);
            return false;
        }
    }

    public static synchronized boolean delete(String name) {
        if (name == null || name.trim().isEmpty()) return false;
        String cleanName = sanitizeName(name);
        if (cleanName.isEmpty()) return false;
        File file = getConfigFile(cleanName);
        if (file.exists()) {
            boolean deleted = file.delete();
            try {
                Files.deleteIfExists(file.toPath().resolveSibling(file.getName() + ".bak"));
            } catch (Exception ignored) {}
            if (deleted && cleanName.equals(currentConfig)) {
                List<String> remaining = getConfigs();
                if (!remaining.isEmpty()) {
                    currentConfig = remaining.contains("test1") ? "test1" : (remaining.contains("default") ? "default" : remaining.get(0));
                } else {
                    currentConfig = "default";
                }
                persistActiveConfig(currentConfig);
            }
            return deleted;
        }
        return false;
    }

    public record ConfigMeta(String name, int enabledModules, long lastModifiedMillis) {}

    public static List<ConfigMeta> getConfigMetas() {
        List<ConfigMeta> result = new ArrayList<>();
        for (String name : getConfigs()) {
            File file = getConfigFile(name);
            int enabledCount = 0;
            try (FileReader reader = new FileReader(file)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                if (root.has("modules") && root.get("modules").isJsonObject()) {
                    JsonObject modulesObj = root.getAsJsonObject("modules");
                    for (String key : modulesObj.keySet()) {
                        JsonElement el = modulesObj.get(key);
                        if (el.isJsonObject() && el.getAsJsonObject().has("enabled")
                                && el.getAsJsonObject().get("enabled").getAsBoolean()) {
                            enabledCount++;
                        }
                    }
                }
            } catch (Exception ignored) {}
            result.add(new ConfigMeta(name, enabledCount, file.lastModified()));
        }
        return result;
    }

    public static List<String> getConfigs() {
        List<String> list = new ArrayList<>();
        File dir = getConfigDir();
        File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".json"));
        if (files != null) {
            Arrays.sort(files);
            for (File f : files) {
                String n = f.getName();
                list.add(n.substring(0, n.length() - 5));
            }
        }
        return list;
    }

    public static void openConfigDir() {
        File dir = getConfigDir();
        try {
            org.lwjgl.sdl.SDLMisc.SDL_OpenURL(dir.toURI().toASCIIString());
        } catch (Throwable t) {
            try {
                if (java.awt.Desktop.isDesktopSupported()) {
                    java.awt.Desktop.getDesktop().open(dir);
                }
            } catch (Throwable ignored) {}
        }
    }
}
