package egg.client.module.misc;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.cosmetic.CosmeticsModule;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public class Globals extends Module {
    private static Globals instance;

    private final BooleanSetting showSelf = new BooleanSetting("Отображать себе", true, "Отображать яйцо перед своим ником");
    private final BooleanSetting inTab = new BooleanSetting("В табе", true, "Отображать яйцо перед никами в табе");
    private final BooleanSetting inNametag = new BooleanSetting("Над головой", true, "Отображать яйцо в неймтегах над головой");
    private final ModeSetting iconPosition = new ModeSetting("Позиция яйца", "Перед ником", "Где отображать значок яйца", "Перед ником", "В начале строки");
    private final BooleanSetting dynamicCape = new BooleanSetting("Dynamic Cape", false,
            "Носить плащ Egg Visuals и видеть плащи других пользователей Globals");
    private final BooleanSetting cosmetics = new BooleanSetting("Косметика", true, "Отображать косметику других пользователей Egg Visuals");

    private final GlobalsNetClient netClient;

    private final Map<String, Long> peersByName = new ConcurrentHashMap<>();
    private final Map<UUID, Long> peersByUuid = new ConcurrentHashMap<>();
    private final Map<String, Map<String, String>> peerCosmeticsByName = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, String>> peerCosmeticsByUuid = new ConcurrentHashMap<>();

    private String lastKnownServer = "";
    private long lastLocalShareTime = 0L;
    private final AtomicBoolean syncingLocalShare = new AtomicBoolean(false);
    private static final Gson GSON = new Gson();

    public Globals() {
        super("Globals", "Показывает значок перед никами других пользователей и их украшения", Category.MISC);
        instance = this;
        this.netClient = new GlobalsNetClient(this);
        addSettings(showSelf, inTab, inNametag, iconPosition, cosmetics, dynamicCape);
    }

    public static Globals getInstance() {
        return instance;
    }

    public boolean isShowSelf() {
        return showSelf.get();
    }

    public boolean isInTab() {
        return inTab.get();
    }

    public boolean isInNametag() {
        return inNametag.get();
    }

    public String getIconPosition() {
        return iconPosition.get();
    }

    public boolean hasDynamicCape() {
        return isEnabled() && dynamicCape.get();
    }

    public static boolean wearsCape(Player player) {
        Globals g = getInstance();
        if (g == null || !g.hasDynamicCape() || player.isInvisible() || player.isSpectator()
                || player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(net.minecraft.world.item.Items.ELYTRA)) return false;
        return player == Minecraft.getInstance().player
                || (isEggUser(player) && "1".equals(getPlayerCosmetics(player).get("cape")));
    }

    public boolean isCosmeticsEnabled() {
        return cosmetics.get();
    }

    @Override
    public void onEnable() {
        super.onEnable();
        this.netClient.start();
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.netClient.stop();
        this.peersByName.clear();
        this.peersByUuid.clear();
        this.peerCosmeticsByName.clear();
        this.peerCosmeticsByUuid.clear();
    }

    @Override
    public void onTick(Minecraft client) {
        onTick();
    }

    public void onTick() {
        if (!isEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        String currentServer = "singleplayer";
        if (mc.level != null && !mc.isLocalServer() && mc.getCurrentServer() != null) {
            currentServer = mc.getCurrentServer().ip;
        } else if (mc.getSingleplayerServer() != null) {
            currentServer = "lan";
        }

        if (!currentServer.equals(this.lastKnownServer)) {
            this.lastKnownServer = currentServer;
            this.peersByName.clear();
            this.peersByUuid.clear();
            this.peerCosmeticsByName.clear();
            this.peerCosmeticsByUuid.clear();
            this.netClient.updateServer(currentServer);
        }

        long now = System.currentTimeMillis();
        if (now - this.lastLocalShareTime > 1000L) {
            this.lastLocalShareTime = now;
            if (this.syncingLocalShare.compareAndSet(false, true)) {
                String myName = mc.player.getScoreboardName().toLowerCase(Locale.ROOT);
                String myUuid = mc.player.getStringUUID();
                File runDir = mc.gameDirectory;
                CosmeticsModule mod = CosmeticsModule.getInstance();
                JsonObject cObj = new JsonObject();
                if (mod != null && mod.isEnabled() && isCosmeticsEnabled()) {
                    cObj.addProperty("wings", mod.getSelectedWingId());
                    cObj.addProperty("backpacks", mod.getSelectedBackpackId());
                    cObj.addProperty("hats", mod.getSelectedHatId());
                    cObj.addProperty("masks", mod.getSelectedMaskId());
                    cObj.addProperty("pets", mod.getSelectedPetId());
                    cObj.addProperty("sword", mod.selectedSword());
                }
                cObj.addProperty("cape", hasDynamicCape() ? "1" : "0");
                final JsonObject finalCObj = cObj;
                CompletableFuture.runAsync(() -> {
                    try {
                        syncLocalShareAsync(runDir, myName, myUuid, finalCObj, now);
                    } finally {
                        this.syncingLocalShare.set(false);
                    }
                });
            }
        }

        this.peersByName.entrySet().removeIf(entry -> {
            boolean expired = (now - entry.getValue() > 35000L);
            if (expired) {
                this.peerCosmeticsByName.remove(entry.getKey());
            }
            return expired;
        });
        this.peersByUuid.entrySet().removeIf(entry -> {
            boolean expired = (now - entry.getValue() > 35000L);
            if (expired) {
                this.peerCosmeticsByUuid.remove(entry.getKey());
            }
            return expired;
        });
    }

    private void syncLocalShareAsync(File runDirectory, String myName, String myUuid, JsonObject selfCosmetics, long now) {
        try {
            List<File> shareFiles = new ArrayList<>();
            try {
                File cfgDir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("eggvisuals").toFile();
                if (cfgDir.exists() || cfgDir.mkdirs()) {
                    shareFiles.add(new File(cfgDir, "egg_globals_share.json"));
                }
            } catch (Throwable ignored) {
            }
            if (shareFiles.isEmpty() && runDirectory != null) {
                shareFiles.add(new File(runDirectory, "egg_globals_share.json"));
            }

            JsonObject mergedRoot = new JsonObject();
            for (File file : shareFiles) {
                if (file.exists()) {
                    try {
                        String content = Files.readString(file.toPath());
                        var elem = JsonParser.parseString(content);
                        if (elem.isJsonObject()) {
                            JsonObject obj = elem.getAsJsonObject();
                            for (var entry : obj.entrySet()) {
                                mergedRoot.add(entry.getKey(), entry.getValue());
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            JsonObject selfObj = new JsonObject();
            selfObj.addProperty("uuid", myUuid);
            selfObj.addProperty("time", now);
            if (selfCosmetics != null) {
                selfObj.add("cosmetics", selfCosmetics);
            }
            mergedRoot.add(myName, selfObj);

            for (var entry : mergedRoot.entrySet()) {
                String peerName = entry.getKey().toLowerCase(Locale.ROOT);
                if (peerName.equals(myName)) continue;

                if (entry.getValue().isJsonObject()) {
                    JsonObject pObj = entry.getValue().getAsJsonObject();
                    long pTime = pObj.has("time") ? pObj.get("time").getAsLong() : 0L;
                    if (now - pTime < 25000L) {
                        this.peersByName.put(peerName, now);
                        UUID pUuid = null;
                        if (pObj.has("uuid")) {
                            try {
                                pUuid = UUID.fromString(pObj.get("uuid").getAsString());
                                this.peersByUuid.put(pUuid, now);
                            } catch (Exception ignored) {
                            }
                        }
                        if (pObj.has("cosmetics") && pObj.get("cosmetics").isJsonObject()) {
                            JsonObject cos = pObj.getAsJsonObject("cosmetics");
                            Map<String, String> cMap = new HashMap<>();
                            for (var cEntry : cos.entrySet()) {
                                cMap.put(cEntry.getKey(), cEntry.getValue().getAsString());
                            }
                            this.peerCosmeticsByName.put(peerName, cMap);
                            if (pUuid != null) {
                                this.peerCosmeticsByUuid.put(pUuid, cMap);
                            }
                        }
                    }
                }
            }

            String jsonStr = GSON.toJson(mergedRoot);
            for (File file : shareFiles) {
                try {
                    Files.writeString(file.toPath(), jsonStr);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void onMessageReceived(String topic, String payload) {
        if (!isEnabled() || payload == null || payload.trim().isEmpty()) return;

        try {
            String[] parts = payload.split(":", -1);
            if (parts.length >= 2) {
                String name = parts[0].trim().toLowerCase(Locale.ROOT);
                String uuidStr = parts[1].trim();

                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && name.equalsIgnoreCase(mc.player.getScoreboardName())) {
                    return;
                }

                long now = System.currentTimeMillis();
                this.peersByName.put(name, now);

                UUID peerUuid = null;
                try {
                    peerUuid = UUID.fromString(uuidStr);
                    this.peersByUuid.put(peerUuid, now);
                } catch (Exception ignored) {
                }

                if (parts.length >= 5) {
                    String cData = parts[4].trim();
                    if (!cData.isEmpty()) {
                        String[] cParts = cData.split(";", -1);
                        Map<String, String> map = new HashMap<>();
                        if (cParts.length > 0 && !cParts[0].isEmpty()) map.put("wings", cParts[0]);
                        if (cParts.length > 1 && !cParts[1].isEmpty()) map.put("backpacks", cParts[1]);
                        if (cParts.length > 2 && !cParts[2].isEmpty()) map.put("hats", cParts[2]);
                        if (cParts.length > 3 && !cParts[3].isEmpty()) map.put("masks", cParts[3]);
                        if (cParts.length > 4 && !cParts[4].isEmpty()) map.put("pets", cParts[4]);
                        if (cParts.length > 5 && !cParts[5].isEmpty()) map.put("sword", cParts[5]);
                        if (cParts.length > 6 && "1".equals(cParts[6])) map.put("cape", "1");
                        this.peerCosmeticsByName.put(name, map);
                        if (peerUuid != null) {
                            this.peerCosmeticsByUuid.put(peerUuid, map);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean containsUsername(String text, String username) {
        if (text == null || username == null || username.isEmpty()) return false;
        int idx = text.indexOf(username);
        while (idx >= 0) {
            boolean startOk = (idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1)));
            int endIdx = idx + username.length();
            boolean endOk = (endIdx == text.length() || !Character.isLetterOrDigit(text.charAt(endIdx)));
            if (startOk && endOk) {
                return true;
            }
            idx = text.indexOf(username, idx + 1);
        }
        return false;
    }

    public static boolean isEggUser(PlayerInfo entry) {
        Globals g = getInstance();
        if (g == null || !g.isEnabled() || entry == null) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && entry.getProfile() != null) {
            if (mc.player.getUUID().equals(entry.getProfile().id()) ||
                    mc.player.getScoreboardName().equalsIgnoreCase(entry.getProfile().name())) {
                return g.showSelf.get();
            }
        }

        if (entry.getProfile() != null) {
            String name = entry.getProfile().name();
            if (name != null && g.peersByName.containsKey(name.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
            UUID uuid = entry.getProfile().id();
            if (uuid != null && g.peersByUuid.containsKey(uuid)) {
                return true;
            }
        }

        if (entry.getTabListDisplayName() != null) {
            String text = entry.getTabListDisplayName().getString().toLowerCase(Locale.ROOT);
            for (String peerName : g.peersByName.keySet()) {
                if (containsUsername(text, peerName)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean isEggUser(Entity entity) {
        Globals g = getInstance();
        if (g == null || !g.isEnabled()) return false;
        if (!(entity instanceof Player player)) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (player == mc.player || player.getUUID().equals(mc.player.getUUID()))) {
            return g.showSelf.get();
        }

        String name = player.getScoreboardName();
        if (name != null && g.peersByName.containsKey(name.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (player.getName() != null && g.peersByName.containsKey(player.getName().getString().trim().toLowerCase(Locale.ROOT))) {
            return true;
        }

        if (player.getUUID() != null && g.peersByUuid.containsKey(player.getUUID())) {
            return true;
        }

        return false;
    }

    public static boolean isEggUser(AvatarRenderState state) {
        Globals g = getInstance();
        if (g == null || !g.isEnabled() || state == null) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && state.id == mc.player.getId()) {
            return g.showSelf.get();
        }

        if (mc.level != null) {
            Entity ent = mc.level.getEntity(state.id);
            if (ent instanceof Player player) {
                return isEggUser(player);
            }
        }

        if (state.scoreText != null) {
            String raw = state.scoreText.getString().trim().toLowerCase(Locale.ROOT);
            if (raw.startsWith("🥚")) raw = raw.substring(1).trim();
            if (mc.player != null && raw.equalsIgnoreCase(mc.player.getScoreboardName())) {
                return g.showSelf.get();
            }
            if (g.peersByName.containsKey(raw)) {
                return true;
            }
            for (String peerName : g.peersByName.keySet()) {
                if (containsUsername(raw, peerName)) {
                    return true;
                }
            }
        }
        if (state.nameTag != null) {
            String raw = state.nameTag.getString().trim().toLowerCase(Locale.ROOT);
            if (raw.startsWith("🥚")) raw = raw.substring(1).trim();
            if (mc.player != null && (raw.equalsIgnoreCase(mc.player.getScoreboardName()) || containsUsername(raw, mc.player.getScoreboardName().toLowerCase(Locale.ROOT)))) {
                return g.showSelf.get();
            }
            if (g.peersByName.containsKey(raw)) {
                return true;
            }
            for (String peerName : g.peersByName.keySet()) {
                if (containsUsername(raw, peerName)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static String extractCleanName(AvatarRenderState state) {
        if (state == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && state.id == mc.player.getId()) {
            return mc.player.getScoreboardName();
        }
        if (mc.level != null) {
            Entity ent = mc.level.getEntity(state.id);
            if (ent instanceof Player player) {
                return player.getScoreboardName();
            }
        }
        if (state.scoreText != null) {
            String raw = state.scoreText.getString().trim();
            if (raw.startsWith("🥚")) raw = raw.substring(1).trim();
            return raw;
        }
        return null;
    }

    public Component formatPlayerName(Component original, String cleanName) {
        if (original == null) return null;
        if (original.getString().contains("🥚")) {
            return original;
        }

        String pos = iconPosition.get();
        if ("В начале строки".equalsIgnoreCase(pos) || cleanName == null || cleanName.trim().isEmpty()) {
            return Component.empty().append(Component.literal("§f🥚§r ")).append(original);
        }

        String fullStr = original.getString();
        String lowerFull = fullStr.toLowerCase(Locale.ROOT);
        String lowerTarget = cleanName.trim().toLowerCase(Locale.ROOT);
        int targetIdx = lowerFull.indexOf(lowerTarget);
        if (targetIdx < 0) {
            return Component.empty().append(Component.literal("§f🥚§r ")).append(original);
        }

        boolean needLeadingSpace = targetIdx > 0 && fullStr.charAt(targetIdx - 1) != ' ';
        String eggStr = needLeadingSpace ? " §f🥚§r " : "§f🥚§r ";

        boolean[] inserted = new boolean[]{false};
        Component formatted = insertEggBeforeTarget(original, lowerTarget, eggStr, inserted);
        if (inserted[0] && formatted != null && formatted.getString().contains("🥚")) {
            return formatted;
        }

        return Component.empty().append(Component.literal(eggStr)).append(original);
    }

    private Component insertEggBeforeTarget(Component node, String lowerTarget, String eggStr, boolean[] inserted) {
        if (inserted[0]) {
            return node;
        }

        ComponentContents content = node.getContents();
        if (content instanceof PlainTextContents pt) {
            String str = pt.text();
            String lower = str.toLowerCase(Locale.ROOT);
            int idx = lower.indexOf(lowerTarget);
            if (idx >= 0) {
                inserted[0] = true;
                String before = str.substring(0, idx);
                String matched = str.substring(idx, idx + lowerTarget.length());
                String after = str.substring(idx + lowerTarget.length());

                MutableComponent result = Component.empty();
                if (!before.isEmpty()) {
                    result.append(Component.literal(before).setStyle(node.getStyle()));
                }
                result.append(Component.literal(eggStr));
                result.append(Component.literal(matched).setStyle(node.getStyle()));
                if (!after.isEmpty()) {
                    result.append(Component.literal(after).setStyle(node.getStyle()));
                }
                for (Component sibling : node.getSiblings()) {
                    result.append(sibling);
                }
                return result;
            }
        }

        MutableComponent copy = node.plainCopy().setStyle(node.getStyle());
        for (Component sibling : node.getSiblings()) {
            copy.append(insertEggBeforeTarget(sibling, lowerTarget, eggStr, inserted));
        }
        return copy;
    }

    public static Map<String, String> getPlayerCosmetics(Player player) {
        Globals g = getInstance();
        if (g == null || !g.isEnabled() || player == null) return Collections.emptyMap();

        if (player.getUUID() != null) {
            Map<String, String> byUuid = g.peerCosmeticsByUuid.get(player.getUUID());
            if (byUuid != null && !byUuid.isEmpty()) return byUuid;
        }

        String name = player.getScoreboardName();
        if (name != null) {
            Map<String, String> known = g.peerCosmeticsByName.get(name.trim().toLowerCase(Locale.ROOT));
            if (known != null && !known.isEmpty()) {
                return known;
            }
        }

        return Collections.emptyMap();
    }

    public static Map<String, String> getPlayerCosmetics(AvatarRenderState state) {
        Globals g = getInstance();
        if (g == null || !g.isEnabled() || state == null) return Collections.emptyMap();

        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            Entity ent = mc.level.getEntity(state.id);
            if (ent instanceof Player player) {
                return getPlayerCosmetics(player);
            }
        }

        if (state.scoreText != null) {
            String raw = state.scoreText.getString().trim().toLowerCase(Locale.ROOT);
            if (raw.startsWith("🥚")) raw = raw.substring(1).trim();
            Map<String, String> known = g.peerCosmeticsByName.get(raw);
            if (known != null && !known.isEmpty()) return known;
        }

        return Collections.emptyMap();
    }

    public static void addEggUser(String name) {
        Globals g = getInstance();
        if (g != null && name != null && !name.trim().isEmpty()) {
            g.peersByName.put(name.trim().toLowerCase(Locale.ROOT), System.currentTimeMillis() + 86400000L);
        }
    }

    public static void removeEggUser(String name) {
        Globals g = getInstance();
        if (g != null && name != null) {
            g.peersByName.remove(name.trim().toLowerCase(Locale.ROOT));
        }
    }

    public static Set<String> getEggUsers() {
        Globals g = getInstance();
        if (g != null) {
            return new HashSet<>(g.peersByName.keySet());
        }
        return Collections.emptySet();
    }

    public static void clearEggUsers() {
        Globals g = getInstance();
        if (g != null) {
            g.peersByName.clear();
        }
    }

    public Component formatLabel(Component original) {
        return formatPlayerName(original, null);
    }
}
