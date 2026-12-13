package egg.client.module.player;

import egg.client.util.InputAccess;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import net.minecraft.client.Minecraft;


public class ItemScroller extends Module {
    private final ModeSetting activationMode = new ModeSetting("Режим", "Shift + Зажатие", "Условие перемещения проведением курсора", "Shift + Зажатие", "Только Shift", "Только ЛКМ");
    private final BooleanSetting mouseWheel = new BooleanSetting("Колёсико", true, "Перемещение предметов прокруткой мыши над слотом");
    private final SliderSetting delay = new SliderSetting("Задержка (мс)", 25.0, 0.0, 100.0, 5.0, "Задержка между слотами при перемещении");
    private long lastMoveTime = 0L;

    public ItemScroller() {
        super("ItemScroller", "Быстро перемещает предметы в сундуках проведением мыши с зажатой клавишей", Category.MISC);
        addSettings(activationMode, mouseWheel, delay);
    }

    public boolean isWheelEnabled() {
        return mouseWheel.isEnabled();
    }

    public boolean isKeyHeld() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        long handle = mc.getWindow().handle();
        boolean shiftDown = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        boolean lmbDown = InputAccess.isMouseDown(InputConstants.MOUSE_BUTTON_LEFT);

        String m = activationMode.get();
        if ("Только Shift".equals(m)) {
            return shiftDown;
        } else if ("Только ЛКМ".equals(m)) {
            return lmbDown;
        } else {
            return shiftDown && lmbDown;
        }
    }

    public boolean canMove() {
        long now = System.currentTimeMillis();
        if (now - lastMoveTime >= (long) delay.get()) {
            lastMoveTime = now;
            return true;
        }
        return false;
    }
}
