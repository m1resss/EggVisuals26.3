package egg.client.module.setting;

import egg.client.util.InputAccess;

import com.mojang.blaze3d.platform.InputConstants;


import java.util.Locale;
import net.minecraft.client.Minecraft;

public class BindSetting extends Setting {
    private int key;
    private final Runnable action;
    private Runnable onRelease;

    public BindSetting(String name, int defaultKey, Runnable action, String description) {
        this(name, defaultKey, action, null, description);
    }

    public BindSetting(String name, int defaultKey, Runnable action, Runnable onRelease, String description) {
        super(name, description);
        this.key = defaultKey;
        this.action = action;
        this.onRelease = onRelease;
    }

    public int getKey() {
        return key;
    }

    public void setKey(int key) {
        this.key = key;
    }

    public void setOnRelease(Runnable onRelease) {
        this.onRelease = onRelease;
    }

    public void trigger() {
        if (action != null) {
            action.run();
        }
    }

    public void release() {
        if (onRelease != null) {
            onRelease.run();
        }
    }

    public String getKeyName() {
        if (key <= 0) return "Нет";
        if (key >= 1000) {
            int btn = key - 1000;
            return switch (btn) {
                case 0 -> "ЛКМ";
                case 1 -> "ПКМ";
                case 2 -> "СКМ";
                default -> "M" + (btn + 1);
            };
        }
        if (key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z) {
            return String.valueOf((char) ('A' + (key - InputConstants.KEY_A)));
        }
        if (key >= InputConstants.KEY_0 && key <= InputConstants.KEY_9) {
            return String.valueOf((char) ('0' + (key - InputConstants.KEY_0)));
        }
        if (key >= InputConstants.KEY_F1 && key <= InputConstants.KEY_F24) {
            return "F" + (key - InputConstants.KEY_F1 + 1);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            String name = InputAccess.keyName(key);
            if (name != null && !name.isEmpty()) {
                return name.toUpperCase(Locale.ROOT);
            }
        }
        return switch (key) {
            case InputConstants.KEY_LSHIFT -> "LSHIFT";
            case InputConstants.KEY_RSHIFT -> "RSHIFT";
            case InputConstants.KEY_LCONTROL -> "LCTRL";
            case InputConstants.KEY_RCONTROL -> "RCTRL";
            case InputConstants.KEY_LALT -> "LALT";
            case InputConstants.KEY_RALT -> "RALT";
            case InputConstants.KEY_SPACE -> "Пробел";
            case InputConstants.KEY_TAB -> "TAB";
            case InputConstants.KEY_CAPSLOCK -> "CAPS";
            case InputConstants.KEY_RETURN -> "ENTER";
            case InputConstants.KEY_BACKSPACE -> "BACK";
            case InputConstants.KEY_UP -> "UP";
            case InputConstants.KEY_DOWN -> "DOWN";
            case InputConstants.KEY_LEFT -> "LEFT";
            case InputConstants.KEY_RIGHT -> "RIGHT";
            default -> "K" + key;
        };
    }
}
