package egg.client.render.msdf;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class ScaleUtil {
    private ScaleUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    public static void a(GuiGraphicsExtractor context, int scale) {
        Minecraft client = Minecraft.getInstance();
        Window window = client.getWindow();
        int target = window.calculateScale(scale, client.isEnforceUnicode());
        window.setGuiScale(target);
        context.pose().pushMatrix();
    }

    public static void a(GuiGraphicsExtractor context) {
        Minecraft client = Minecraft.getInstance();
        context.pose().popMatrix();
        client.getWindow().setGuiScale(client.getWindow().calculateScale((Integer) client.options.guiScale().get(), client.isEnforceUnicode()));
    }

    public static void b(GuiGraphicsExtractor context) {
        Minecraft client = Minecraft.getInstance();
        a(context, (Integer) client.options.guiScale().get());
    }

    public static void c(GuiGraphicsExtractor context) {
        Minecraft client = Minecraft.getInstance();
        context.pose().popMatrix();
        client.getWindow().setGuiScale(client.getWindow().calculateScale(2, client.isEnforceUnicode()));
    }
}
