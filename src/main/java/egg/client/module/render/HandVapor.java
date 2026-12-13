package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.world.HandVaporRenderer;

public class HandVapor extends Module {
    private static HandVapor instance;

    public static final String COLOR_THEME = "Тема";
    public static final String COLOR_HAND_ITEM = "Рука / Предмет";
    public static final String COLOR_CUSTOM = "Кастомный";
    public static final String COLOR_RAINBOW = "Радуга";

    public static final String SOURCE_ALL = "Рука и предмет";
    public static final String SOURCE_ITEM = "Только предмет";
    public static final String SOURCE_HAND = "Только рука";

    private final ModeSetting colorMode = new ModeSetting(
            "Цвет пара", COLOR_HAND_ITEM,
            "Источник цвета поднимающегося пара",
            COLOR_HAND_ITEM, COLOR_THEME, COLOR_CUSTOM, COLOR_RAINBOW);
    private final ColorSetting customColor = new ColorSetting(
            "Свой цвет", 0xFF6CEEFF,
            "Пользовательский цвет пара");
    private final ModeSetting sourceMode = new ModeSetting(
            "Источник", SOURCE_ALL,
            "Когда испускать пар от первого лица",
            SOURCE_ALL, SOURCE_ITEM, SOURCE_HAND);
    private final SliderSetting height = new SliderSetting(
            "Высота пара", 0.22, 0.08, 0.45, 0.01,
            "Высота поднимающегося шлейфа пара");
    private final SliderSetting intensity = new SliderSetting(
            "Плотность", 1.05, 0.20, 2.00, 0.05,
            "Насыщенность и видимость пара");
    private final SliderSetting speed = new SliderSetting(
            "Скорость", 1.10, 0.30, 2.50, 0.05,
            "Скорость подъёма струй пара");
    private final SliderSetting turbulence = new SliderSetting(
            "Завихрение", 1.00, 0.00, 2.00, 0.05,
            "Сила волнового закручивания пара");
    private final SliderSetting glow = new SliderSetting(
            "Свечение", 0.65, 0.00, 1.50, 0.05,
            "Мягкое воздушное свечение пара");
    private final BooleanSetting surfaceMist = new BooleanSetting(
            "Дымка на контуре", true,
            "Лёгкое окутывание верхней кромки руки или предмета");

    public HandVapor() {
        super("HandVapor", "Поднимающийся пар от руки и предмета в первом лице", Category.ESP);
        instance = this;
        customColor.setVisible(() -> colorMode.is(COLOR_CUSTOM));
        addSettings(colorMode, customColor, sourceMode, height, intensity, speed, turbulence, glow, surfaceMist);
    }

    public static HandVapor getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        HandVaporRenderer.reset();
    }

    public String getColorMode() {
        return colorMode.get();
    }

    public int getCustomColor() {
        return customColor.get();
    }

    public String getSourceMode() {
        return sourceMode.get();
    }

    public float getHeight() {
        return height.getValueFloat();
    }

    public float getIntensity() {
        return intensity.getValueFloat();
    }

    public float getSpeed() {
        return speed.getValueFloat();
    }

    public float getTurbulence() {
        return turbulence.getValueFloat();
    }

    public float getGlow() {
        return glow.getValueFloat();
    }

    public boolean isSurfaceMist() {
        return surfaceMist.isEnabled();
    }
}
