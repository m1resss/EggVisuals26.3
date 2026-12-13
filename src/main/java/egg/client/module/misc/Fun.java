package egg.client.module.misc;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;

public class Fun extends Module {
    private static Fun instance;

    private final BooleanSetting raisedArms = new BooleanSetting("Поднятые руки", true, "Противники бегают с поднятыми руками как в старом майнкрафте");
    private final BooleanSetting bedrockRun = new BooleanSetting("Bedrock Бег", false, "Руки и ноги игроков едва двигаются во время спринта");
    private final ModeSetting bendsMode = new ModeSetting("Bends Анимация", "Выкл",
            "Классические сгибы коленей, локтей и корпуса в стиле Mo' Bends и Lively Bends",
            "Выкл", "Lively Bends", "Mo' Bends");
    private final BooleanSetting turnStep = new BooleanSetting("Шаг при повороте", true,
            "Ноги перебираются и подгибают колени при повороте камеры на месте")
            .setVisible(() -> !bendsMode.is("Выкл"));
    private final BooleanSetting airAndLand = new BooleanSetting("Прыжок и присед", true,
            "Поджатие коленей в воздухе и мягкое приземление на согнутые ноги")
            .setVisible(() -> !bendsMode.is("Выкл"));

    public Fun() {
        super("Fun", "Визуальные эффекты вращения и движения персонажа", Category.MISC);
        instance = this;
        addSettings(raisedArms, bedrockRun, bendsMode, turnStep, airAndLand);
    }

    public static Fun getInstance() {
        return instance;
    }

    public boolean isRaisedArms() {
        return this.raisedArms.isEnabled();
    }

    public boolean isBedrockRun() {
        return isEnabled() && bedrockRun.isEnabled();
    }

    public boolean isRealisticWalk() {
        return isBendsEnabled();
    }

    public boolean isBendsEnabled() {
        return isEnabled() && !bendsMode.is("Выкл");
    }

    public boolean isLivelyBends() {
        return isBendsEnabled() && bendsMode.is("Lively Bends");
    }

    public boolean isMoBends() {
        return isBendsEnabled() && bendsMode.is("Mo' Bends");
    }

    public boolean isTurnStep() {
        return isBendsEnabled() && turnStep.isEnabled();
    }

    public boolean isAirAndLand() {
        return isBendsEnabled() && airAndLand.isEnabled();
    }
}
