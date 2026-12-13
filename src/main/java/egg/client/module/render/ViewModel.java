package egg.client.module.render;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.ButtonSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.Render2D;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

public class ViewModel extends Module {
    private final ModeSetting mode = new ModeSetting("Режим", "Ползунки", "Режим настройки ViewModel", "Ползунки", "Через чат");

    private final SliderSetting mainX = new SliderSetting("Основная рука X", 0.0, -3.0, 3.0, 0.05, "Смещение главной руки по X");
    private final SliderSetting mainY = new SliderSetting("Основная рука Y", 0.0, -3.0, 3.0, 0.05, "Смещение главной руки по Y");
    private final SliderSetting mainZ = new SliderSetting("Основная рука Z", 0.0, -3.0, 3.0, 0.05, "Смещение главной руки по Z");
    private final SliderSetting mainScaleSetting = new SliderSetting("Основная рука Размер", 1.0, 0.2, 5.0, 0.05, "Масштаб главной руки");

    private final SliderSetting offX = new SliderSetting("Вторая рука X", 0.0, -3.0, 3.0, 0.05, "Смещение второй руки по X");
    private final SliderSetting offY = new SliderSetting("Вторая рука Y", 0.0, -3.0, 3.0, 0.05, "Смещение второй руки по Y");
    private final SliderSetting offZ = new SliderSetting("Вторая рука Z", 0.0, -3.0, 3.0, 0.05, "Смещение второй руки по Z");
    private final SliderSetting offScaleSetting = new SliderSetting("Вторая рука Размер", 1.0, 0.2, 5.0, 0.05, "Масштаб второй руки");

    private final ButtonSetting resetBtn = new ButtonSetting("Сбросить позиции", "Сбросить все настройки рук", this::resetLayout);

    private float mainOffsetX;
    private float mainOffsetY;
    private float offOffsetX;
    private float offOffsetY;
    private float mainTargetX;
    private float mainTargetY;
    private float offTargetX;
    private float offTargetY;
    private float mainScaleCurrent = 1.0f;
    private float offScaleCurrent = 1.0f;
    private float mainScaleTarget = 1.0f;
    private float offScaleTarget = 1.0f;

    private InteractionHand activeHand;
    private boolean holding;
    private long lastClickMs;
    private float lastClickX,lastClickY;
    private boolean checkedOffsets;
    private long lastScrollTime;
    private float grabCursorX;
    private float grabCursorY;
    private float grabOffsetX;
    private float grabOffsetY;

    public ViewModel() {
        super("View Model", "Изменяет положение, угол наклона и размер предмета в руке", Category.ESP);
        addSettings(mode, mainX, mainY, mainZ, mainScaleSetting, offX, offY, offZ, offScaleSetting, resetBtn);
        syncFromSettings();
    }

    private void syncFromSettings() {
        this.mainOffsetX = this.mainTargetX = (float) this.mainX.get();
        this.mainOffsetY = this.mainTargetY = (float) this.mainY.get();
        this.mainScaleCurrent = this.mainScaleTarget = (float) this.mainScaleSetting.get();

        this.offOffsetX = this.offTargetX = (float) this.offX.get();
        this.offOffsetY = this.offTargetY = (float) this.offY.get();
        this.offScaleCurrent = this.offScaleTarget = (float) this.offScaleSetting.get();
    }

    private void syncToSettings() {
        this.mainX.set(this.mainTargetX);
        this.mainY.set(this.mainTargetY);
        this.mainScaleSetting.set(this.mainScaleTarget);

        this.offX.set(this.offTargetX);
        this.offY.set(this.offTargetY);
        this.offScaleSetting.set(this.offScaleTarget);
    }

    public void resetLayout() {
        this.holding = false;
        this.activeHand = null;
        this.mainTargetX = this.mainOffsetX = 0.0f;
        this.mainTargetY = this.mainOffsetY = 0.0f;
        this.offTargetX = this.offOffsetX = 0.0f;
        this.offTargetY = this.offOffsetY = 0.0f;
        this.mainScaleTarget = this.mainScaleCurrent = 1.0f;
        this.offScaleTarget = this.offScaleCurrent = 1.0f;
        this.mainZ.set(0.0);
        this.offZ.set(0.0);
        syncToSettings();
    }

    private boolean inChat() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.gui.screen() instanceof ChatScreen;
    }

    public boolean isMouseOverChat(float mouseX, float mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;

        float screenH = mc.getWindow().getGuiScaledHeight();

        if (mouseY >= screenH - 24.0f) {
            return true;
        }

        int rawW = 320;
        int rawH = 140;
        try {
            if (mc.options != null) {
                rawW = ChatComponent.getWidth(mc.options.chatWidth().get());
                rawH = ChatComponent.getHeight(mc.options.chatHeightFocused().get());
            }
        } catch (Throwable ignored) {
        }

        float chatW = (float) Math.max(280.0, rawW);
        float chatH = (float) Math.max(120.0, rawH);
        float chatTop = Math.max(0.0f, screenH - 40.0f - chatH);
        float chatBottom = screenH;
        float chatLeft = 0.0f;
        float chatRight = chatW + 16.0f;

        return mouseX >= chatLeft && mouseX <= chatRight && mouseY >= chatTop && mouseY <= chatBottom;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.holding = false;
        this.activeHand = null;
    }

    public boolean onClick(int button, int action) {
        if (!isEnabled() || !"Через чат".equals(this.mode.get()) || !inChat() || button != 0) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        float mouseX = (float) mc.mouseHandler.xpos() * (float) mc.getWindow().getGuiScaledWidth() / (float) mc.getWindow().getScreenWidth();
        float mouseY = (float) mc.mouseHandler.ypos() * (float) mc.getWindow().getGuiScaledHeight() / (float) mc.getWindow().getScreenHeight();

        if (action == 1) {

            if (isMouseOverChat(mouseX, mouseY) || egg.client.ui.HudEditorScreen.overChatButton(mouseX,mouseY)) {
                return false;
            }

            long now = System.currentTimeMillis();
            boolean doubleClick = now - this.lastClickMs <= 300L
                    && Math.abs(mouseX-lastClickX)<5 && Math.abs(mouseY-lastClickY)<5;
            lastClickX=mouseX;
            lastClickY=mouseY;
            this.lastClickMs = now;
            if (!doubleClick) {
                return false;
            }

            this.activeHand = pickHand(mouseX);
            this.holding = true;
            this.grabCursorX = mouseX;
            this.grabCursorY = mouseY;
            this.grabOffsetX = this.activeHand == InteractionHand.MAIN_HAND ? this.mainTargetX : this.offTargetX;
            this.grabOffsetY = this.activeHand == InteractionHand.MAIN_HAND ? this.mainTargetY : this.offTargetY;
            return true;
        } else if (action == 0) {
            if (this.holding) {
                this.holding = false;
                syncToSettings();
                return true;
            }
        }
        return false;
    }

    public boolean onScroll(double vertical) {
        if (!isEnabled() || !"Через чат".equals(this.mode.get()) || !inChat() || vertical == 0.0) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        float mouseX = (float) mc.mouseHandler.xpos() * (float) mc.getWindow().getGuiScaledWidth() / (float) mc.getWindow().getScreenWidth();
        float mouseY = (float) mc.mouseHandler.ypos() * (float) mc.getWindow().getGuiScaledHeight() / (float) mc.getWindow().getScreenHeight();

        if (isMouseOverChat(mouseX, mouseY) || egg.client.ui.HudEditorScreen.overChatButton(mouseX,mouseY)) {
            return false;
        }

        InteractionHand hand = this.holding && this.activeHand != null ? this.activeHand : pickHand(mouseX);
        if (hand == null) {
            hand = InteractionHand.MAIN_HAND;
        }
        this.activeHand = hand;

        float step = vertical > 0.0 ? 0.08f : -0.08f;
        if (hand == InteractionHand.MAIN_HAND) {
            this.mainScaleTarget = Mth.clamp(this.mainScaleTarget + step, 0.2f, 5.0f);
        } else {
            this.offScaleTarget = Mth.clamp(this.offScaleTarget + step, 0.2f, 5.0f);
        }
        syncToSettings();

        this.lastScrollTime = System.currentTimeMillis();
        return true;
    }

    private InteractionHand pickHand(float mouseX) {
        Minecraft mc = Minecraft.getInstance();
        float halfWidth = mc.getWindow().getGuiScaledWidth() * 0.5f;
        boolean rightSide = mouseX >= halfWidth;
        HumanoidArm mainArm = mc.player != null ? mc.player.getMainArm() : mc.options.mainHand().get();
        boolean mainIsRight = mainArm == HumanoidArm.RIGHT;
        return rightSide == mainIsRight ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    // A lost button release in the old chat drag could pin both axes at their limits.
    private static void recoverCorner(SliderSetting x,SliderSetting y){
        if(Math.abs(x.get())>=2.99 && Math.abs(y.get())>=2.99){
            x.set(0);
            y.set(0);
        }
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        boolean isChatMode = "Через чат".equals(this.mode.get());
        if (!checkedOffsets && mc.player!=null) {
            checkedOffsets=true;
            if (isChatMode) {
                recoverCorner(mainX,mainY);
                recoverCorner(offX,offY);
                syncFromSettings();
            }
        }
        boolean inChatScreen = inChat();
        if (!inChatScreen || !isChatMode || (this.holding && !egg.client.util.InputAccess.isMouseDown(1))) {
            this.holding = false;
        }

        long timeSinceScroll = System.currentTimeMillis() - this.lastScrollTime;

        if (isChatMode && inChatScreen && this.holding && this.activeHand != null) {
            float mouseX = (float) mc.mouseHandler.xpos() * (float) mc.getWindow().getGuiScaledWidth() / (float) mc.getWindow().getScreenWidth();
            float mouseY = (float) mc.mouseHandler.ypos() * (float) mc.getWindow().getGuiScaledHeight() / (float) mc.getWindow().getScreenHeight();

            float screenH = Math.max(1.0f, mc.getWindow().getGuiScaledHeight());
            float factor = 1.1f / screenH;
            float newX = this.grabOffsetX + (mouseX - this.grabCursorX) * factor;
            float newY = this.grabOffsetY - (mouseY - this.grabCursorY) * factor;

            if (this.activeHand == InteractionHand.MAIN_HAND) {
                this.mainTargetX = Mth.clamp(newX, -1.15f, 1.15f);
                this.mainTargetY = Mth.clamp(newY, -.35f, 1.05f);
            } else {
                this.offTargetX = Mth.clamp(newX, -1.15f, 1.15f);
                this.offTargetY = Mth.clamp(newY, -.35f, 1.05f);
            }
            syncToSettings();
        }

        if (isChatMode && inChatScreen && (this.holding || timeSinceScroll < 2500L)) {
            float mouseX = (float) mc.mouseHandler.xpos() * (float) mc.getWindow().getGuiScaledWidth() / (float) mc.getWindow().getScreenWidth();
            float mouseY = (float) mc.mouseHandler.ypos() * (float) mc.getWindow().getGuiScaledHeight() / (float) mc.getWindow().getScreenHeight();

            InteractionHand displayHand = this.activeHand != null ? this.activeHand : pickHand(mouseX);
            String handName = displayHand == InteractionHand.MAIN_HAND ? "Основная рука" : "Вторая рука";
            float scaleVal = displayHand == InteractionHand.MAIN_HAND ? this.mainScaleTarget : this.offScaleTarget;
            float posX = displayHand == InteractionHand.MAIN_HAND ? this.mainTargetX : this.offTargetX;
            float posY = displayHand == InteractionHand.MAIN_HAND ? this.mainTargetY : this.offTargetY;

            String info = String.format("%s: Размер %.2fx | X: %.2f, Y: %.2f", handName, scaleVal, posX, posY);
            Render2D.drawText(context, info, mouseX + 12.0f, mouseY - 12.0f, 0xFFFFFFFF);
        }

        if (!isChatMode || (!inChatScreen && !this.holding && timeSinceScroll > 2000L)) {
            this.mainScaleTarget = (float) this.mainScaleSetting.get();
            this.offScaleTarget = (float) this.offScaleSetting.get();
            this.mainTargetX = (float) this.mainX.get();
            this.mainTargetY = (float) this.mainY.get();
            this.offTargetX = (float) this.offX.get();
            this.offTargetY = (float) this.offY.get();
        }

        float follow = this.holding ? 1.0f : 0.45f;
        this.mainOffsetX += (this.mainTargetX - this.mainOffsetX) * follow;
        this.mainOffsetY += (this.mainTargetY - this.mainOffsetY) * follow;
        this.offOffsetX += (this.offTargetX - this.offOffsetX) * follow;
        this.offOffsetY += (this.offTargetY - this.offOffsetY) * follow;

        this.mainScaleCurrent += (this.mainScaleTarget - this.mainScaleCurrent) * 0.35f;
        this.offScaleCurrent += (this.offScaleTarget - this.offScaleCurrent) * 0.35f;
    }

    public void applyTransform(PoseStack matrix, InteractionHand hand) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();

        boolean isMain = hand == InteractionHand.MAIN_HAND;
        float x = isMain ? this.mainOffsetX : this.offOffsetX;
        float y = isMain ? this.mainOffsetY : this.offOffsetY;
        float z = isMain ? (float) this.mainZ.get() : (float) this.offZ.get();
        float scale = isMain ? this.mainScaleCurrent : this.offScaleCurrent;

        matrix.translate(x, y, z);
        if (scale != 1.0f) {
            HumanoidArm mainArm = mc.player != null ? mc.player.getMainArm() : mc.options.mainHand().get();
            HumanoidArm arm = isMain ? mainArm : mainArm.getOpposite();
            float px = (arm == HumanoidArm.RIGHT ? 0.56f : -0.56f);
            float py = -0.52f;
            float pz = -0.72f;

            matrix.translate(px, py, pz);
            matrix.scale(scale, scale, scale);
            matrix.translate(-px, -py, -pz);
        }
    }
}
