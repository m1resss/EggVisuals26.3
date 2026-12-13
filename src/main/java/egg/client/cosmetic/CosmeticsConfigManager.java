package egg.client.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import egg.client.module.cosmetic.CosmeticsModule;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class CosmeticsConfigManager {

    private static final CosmeticsConfigManager INSTANCE = new CosmeticsConfigManager();

    private final List<CosmeticPreset> presets = new ArrayList<>();
    private String currentPresetName = "По умолчанию";

    public static class CosmeticPreset {
        public String name;
        public String wings = "";
        public String backpacks = "";
        public String hats = "";
        public String masks = "";
        public String pets = "";
        public String sword = "";
        public String swordModel = "";
        public String watches = "";

        public CosmeticPreset(String name) {
            this.name = name;
        }

        public int getEquippedCount() {
            int count = 0;
            if (wings != null && !wings.isEmpty()) count++;
            if (backpacks != null && !backpacks.isEmpty()) count++;
            if (hats != null && !hats.isEmpty()) count++;
            if (masks != null && !masks.isEmpty()) count++;
            if (pets != null && !pets.isEmpty()) count++;
            if (sword != null && !sword.isEmpty()) count++;
            if (watches != null && !watches.isEmpty() && !"None".equalsIgnoreCase(watches)) count++;
            return count;
        }
    }

    private CosmeticsConfigManager() {
    }

    public static CosmeticsConfigManager getInstance() {
        return INSTANCE;
    }

    public File getConfigFile() {
        try {
            File dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("eggvisuals").toFile();
            if (!dir.exists()) {
                dir.mkdirs();
            }
            return new File(dir, "cosmetics_presets.json");
        } catch (Throwable ignored) {
            Minecraft mc = Minecraft.getInstance();
            File runDir = (mc != null && mc.gameDirectory != null) ? mc.gameDirectory : new File(".");
            File configsDir = new File(runDir, "configs");
            if (!configsDir.exists()) {
                configsDir.mkdirs();
            }
            return new File(configsDir, "cosmetics_presets.json");
        }
    }

    private File getLegacyConfigFile() {
        Minecraft mc = Minecraft.getInstance();
        File runDir = (mc != null && mc.gameDirectory != null) ? mc.gameDirectory : new File(".");
        return new File(new File(runDir, "configs"), "cosmetics_presets.json");
    }

    public List<CosmeticPreset> getPresets() {
        return this.presets;
    }

    public String getCurrentPresetName() {
        return this.currentPresetName;
    }

    public void setCurrentPresetName(String currentPresetName) {
        this.currentPresetName = currentPresetName;
        saveConfig();
    }

    public void saveCurrentAsPreset(String name) {
        if (name == null || name.trim().isEmpty()) {
            name = "Пресет " + (this.presets.size() + 1);
        }
        name = name.trim();

        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null) return;

        CosmeticPreset target = null;
        for (CosmeticPreset p : this.presets) {
            if (p.name.equalsIgnoreCase(name)) {
                target = p;
                break;
            }
        }
        if (target == null) {
            target = new CosmeticPreset(name);
            this.presets.add(target);
        }

        target.wings = mod.selected("wings");
        target.backpacks = mod.selected("backpacks");
        target.hats = mod.selected("hats");
        target.masks = mod.selected("masks");
        target.pets = mod.selected("pets");
        target.sword = mod.selectedSword();
        target.swordModel = mod.selectedSwordModel();
        target.watches = mod.getSelectedWatch();

        this.currentPresetName = name;
        saveConfig();
    }

    public void applyPreset(CosmeticPreset preset) {
        if (preset == null) return;
        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null) return;

        this.currentPresetName = preset.name;
        mod.select("wings", preset.wings);
        mod.select("backpacks", preset.backpacks);
        mod.select("hats", preset.hats);
        mod.select("masks", preset.masks);
        mod.select("pets", preset.pets);
        mod.selectSword(preset.sword, preset.swordModel);
        mod.setSelectedWatch(preset.watches);

        saveConfig();
    }

    public void deletePreset(CosmeticPreset preset) {
        if (preset == null) return;
        this.presets.remove(preset);
        if (this.currentPresetName.equalsIgnoreCase(preset.name)) {
            this.currentPresetName = this.presets.isEmpty() ? "По умолчанию" : this.presets.get(0).name;
        }
        saveConfig();
    }

    public void clearEquipped() {
        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod != null) {
            mod.clearAll();
        }
        this.currentPresetName = "По умолчанию";
        saveConfig();
    }

    public void loadConfig() {
        File fileToRead = getConfigFile();
        if (!fileToRead.exists()) {
            File legacy = getLegacyConfigFile();
            if (legacy.exists()) {
                fileToRead = legacy;
            } else {
                return;
            }
        }

        try (FileReader reader = new FileReader(fileToRead, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();

            CosmeticsModule mod = CosmeticsModule.getInstance();

            if (json.has("current_preset")) {
                this.currentPresetName = json.get("current_preset").getAsString();
            }

            if (mod != null && json.has("equipped")) {
                JsonObject eq = json.getAsJsonObject("equipped");
                if (eq.has("wings")) mod.select("wings", eq.get("wings").getAsString());
                if (eq.has("backpacks")) mod.select("backpacks", eq.get("backpacks").getAsString());
                if (eq.has("hats")) mod.select("hats", eq.get("hats").getAsString());
                if (eq.has("masks")) mod.select("masks", eq.get("masks").getAsString());
                if (eq.has("pets")) mod.select("pets", eq.get("pets").getAsString());

                String sw = eq.has("sword") ? eq.get("sword").getAsString() : "";
                String swM = eq.has("sword_model") ? eq.get("sword_model").getAsString() : "";
                mod.selectSword(sw, swM);
                if (eq.has("watches")) mod.setSelectedWatch(eq.get("watches").getAsString());
            }

            this.presets.clear();
            if (json.has("presets") && json.get("presets").isJsonArray()) {
                JsonArray arr = json.getAsJsonArray("presets");
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    String name = obj.has("name") ? obj.get("name").getAsString() : "Пресет";
                    CosmeticPreset preset = new CosmeticPreset(name);
                    if (obj.has("wings")) preset.wings = obj.get("wings").getAsString();
                    if (obj.has("backpacks")) preset.backpacks = obj.get("backpacks").getAsString();
                    if (obj.has("hats")) preset.hats = obj.get("hats").getAsString();
                    if (obj.has("masks")) preset.masks = obj.get("masks").getAsString();
                    if (obj.has("pets")) preset.pets = obj.get("pets").getAsString();
                    if (obj.has("sword")) preset.sword = obj.get("sword").getAsString();
                    if (obj.has("sword_model")) preset.swordModel = obj.get("sword_model").getAsString();
                    if (obj.has("watches")) preset.watches = obj.get("watches").getAsString();
                    this.presets.add(preset);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public void saveConfig() {
        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null) return;

        JsonObject json = new JsonObject();
        json.addProperty("current_preset", this.currentPresetName);

        JsonObject eq = new JsonObject();
        eq.addProperty("wings", mod.selected("wings"));
        eq.addProperty("backpacks", mod.selected("backpacks"));
        eq.addProperty("hats", mod.selected("hats"));
        eq.addProperty("masks", mod.selected("masks"));
        eq.addProperty("pets", mod.selected("pets"));
        eq.addProperty("sword", mod.selectedSword());
        eq.addProperty("sword_model", mod.selectedSwordModel());
        eq.addProperty("watches", mod.getSelectedWatch());
        json.add("equipped", eq);

        JsonArray arr = new JsonArray();
        for (CosmeticPreset p : this.presets) {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", p.name);
            obj.addProperty("wings", p.wings);
            obj.addProperty("backpacks", p.backpacks);
            obj.addProperty("hats", p.hats);
            obj.addProperty("masks", p.masks);
            obj.addProperty("pets", p.pets);
            obj.addProperty("sword", p.sword);
            obj.addProperty("sword_model", p.swordModel);
            obj.addProperty("watches", p.watches);
            arr.add(obj);
        }
        json.add("presets", arr);

        String jsonString = json.toString();

        try (FileWriter writer = new FileWriter(getConfigFile(), StandardCharsets.UTF_8)) {
            writer.write(jsonString);
        } catch (Throwable ignored) {
        }
    }
}
