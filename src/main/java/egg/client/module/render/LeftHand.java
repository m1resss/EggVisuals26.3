package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;

public class LeftHand extends Module {
    private static LeftHand instance;

    private final ModeSetting mode = new ModeSetting("Режим", "Переключение",
            "Переключение ведущей руки по нажатию бинда или пока клавиша зажата",
            "Переключение", "Удержание");
    private final BooleanSetting syncServer = new BooleanSetting("Синхр. сервер", true,
            "Отправлять смену ведущей руки на сервер, как в настройках скина");

    private HumanoidArm previousArm = HumanoidArm.RIGHT;
    private long lastSyncMs = 0L;

    public LeftHand() {
        super("LeftHand", "По бинду меняет ведущую руку на левую, как в настройках скина Minecraft", Category.ESP);
        instance = this;
        addSettings(mode, syncServer);
    }

    public static LeftHand getInstance() {
        return instance;
    }

    public boolean isHoldMode() {
        return mode.is("Удержание");
    }

    @Override
    public void onEnable() {
        if (mc.options != null) {
            HumanoidArm current = mc.options.mainHand().get();
            previousArm = (current == HumanoidArm.LEFT) ? HumanoidArm.RIGHT : current;
        } else {
            previousArm = HumanoidArm.RIGHT;
        }
        applyMainArm(HumanoidArm.LEFT, true);
    }

    @Override
    public void onDisable() {
        HumanoidArm restore = (previousArm != null && previousArm != HumanoidArm.LEFT) ? previousArm : HumanoidArm.RIGHT;
        applyMainArm(restore, true);
    }

    @Override
    public void onTick(Minecraft client) {
        if (client == null) return;
        if (client.options != null && client.options.mainHand().get() != HumanoidArm.LEFT) {
            client.options.mainHand().set(HumanoidArm.LEFT);
        }
        if (client.player != null && client.player.getMainArm() != HumanoidArm.LEFT) {
            boolean canSync = syncServer.isEnabled() && (System.currentTimeMillis() - lastSyncMs >= 1000L);
            applyMainArm(HumanoidArm.LEFT, canSync);
        }
    }

    private void applyMainArm(HumanoidArm arm, boolean sendSettings) {
        if (mc.options != null && mc.options.mainHand().get() != arm) {
            mc.options.mainHand().set(arm);
        }
        if (mc.player != null && mc.player.getMainArm() != arm) {
            mc.player.setMainArm(arm);
        }
        if (sendSettings && syncServer.isEnabled() && mc.options != null && mc.player != null && mc.player.connection != null) {
            mc.options.broadcastOptions();
            lastSyncMs = System.currentTimeMillis();
        }
    }
}
