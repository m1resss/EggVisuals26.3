package egg.client.module.movement;

import egg.client.util.InputAccess;

import com.mojang.blaze3d.platform.InputConstants;
import egg.client.mixin.KeyBindingAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;


public class Sprint extends Module {
    private final BooleanSetting keepSprint = new BooleanSetting(
            "Keep Sprint",
            true,
            "Удерживать спринт при атаке или получении урона"
    );
    private boolean holdingSprintKey;

    public Sprint() {
        super("Sprint", "Автоматически зажимает бег при движении", Category.MOVEMENT);
        addSettings(keepSprint);
    }

    public boolean shouldHoldSprint(Minecraft client) {
        return isEnabled()
                && client != null
                && client.player != null
                && client.options != null
                && client.gui.screen() == null;
    }

    @Override
    public void onTick(Minecraft client) {
        if (client == null || client.options == null) return;
        boolean hold = shouldHoldSprint(client) && !client.options.toggleSprint().get();
        if (hold) {
            if (!client.options.keySprint.isDown()) {
                client.options.keySprint.setDown(true);
            }
            holdingSprintKey = true;
        } else {
            releaseSprintKey(client);
        }
    }

    @Override
    public void onDisable() {
        super.onDisable();
        releaseSprintKey(Minecraft.getInstance());
    }

    private void releaseSprintKey(Minecraft client) {
        if (!holdingSprintKey) return;
        holdingSprintKey = false;
        if (client == null || client.options == null || client.options.toggleSprint().get()) {
            return;
        }
        if (!isPhysicalSprintKeyPressed(client)) {
            client.options.keySprint.setDown(false);
        }
    }

    private boolean isPhysicalSprintKeyPressed(Minecraft client) {
        if (client.getWindow() == null || client.options.keySprint.isUnbound()) {
            return false;
        }
        InputConstants.Key key = ((KeyBindingAccessor) client.options.keySprint).getBoundKey();
        if (key.getType() == InputConstants.Type.KEYBOARD) {
            return InputConstants.isKeyDown(key.getValue());
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            return InputAccess.isMouseDown(key.getValue());
        }
        return false;
    }

    public BooleanSetting getKeepSprint() {
        return keepSprint;
    }
}
