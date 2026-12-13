package egg.client.module.render;

import egg.client.compat.PunchyHmi;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.ButtonSetting;

public class HMI extends Module {
    private static HMI instance;

    private final ButtonSetting openSettingsButton = new ButtonSetting(
            "Настройки Punchy",
            "Открыть меню настроек анимаций Punchy",
            PunchyHmi::openSettings
    );

    public HMI() {
        super("HMI", PunchyHmi.isInstalled()
                ? "Управляет анимациями Punchy от первого лица"
                : "Анимации от первого лица. Требуется Punchy для Fabric 26.3", Category.ESP);
        instance = this;
        openSettingsButton.setVisible(PunchyHmi::isInstalled);
        addSettings(openSettingsButton);
    }

    public static HMI getInstance() {
        return instance;
    }
}
