package egg.client.ui.screen;

import egg.client.ui.screen.PsServerStrip.Kind;
import egg.client.ui.screen.PsServerStrip.Tile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.NoticeWithLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelSummary;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

final class PsWorldStrip {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy  ·  HH:mm",
            Locale.forLanguageTag("ru")).withZone(ZoneId.systemDefault());
    final List<Tile> tiles = new ArrayList<>();
    private CompletableFuture<List<LevelSummary>> pending;
    private int iconIndex;

    void reload(Minecraft mc) {
        close(mc);
        try {
            var storage = mc.getLevelSource();
            pending = storage.loadLevelSummaries(storage.findLevelCandidates());
        } catch (Exception e) {
            failed(e);
        }
    }

    private void failed(Throwable error) {
        org.slf4j.LoggerFactory.getLogger(PsWorldStrip.class).warn("Cannot list saved worlds",error);
        tiles.clear();
        tiles.add(tile(Kind.MANAGE_WORLDS,"Список миров","Не удалось прочитать сохранения. Откройте список Minecraft."));
    }

    private Tile tile(Kind kind, String title, String detail) {
        var id = Identifier.fromNamespaceAndPath("egg","ps_world_"+tiles.size());
        return new Tile(kind,null,title,detail,PsServerStrip.buildMonogram(title),0xFF344182,0xFF9C87EF,id);
    }

    void tick(Minecraft mc) {
        if (pending != null && pending.isDone()) {
            try {
                for (LevelSummary world : pending.join()) {
                    String name = world.getLevelName();
                    if (name == null || name.isBlank()) name = world.getLevelId();
                    Tile entry = tile(Kind.WORLD,name,world.getInfo().getString());
                    entry.world = world;
                    entry.lastPlayed = world.getLastPlayed() > 0
                            ? "Последняя игра   "+DATE.format(Instant.ofEpochMilli(world.getLastPlayed()))
                            : world.getLevelId();
                    tiles.add(entry);
                }
                tiles.add(tile(Kind.CREATE_WORLD,"Создать мир",tiles.isEmpty()
                        ? "Выберите режим игры и создайте первый мир." : "Настройте режим игры, сложность и генерацию мира."));
            } catch (RuntimeException e) {
                failed(e);
            } finally { pending = null; }
        }
        // Spread uploads across frames on large saves folders.
        for (int n=0; n<2 && iconIndex<tiles.size(); n++) {
            Tile entry = tiles.get(iconIndex++);
            if (entry.world == null || entry.world instanceof LevelSummary.SymlinkLevelSummary) continue;
            var path = entry.world.getIcon();
            if (path == null || !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) continue;
            try (var in = Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = in.readNBytes(262145);
                if (bytes.length < 24 || bytes.length > 262144) continue;
                ByteBuffer header = ByteBuffer.wrap(bytes);
                if (header.getInt(16)!=64 || header.getInt(20)!=64) continue;
                var icon = PsServerStrip.readIcon(bytes,false);
                entry.iconTex = new DynamicTexture(() -> "World cover",icon);
                mc.getTextureManager().register(entry.iconId,entry.iconTex);
            } catch (IOException | RuntimeException ignored) {
                // A missing or malformed cover must not block opening the world.
            }
        }
    }

    static String action(Tile tile) {
        if (tile.kind == Kind.CREATE_WORLD) return "Создать мир";
        if (tile.world == null || !tile.world.primaryActionActive()) return "Список миров";
        return tile.world.primaryActionMessage().equals(LevelSummary.PLAY_WORLD)
                ? "Играть" : tile.world.primaryActionMessage().getString();
    }

    static void create(Minecraft mc, Screen parent) {
        CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(parent));
    }

    static void launch(Screen parent, Minecraft mc, Tile tile) {
        if (tile.kind == Kind.CREATE_WORLD) {
            create(mc,parent);
        } else if (tile.world == null || !tile.world.primaryActionActive()) {
            mc.gui.setScreen(new SelectWorldScreen(parent));
        } else if (tile.world instanceof LevelSummary.SymlinkLevelSummary) {
            mc.gui.setScreen(NoticeWithLinkScreen.createWorldSymlinkWarningScreen(() -> mc.gui.setScreen(parent)));
        } else {
            mc.createWorldOpenFlows().openWorld(tile.world.getLevelId(), () -> mc.gui.setScreen(parent));
        }
    }

    void close(Minecraft mc) {
        pending = null;
        iconIndex = 0;
        for (Tile tile : tiles) if (tile.iconTex != null) mc.getTextureManager().release(tile.iconId);
        tiles.clear();
    }
}
