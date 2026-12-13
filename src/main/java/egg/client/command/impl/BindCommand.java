package egg.client.command.impl;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.command.Command;
import egg.client.command.CommandManager;
import egg.client.config.ConfigManager;
import egg.client.module.Module;
import egg.client.module.ModuleManager;


import java.lang.reflect.Field;

public class BindCommand extends Command {
    public BindCommand() {
        super("bind", "Привязка клавиши к модулю", ".bind <module> <key/none>", "b");
    }

    @Override
    public void execute(String[] args) {
        if (args.length < 2) {
            CommandManager.sendClientMessage("Использование: .bind <module> <key/none>", false);
            return;
        }

        String modName = args[0];
        String keyName = args[1].toUpperCase();

        Module target = null;
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (m.getName().equalsIgnoreCase(modName)) {
                target = m;
                break;
            }
        }

        if (target == null || target.isBlocked()) {
            CommandManager.sendClientMessage("Модуль §d" + modName + " §fне найден.", false);
            return;
        }

        if (keyName.equalsIgnoreCase("NONE") || keyName.equalsIgnoreCase("0") || keyName.equalsIgnoreCase("CLEAR")) {
            target.setKey(0);
            ConfigManager.save();
            CommandManager.sendClientMessage("Байнд с модуля §d" + target.getName() + " §fуспешно снят.");
            return;
        }

        int keyCode = resolveKeyCode(keyName);
        if (keyCode == 0) {
            CommandManager.sendClientMessage("Неизвестная клавиша: §c" + keyName, false);
            return;
        }

        target.setKey(keyCode);
        ConfigManager.save();
        CommandManager.sendClientMessage("Модуль §d" + target.getName() + " §fпривязан к клавише §d" + keyName + "§f.");
    }

    private int resolveKeyCode(String name) {
        if (name.length() == 1) {
            char c = name.charAt(0);
            if (c >= 'A' && c <= 'Z') return InputConstants.KEY_A + (c - 'A');
            if (c >= '0' && c <= '9') return InputConstants.KEY_0 + (c - '0');
        }

        return switch (name) {
            case "RSHIFT", "RIGHT_SHIFT" -> InputConstants.KEY_RSHIFT;
            case "LSHIFT", "LEFT_SHIFT" -> InputConstants.KEY_LSHIFT;
            case "RCTRL", "RIGHT_CONTROL" -> InputConstants.KEY_RCONTROL;
            case "LCTRL", "LEFT_CONTROL" -> InputConstants.KEY_LCONTROL;
            case "RALT", "RIGHT_ALT" -> InputConstants.KEY_RALT;
            case "LALT", "LEFT_ALT" -> InputConstants.KEY_LALT;
            case "TAB" -> InputConstants.KEY_TAB;
            case "CAPS", "CAPSLOCK" -> InputConstants.KEY_CAPSLOCK;
            case "SPACE" -> InputConstants.KEY_SPACE;
            case "ENTER" -> InputConstants.KEY_RETURN;
            case "ESCAPE", "ESC" -> InputConstants.KEY_ESCAPE;
            default -> {
                try {
                    Field f = InputConstants.class.getField("KEY_" + name);
                    yield f.getInt(null);
                } catch (Exception ignored) {
                    yield 0;
                }
            }
        };
    }
}
