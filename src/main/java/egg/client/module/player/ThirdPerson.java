package egg.client.module.player;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.render.Keybinds;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

public class ThirdPerson extends Module {
    private static ThirdPerson instance;

    private final ModeSetting mode = new ModeSetting("Mode", "По нажатию", "Режим активации", "По нажатию", "По зажатию");
    private final SliderSetting distance = new SliderSetting("Дистанция", 4.0, 2.0, 8.0, 0.5, "Отдаление камеры при свободном обзоре");

    private long forceFirstPersonUntilMs = 0L;
    private float cameraYaw = 0.0f;
    private float cameraPitch = 0.0f;
    private boolean cameraInit = false;

    public ThirdPerson() {
        super("ThirdPerson", "Позволяет свободно осматриваться вокруг персонажа от третьего лица (FreeLook)", Category.ESP);
        instance = this;
        addSettings(mode, distance);
    }

    public static ThirdPerson getInstance() {
        return instance;
    }

    public boolean isHoldMode() {
        return mode.is("По зажатию");
    }

    public boolean isActiveFor(Entity entity) {
        if (!isEnabled() || mc == null || entity == null || entity != mc.player) return false;
        if (!cameraInit) {
            cameraYaw = entity.getYRot();
            cameraPitch = entity.getXRot();
            cameraInit = true;
        }
        return true;
    }

    public float getCameraYaw() {
        return cameraYaw;
    }

    public float getCameraPitch() {
        return cameraPitch;
    }

    public float getCameraDistance() {
        return distance.getValueFloat();
    }

    public boolean handleLookDelta(double cursorDeltaX, double cursorDeltaY) {
        if (!isEnabled() || mc == null || mc.player == null) return false;
        if (!cameraInit) {
            cameraYaw = mc.player.getYRot();
            cameraPitch = mc.player.getXRot();
            cameraInit = true;
        }
        cameraYaw += (float) cursorDeltaX * 0.15f;
        cameraPitch = Mth.clamp(cameraPitch + (float) cursorDeltaY * 0.15f, -90.0f, 90.0f);
        return true;
    }

    @Override
    public void onEnable() {
        forceFirstPersonUntilMs = 0L;
        if (mc != null && mc.player != null) {
            cameraYaw = mc.player.getYRot();
            cameraPitch = mc.player.getXRot();
            cameraInit = true;
        } else {
            cameraInit = false;
        }
        if (mc != null && mc.options != null) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    @Override
    public void onTick(Minecraft client) {
        if (client == null || client.player == null || client.level == null) {
            setEnabled(false);
        }
    }

    public void onFrameSync(Minecraft client) {
        if (client == null || client.options == null) return;
        if (isEnabled()) {
            if (client.player == null || client.level == null) {
                setEnabled(false);
                return;
            }
            if (isHoldMode() && getKey() > 0 && !Keybinds.isKeyPressed(getKey())) {
                setEnabled(false);
                return;
            }
            if (client.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        } else if (forceFirstPersonUntilMs > 0L) {
            if (System.currentTimeMillis() <= forceFirstPersonUntilMs) {
                if (client.options.getCameraType() != CameraType.FIRST_PERSON) {
                    client.options.setCameraType(CameraType.FIRST_PERSON);
                }
            } else {
                forceFirstPersonUntilMs = 0L;
            }
        }
    }

    @Override
    public void onDisable() {
        cameraInit = false;
        forceFirstPersonUntilMs = System.currentTimeMillis() + 180L;
        if (mc != null && mc.options != null) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }
}
