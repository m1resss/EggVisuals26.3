package egg.client.module.combat;

import com.mojang.blaze3d.platform.NativeImage;
import egg.client.mixin.OverlayTextureAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

public class HitColor extends Module {
    public static final int VANILLA_HURT_COLOR = -1291911168;

    private final ColorSetting color = new ColorSetting("Цвет", 0xB2FF2A2A, "Цвет вспышки при получении урона");
    private final SliderSetting intensity = new SliderSetting("Интенсивность", 30.0, 0.0, 100.0, 1.0, "Насыщенность окрашивания при ударе (%)");
    private final BooleanSetting colorArmor = new BooleanSetting("Окрашивать броню", true, "Окрашивать броню при получении урона в цвет вспышки");

    private int lastUploadedColor = VANILLA_HURT_COLOR;

    public HitColor() {
        super("HitColor", "Изменяет цвет вспышки при получении урона", Category.ESP);
        addSettings(color, intensity, colorArmor);
    }

    public ColorSetting getColorSetting() {
        return color;
    }

    public SliderSetting getIntensitySetting() {
        return intensity;
    }

    public boolean isColorArmor() {
        return colorArmor.isEnabled();
    }

    public int getTargetColor() {
        if (!isEnabled()) {
            return VANILLA_HURT_COLOR;
        }
        int c = color.get();
        float strength = Math.clamp(intensity.getValueFloat() / 100.0f, 0.0f, 1.0f);
        int a = Math.round((1.0f - strength) * 255.0f);
        return (a << 24) | (c & 0x00FFFFFF);
    }

    public void updateOverlay(OverlayTexture overlayTexture) {
        if (overlayTexture == null) return;
        int target = getTargetColor();
        if (target == lastUploadedColor) return;

        try {
            DynamicTexture tex = ((OverlayTextureAccessor) overlayTexture).getTexture();
            if (tex == null) return;
            NativeImage img = tex.getPixels();
            if (img == null) return;

            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 16; x++) {
                    img.setPixel(x, y, target);
                }
            }
            tex.upload();
            lastUploadedColor = target;
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDisable() {
        super.onDisable();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null) {
            updateOverlay(mc.gameRenderer.overlayTexture());
        }
    }
}
