package egg.client.ui.screen;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PsServerStrip {
    public enum Kind {
        SERVER,
        ADD_SERVER, WORLD, CREATE_WORLD, MANAGE_WORLDS
    }

    public static final class Tile {
        public final Kind kind;
        public final ServerData server;
        net.minecraft.world.level.storage.LevelSummary world;
        String lastPlayed;
        public final String title;
        public final String subtitle;
        public final String monogram;
        public final int accentA;
        public final int accentB;
        public final Identifier iconId;
        DynamicTexture iconTex;
        byte[] lastIconBytes;
        public float selectAnim;
        public float hoverAnim;
        long pingStarted;

        Tile(Kind kind, ServerData server, String title, String subtitle, String monogram,
             int accentA, int accentB, Identifier iconId) {
            this.kind = kind;
            this.server = server;
            this.title = title;
            this.subtitle = subtitle;
            this.monogram = monogram;
            this.accentA = accentA;
            this.accentB = accentB;
            this.iconId = iconId;
        }

        public boolean hasIcon() {
            return iconTex != null;
        }
    }

    private static final int[][] PALETTES = {
            {0xFF1D4ED8, 0xFF38BDF8},
            {0xFF6D28D9, 0xFFC084FC},
            {0xFF047857, 0xFF34D399},
            {0xFFB45309, 0xFFFBBF24},
            {0xFFBE123C, 0xFFFB7185},
            {0xFF0F766E, 0xFF2DD4BF}
    };

    private static final ExecutorService PING_POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "Egg-PsServerPing");
        t.setDaemon(true);
        return t;
    });

    private final List<Tile> tiles = new ArrayList<>();
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private ServerList serverList;

    public List<Tile> getTiles() {
        return tiles;
    }

    public void reload(Minecraft mc) {
        if (mc == null) return;
        releaseIcons(mc);
        pinger.removeAll();
        tiles.clear();

        try {
            serverList = new ServerList(mc);
            serverList.load();
            int count = serverList.size();
            for (int i = 0; i < count; i++) {
                ServerData data = serverList.get(i);
                if (data == null || data.ip == null || data.ip.isBlank()) continue;
                String name = (data.name == null || data.name.isBlank()) ? data.ip : data.name;
                int hash = (name + data.ip).hashCode() & Integer.MAX_VALUE;
                int[] pal = PALETTES[hash % PALETTES.length];
                Identifier texId = Identifier.fromNamespaceAndPath("egg", "ps_srv_icon_" + i);
                Tile tile = new Tile(
                        Kind.SERVER, data, name, data.ip,
                        buildMonogram(name), pal[0], pal[1], texId
                );
                tiles.add(tile);
                updateIconIfNeeded(mc, tile);
                pingTile(mc, tile);
            }
        } catch (Throwable ignored) {
        }

        tiles.add(new Tile(
                Kind.ADD_SERVER, null,
                "Все серверы",
                "Выбирайте серверы из списка или добавляйте новые.",
                "+",
                0xFF25324B, 0xFF5C7AEA,
                Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_multiplayer.png")
        ));
    }

    public void refreshPings(Minecraft mc) {
        if (mc == null) return;
        pinger.removeAll();
        for (Tile tile : tiles) {
            if (tile.kind == Kind.SERVER && tile.server != null) {
                tile.server.setState(ServerData.State.INITIAL);
                pingTile(mc, tile);
            }
        }
    }

    private void pingTile(Minecraft mc, Tile tile) {
        if (tile.server == null) return;
        ServerData server = tile.server;
        tile.pingStarted = System.nanoTime();
        server.setState(ServerData.State.PINGING);
        boolean nativeTransport = mc.options.useNativeTransport();
        PING_POOL.submit(() -> {
            try {
                pinger.pingServer(server, () -> {}, () -> mc.execute(() -> server.setState(ServerData.State.SUCCESSFUL)), EventLoopGroupHolder.remote(nativeTransport));
            } catch (Throwable ignored) {
                server.setState(ServerData.State.UNREACHABLE);
            }
        });
    }

    public void tick(Minecraft mc) {
        if (mc == null) return;
        try {
            pinger.tick();
            for (Tile tile : tiles) {
                if (tile.server != null && tile.server.state() == ServerData.State.PINGING
                        && System.nanoTime() - tile.pingStarted > 10_000_000_000L) {
                    tile.server.setState(ServerData.State.UNREACHABLE);
                }
            }
        } catch (Throwable ignored) {
        }
        for (Tile tile : tiles) {
            if (tile.kind == Kind.SERVER) {
                updateIconIfNeeded(mc, tile);
            }
        }
    }

    private void updateIconIfNeeded(Minecraft mc, Tile tile) {
        if (tile.server == null) return;
        byte[] bytes = tile.server.getIconBytes();
        if (bytes == null || bytes.length == 0) return;
        if (tile.lastIconBytes != null && Arrays.equals(tile.lastIconBytes, bytes)) return;
        tile.lastIconBytes = bytes.clone();
        try {
            NativeImage img = readIcon(bytes);
            if (tile.iconTex != null) {
                mc.getTextureManager().release(tile.iconId);
            }
            tile.iconTex = new DynamicTexture(() -> tile.iconId.toString(), img);
            mc.getTextureManager().register(tile.iconId, tile.iconTex);
        } catch (Throwable ignored) {
        }
    }

    // Resample once per icon update. Premultiplied alpha keeps hidden RGB out of the edges.
    static NativeImage readIcon(byte[] bytes) throws java.io.IOException {
        return readIcon(bytes,true);
    }

    static NativeImage readIcon(byte[] bytes, boolean logo) throws java.io.IOException {
        NativeImage src = NativeImage.read(new ByteArrayInputStream(bytes));
        int w = src.getWidth(), h = src.getHeight();
        if (w != h || w > 96) return src;
        try (src) {
            boolean enhance = logo && w>=32;
            int side = enhance ? 256 : 192;
            var scaled = ServerIconFilter.scale(src.getPixels(),w,side,enhance);
            int[] pixels = scaled.getRGB(0,0,side,side,null,0,side);
            NativeImage out = new NativeImage(side,side,false);
            var rgba = out.getPixelBytes().order(java.nio.ByteOrder.BIG_ENDIAN).asIntBuffer();
            for (int c : pixels) rgba.put(Integer.rotateLeft(c,8));
            return out;
        }
    }

    public void launch(Screen parent, Minecraft mc, Tile tile) {
        if (mc == null || tile == null) return;
        switch (tile.kind) {
            case ADD_SERVER -> mc.gui.setScreen(new JoinMultiplayerScreen(parent));
            case SERVER -> {
                if (tile.server != null && tile.server.ip != null && !tile.server.ip.isBlank()) {
                    ServerAddress addr = ServerAddress.parseString(tile.server.ip);
                    ConnectScreen.startConnecting(parent, mc, addr, tile.server, false, null);
                }
            }
        }
    }

    static String buildMonogram(String name) {
        String clean = name.replaceAll("§.", "").trim();
        if (clean.isEmpty()) return "MC";
        String[] parts = clean.split("[\\s._-]+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + Character.toUpperCase(parts[0].charAt(0)) + Character.toUpperCase(parts[1].charAt(0)));
        }
        return clean.length() >= 2 ? clean.substring(0, 2).toUpperCase() : clean.toUpperCase();
    }

    private void releaseIcons(Minecraft mc) {
        if (mc == null) return;
        for (Tile tile : tiles) {
            if (tile.iconTex != null) {
                mc.getTextureManager().release(tile.iconId);
                tile.iconTex = null;
            }
        }
    }

    public void close(Minecraft mc) {
        pinger.removeAll();
        releaseIcons(mc);
    }
}
