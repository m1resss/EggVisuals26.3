package egg.client.ui.screen;

import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

public final class PsJoinOverlay {
    public interface ConnectionInfo {
        ServerData egg$serverData();
        Component egg$stage();
    }

    private static final Identifier ICON = Identifier.fromNamespaceAndPath("egg","connecting/server");
    private static final Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
    private static PsMenuWallpaper wallpaper;
    private static ServerData current;
    private static boolean icon;
    private static long start;

    private static void clear(Minecraft mc) {
        if (icon) mc.getTextureManager().release(ICON);
        icon = false;
        current = null;
        wallpaper = null;
    }

    private static void begin(Minecraft mc, ServerData data) {
        clear(mc);
        start = System.nanoTime();
        current = data;
        wallpaper = new PsMenuWallpaper();
        wallpaper.loadSaved(mc);
        wallpaper.update(data.ip.strip().toLowerCase(java.util.Locale.ROOT),1);
        byte[] bytes = data.getIconBytes();
        if (bytes != null && bytes.length > 0) {
            try {
                var image = PsServerStrip.readIcon(bytes);
                mc.getTextureManager().register(ICON,new DynamicTexture(() -> "Joining server",image));
                icon = true;
            } catch (java.io.IOException | RuntimeException ignored) {
                // Invalid favicons fall back to initials.
            }
        }
    }

    private static void label(Matrix3x2f m, Font font, String text, float x, float y, float size, int color) {
        float width = font.a(text,size);
        if (width > 540) {
            size *= 540 / width;
            width = font.a(text,size);
        }
        font.a(m,text,x-width*.5f,font.a(size,y),size,color);
    }

    public static void render(Minecraft mc) {
        var screen = mc.gui.screen();
        ConnectionInfo info = screen instanceof ConnectionInfo c ? c : null;
        ServerData data = info != null ? info.egg$serverData()
                : screen instanceof LevelLoadingScreen ? mc.getCurrentServer() : null;
        if (data == null) {
            if (current != null) clear(mc);
            return;
        }
        if (mc.gui.overlay()!=null || screen.width<=0 || screen.height<=0) return;
        if (data != current) begin(mc,data);
        float unit = Math.min(screen.width/840f,screen.height/500f);
        float w=screen.width/unit,h=screen.height/unit,cx=w*.5f,cy=h*.46f;
        float t = (System.nanoTime()-start)*1e-9f;
        Matrix3x2f m = new Matrix3x2f().scale(unit);
        boolean before = DrawBatcher.isEnabled();
        DrawBatcher.setEnabledSilent(true);
        try {
            wallpaper.render(mc,screen.width,screen.height,PsMultiplayerScreen.clockSeconds(),0,0,1);
            draw.drawRect(m,0,0,w,h,0,0x64030611);
            float size=88-10*(float)Math.exp(-9*t);
            float x=cx-size/2,y=cy-size/2;
            if (icon) draw.a(m,ICON,x,y,size,size,14,0xFFFFFFFF);
            else label(m,Fonts.b,PsServerStrip.buildMonogram(data.name),cx,cy,32,0xFFFFFFFF);
            String name = data.name.isBlank() || "Minecraft Server".equalsIgnoreCase(data.name)
                    || "Сервер Minecraft".equalsIgnoreCase(data.name) ? data.ip : data.name;
            label(m,Fonts.b,name,cx,cy+70,21,0xFFF9FAFF);
            String status = info == null ? Component.translatable("multiplayer.downloadingTerrain").getString()
                    : info.egg$stage()==null ? "Подключение" : info.egg$stage().getString();
            label(m,Fonts.sfRegular,status,cx,cy+96,13,0xFFBEC6DA);
            // Indeterminate sweep. Remote servers do not report a reliable percentage.
            draw.drawRect(m,cx-68,cy+119,136,2,1,0x32FFFFFF);
            float phase=(float)(.5-.5*Math.cos(t*3.4));
            draw.drawRect(m,cx-68+phase*102,cy+119,34,2,1,0xFFDFE5FF);
            if (info != null) {
                for (var child : screen.children()) {
                    if (!(child instanceof Button b)) continue;
                    float bx=b.getX()/unit,by=b.getY()/unit,bw=b.getWidth()/unit,bh=b.getHeight()/unit;
                    boolean hot=b.isHoveredOrFocused();
                    draw.drawRect(m,bx,by,bw,bh,bh/2,hot?0xFFF2F4FF:0x24FFFFFF);
                    label(m,Fonts.sfRegular,b.getMessage().getString(),bx+bw/2,by+bh/2,13,hot?0xFF121624:0xFFF9FAFF);
                    break;
                }
            }
            DrawBatcher.flushPending();
        } finally {
            DrawBatcher.setEnabledSilent(before);
        }
    }
}
