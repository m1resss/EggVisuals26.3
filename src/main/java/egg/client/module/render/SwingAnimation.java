package egg.client.module.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;

public class SwingAnimation extends Module {
    private static SwingAnimation instance;

    private static final String[] MODES = new String[]{
            "Обычная",
            "Блок-хит",
            "Боковой",
            "Срез",
            "Укол",
            "Удар вниз",
            "Плавный",
            "Орбита",
            "Отдача",
            "1.7",
            "Сабля",
            "Флик",
            "Катана",
            "Молот",
            "Выпад",
            "Волна"
    };

    private final ModeSetting mode = new ModeSetting("Режим", "Блок-хит", "Стиль анимации взмаха руки", MODES);
    private final SliderSetting duration = new SliderSetting("Длительность", 2.0, 0.5, 5.0, 0.1, "Множитель длительности взмаха");
    private final BooleanSetting bothHands = new BooleanSetting("Обе руки", false, "Применять анимацию взмаха к обеим рукам");

    public SwingAnimation() {
        super("Swing Animation", "Изменяет анимацию взмаха и скорость удара рукой от 1-го лица", Category.ESP);
        instance = this;
        addSettings(mode, duration, bothHands);
    }

    public static SwingAnimation getInstance() {
        return instance;
    }

    public boolean isBothHands() {
        return bothHands.get();
    }

    public int modifySwingDuration(int baseDuration) {
        float mult = (float) duration.get();
        if (!Float.isFinite(mult)) {
            mult = 2.0f;
        }
        return Math.max(1, (int) (baseDuration * Mth.clamp(mult, 0.5f, 5.0f)));
    }

    private int getModeIndex() {
        String current = mode.get();
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equals(current)) {
                return i;
            }
        }
        return 0;
    }

    public void applySwing(PoseStack matrices, float swingProgress, float equipProgress, HumanoidArm arm) {
        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        int idx = Mth.clamp(getModeIndex(), 0, MODES.length - 1);
        float p = Mth.clamp(swingProgress, 0.0f, 1.0f);
        float sSqrt = Mth.sin(Mth.sqrt(p) * (float) Math.PI);
        float sLin = Mth.sin(p * (float) Math.PI);

        if (idx <= 6) {
            matrices.translate(-armSign * 0.56f, 0.52f + equipProgress * 0.6f, 0.72f);
        }

        switch (idx) {
            case 1 -> {
                if (p > 0.0f) {
                    matrices.translate(armSign * 0.56f, equipProgress * -0.2f - 0.5f, -0.7f);
                    matrices.rotate(Axis.YP.rotationDegrees(armSign * 45.0f));
                    matrices.rotate(Axis.XP.rotationDegrees(sSqrt * -85.0f));
                    matrices.translate(armSign * -0.1f, 0.28f, 0.2f);
                    matrices.rotate(Axis.XP.rotationDegrees(-85.0f));
                } else {
                    applyBaseEquip(matrices, armSign, equipProgress);
                    applyVanillaSwing(matrices, p, armSign);
                }
            }
            case 2 -> {
                applyBaseEquip(matrices, armSign, 0.0f);
                matrices.rotate(Axis.XP.rotationDegrees(50.0f));
                matrices.rotate(Axis.YP.rotationDegrees(armSign * -60.0f));
                matrices.rotate(Axis.ZP.rotationDegrees(armSign * (110.0f + 20.0f * sSqrt)));
            }
            case 3 -> {
                applyBaseEquip(matrices, armSign, 0.0f);
                matrices.rotate(Axis.XP.rotationDegrees(50.0f));
                matrices.rotate(Axis.YP.rotationDegrees(armSign * (-30.0f * (1.0f - sSqrt) - 30.0f)));
                matrices.rotate(Axis.ZP.rotationDegrees(armSign * 110.0f));
            }
            case 4 -> {
                applyBaseEquip(matrices, armSign, 0.0f);
                matrices.translate(armSign * 0.1f, -0.2f, -0.3f);
                matrices.rotate(Axis.XP.rotationDegrees(-30.0f * sLin - 36.0f));
                matrices.rotate(Axis.YP.rotationDegrees(armSign * 25.0f * sLin));
                matrices.rotate(Axis.ZP.rotationDegrees(armSign * 12.0f));
            }
            case 5 -> {
                applyBaseEquip(matrices, armSign, 0.0f);
                matrices.translate(0.0f, -0.2f, -0.4f);
                matrices.rotate(Axis.XP.rotationDegrees(-120.0f * sSqrt - 3.0f));
            }
            case 6 -> {
                applyBaseEquip(matrices, armSign, equipProgress);
                matrices.translate(0.0f, 0.12f * sLin, 0.0f);
                applyVanillaSwing(matrices, p, armSign);
            }
            case 7 -> {
                float orbit = Mth.sin(p * (float) Math.PI * 2.0f) * sLin;
                applyPivotTransform(matrices, armSign, 0.0f, 0.2f, -0.1f, -0.16f * orbit, 0.1f * sLin, -0.12f * sLin, -35.0f * sLin, 55.0f * orbit, -45.0f * orbit);
            }
            case 8 -> {
                float shake = Mth.sin(p * (float) Math.PI * 3.0f) * sLin * (1.0f - p);
                applyPivotTransform(matrices, armSign, 0.0f, -0.1f, 0.05f, -0.05f * sSqrt, 0.06f * sSqrt, -0.22f * sSqrt, -65.0f * sSqrt + 12.0f * shake, 10.0f * shake, 15.0f * sSqrt);
            }
            case 9 -> applyPivotTransform(matrices, armSign, 0.0f, -0.18f, 0.05f,
                    -0.10f * sSqrt, -0.06f * sSqrt, -0.12f * sSqrt,
                    -62.0f * sSqrt, 28.0f * sSqrt, 42.0f * sSqrt);
            case 10 -> {
                float strike = Mth.sin((float) Math.pow(p, 0.62) * (float) Math.PI);
                float lift = Mth.sin(p * (float) Math.PI * 2.0f) * (1.0f - p);
                applyPivotTransform(matrices, armSign, 0.05f, -0.15f, 0.08f,
                        -0.22f * strike, 0.06f * lift - 0.14f * strike, -0.16f * strike,
                        -72.0f * strike, 36.0f * strike, 52.0f * strike);
            }
            case 11 -> {
                float snap = Mth.sin((float) Math.pow(p, 0.45) * (float) Math.PI);
                float follow = p * (1.0f - p) * 4.0f;
                applyPivotTransform(matrices, armSign, 0.0f, -0.22f, 0.04f,
                        -0.07f * snap, 0.04f * follow, -0.20f * snap,
                        -78.0f * snap, 14.0f * snap, 26.0f * snap);
            }
            case 12 -> applyPivotTransform(matrices, armSign, 0.04f, -0.12f, 0.10f,
                    -0.18f * sSqrt, -0.08f * sSqrt, -0.18f * sSqrt,
                    -48.0f * sSqrt, 48.0f * sSqrt, 68.0f * sLin);
            case 13 -> {
                float wind = Mth.sin(Mth.clamp(p / 0.30f, 0.0f, 1.0f) * (float) Math.PI) * (1.0f - p);
                float chop = Mth.sin(Mth.clamp((p - 0.10f) / 0.90f, 0.0f, 1.0f) * (float) Math.PI);
                applyPivotTransform(matrices, armSign, 0.0f, -0.20f, 0.05f,
                        -0.06f * chop, 0.09f * wind - 0.14f * chop, -0.14f * chop,
                        22.0f * wind - 96.0f * chop, 14.0f * chop, 12.0f * chop);
            }
            case 14 -> {
                float thrust = Mth.sin((float) Math.pow(p, 0.55) * (float) Math.PI);
                applyPivotTransform(matrices, armSign, 0.02f, -0.14f, 0.06f,
                        -0.14f * thrust, 0.04f * thrust, -0.28f * thrust,
                        -64.0f * thrust, 20.0f * thrust, 56.0f * thrust);
            }
            case 15 -> {
                float flow = Mth.sin(p * (float) Math.PI * 2.0f) * sLin;
                applyPivotTransform(matrices, armSign, 0.02f, -0.16f, 0.06f,
                        -0.10f * sLin + 0.07f * flow, 0.05f * flow - 0.06f * sLin, -0.14f * sLin,
                        -52.0f * sLin, 24.0f * sLin - 18.0f * flow, 34.0f * sLin + 22.0f * flow);
            }
            default -> {
                applyBaseEquip(matrices, armSign, 0.0f);
                applyVanillaSwing(matrices, p, armSign);
            }
        }
    }

    private static void applyBaseEquip(PoseStack matrices, int armSign, float equipProgress) {
        matrices.translate(armSign * 0.56f, -0.52f - equipProgress * 0.6f, -0.72f);
    }

    private static void applyVanillaSwing(PoseStack matrices, float swingProgress, int armSign) {
        float sSq = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
        float sSqrt = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
        matrices.rotate(Axis.YP.rotationDegrees(armSign * (45.0f - sSq * 20.0f)));
        matrices.rotate(Axis.ZP.rotationDegrees(armSign * sSqrt * -20.0f));
        matrices.rotate(Axis.XP.rotationDegrees(sSqrt * -80.0f));
        matrices.rotate(Axis.YP.rotationDegrees(armSign * -45.0f));
    }

    private static void applyPivotTransform(
            PoseStack matrices,
            int armSign,
            float px, float py, float pz,
            float tx, float ty, float tz,
            float rx, float ry, float rz
    ) {
        matrices.translate(armSign * px, py, pz);
        matrices.translate(armSign * tx, ty, tz);
        float degToRad = (float) (Math.PI / 180.0);
        matrices.rotate(new Quaternionf().rotationXYZ(rx * degToRad, armSign * ry * degToRad, armSign * rz * degToRad));
        matrices.translate(-armSign * px, -py, -pz);
    }
}
