package egg.client.module.render;
import egg.client.render.hud.WidgetLayout;
import egg.client.render.hud.TargetLayout.Spec;

import egg.client.util.InputAccess;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.config.ConfigManager;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.Render2D;
import egg.client.render.hud.HudContextMenu;
import egg.client.render.hud.HudSnapHelper;
import egg.client.render.hud.Keycap;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.animation.Animation;
import egg.client.util.animation.Easing;


import java.util.*;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

public class Keybinds extends Module implements WidgetLayout.Editable {
    private final WidgetLayout layout = new WidgetLayout(this,132,42,2,
            new Spec("Заголовок",8,5,85,11),
            new Spec("Количество",113,7,9,7),
            new Spec("Название",8,22,74,14),
            new Spec("Клавиша",88,21,36,16));
    @Override public WidgetLayout parts(){return layout;}
    @Override public void previewParts(GuiGraphicsExtractor context,float x,float y,float zoom){
        layout.preview(x,y,zoom,Interface.getInstance().getWatermarkBgColor(),opacity.get());
        drawBinding(0,"ThirdPerson","L Alt",true,0,1,3);
    }
    private void drawBinding(int row,String name,String key,boolean enabled,float press,float alpha,int count){
        if(row==0){
            layout.cell(0,0).text("Кейбинды",10,ColorUtil.withAlphaFloat(0xFFFFFFFF,layout.alpha),false);
            layout.cell(1,0).text(Integer.toString(count),8,ColorUtil.withAlphaFloat(Theme.getAccent(),layout.alpha),true);
        }
        layout.cell(2,row).text(name,9.8f,ColorUtil.withAlphaFloat(enabled?0xFFF4F6FE:0xFFA0A8B8,alpha),false);
        var c=layout.cell(3,row);
        if(c.visible()) Keycap.draw(null,c.x(),c.cy(),c.w(),c.scale(),key,alpha,press,Theme.getAccent());
    }

    private static Keybinds instance;

    public static Keybinds getInstance() {
        return instance;
    }

    private final BooleanSetting showHeader = new BooleanSetting("Шапка", true, "Отображать заголовок Кейбинды");
    private final BooleanSetting onlyEnabled = new BooleanSetting("Только активные", false, "Отображать только включенные модули");
    private final SliderSetting rounding = new SliderSetting("Скругление", 6.0, 0.0, 16.0, 0.5, "Скругление углов плашки");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 175.0, 10.0, 255.0, 5.0, "Прозрачность фона карточки");
    private final SliderSetting posX = new SliderSetting("X", 0.015, 0.0, 1.0, 0.001, "Позиция X");
    private final SliderSetting posY = new SliderSetting("Y", 0.38, 0.0, 1.0, 0.001, "Позиция Y");
    private final SliderSetting scale = new SliderSetting("Размер", 1.0, 0.5, 1.5, 0.05, "Масштаб элемента");

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;
    private final HudContextMenu contextMenu = new HudContextMenu("Кейбинды");
    private HudSnapHelper.SnapResult currentSnap = null;

    private float lastX = 20.0f;
    private float lastY = 160.0f;
    private float lastW = 95.0f;
    private float lastH = 45.0f;
    private float animatedY = -1.0f;

    @Override
    public void onDisable() {
        animatedY = -1.0f;
    }

    public float getLastX() { return lastX; }
    public float getLastY() { return lastY; }
    public float getLastW() { return lastW; }
    public float getLastH() { return lastH; }

    private final List<KeybindItem> animatedItems = new ArrayList<>();

    public Keybinds() {
        super("Keybinds", "Показывает список назначенных клавиш и состояние модулей", Category.ESP);
        instance = this;

        posX.setVisible(() -> false);
        posY.setVisible(() -> false);

        contextMenu.addToggle("Шапка", () -> showHeader.isEnabled(), () -> { layout.custom.set(false); showHeader.toggle(); });
        contextMenu.addToggle("Только активные", () -> onlyEnabled.isEnabled(), () -> onlyEnabled.toggle());

        addSettings(showHeader, onlyEnabled, rounding, opacity, scale, posX, posY);
        setEnabled(true);
    }

    public static String formatKey(int key) {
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
        // SDL returns long names for special keys. Resolve those before looking up printable keys.
        return switch (key) {
            case InputConstants.KEY_LSHIFT -> "L Shift";
            case InputConstants.KEY_RSHIFT -> "R Shift";
            case InputConstants.KEY_LCONTROL -> "L Ctrl";
            case InputConstants.KEY_RCONTROL -> "R Ctrl";
            case InputConstants.KEY_LALT -> "L Alt";
            case InputConstants.KEY_RALT -> "R Alt";
            case InputConstants.KEY_PAGEUP -> "PgUp";
            case InputConstants.KEY_PAGEDOWN -> "PgDn";
            case InputConstants.KEY_INSERT -> "Ins";
            case InputConstants.KEY_DELETE -> "Del";
            case InputConstants.KEY_ESCAPE -> "Esc";
            case InputConstants.KEY_SPACE -> "Space";
            case InputConstants.KEY_CAPSLOCK -> "Caps";
            case InputConstants.KEY_SCROLLLOCK -> "ScrLk";
            case InputConstants.KEY_NUMLOCK -> "Num";
            case InputConstants.KEY_PRINTSCREEN -> "PrtSc";
            case InputConstants.KEY_RETURN -> "Enter";
            case InputConstants.KEY_BACKSPACE -> "Back";
            default -> {
                String name = InputAccess.keyName(key);
                if (name == null || name.isBlank()) yield "K" + key;
                if (name.startsWith("Keypad ")) yield "Num " + name.substring(7);
                yield name.length() == 1 ? name.toUpperCase(Locale.ROOT) : name;
            }
        };
    }

    public static boolean isKeyPressed(int key) {
        if (key <= 0) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        long handle = mc.getWindow().handle();
        if (handle == 0L) return false;
        try {
            if (key >= 1000) {
                int btn = key - 1000;
                return InputAccess.isMouseDown(InputAccess.sdlMouseButton(btn));
            } else {
                return InputConstants.isKeyDown(key);
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        Interface iface = Interface.getInstance();
        float combatAlpha = iface != null ? iface.getCombatAlphaFactor("keybinds") : 1.0f;
        float combatScale = iface != null ? iface.getCombatScaleFactor("keybinds") : 1.0f;
        float s = scale.getValueFloat() * combatScale;

        boolean inChat = (mc.gui.screen() instanceof ChatScreen || mc.gui.screen() instanceof egg.client.ui.HudEditorScreen);

        List<Module> boundModules = new ArrayList<>();
        ModuleManager mm = ModuleManager.getInstance();
        if (mm != null) {
            for (Module m : mm.getModules()) {
                if (m.isBlocked()) continue;
                if (m.getKey() > 0) {
                    if (!onlyEnabled.get() || m.isEnabled()) {
                        boundModules.add(m);
                    }
                }
            }
        }

        updateAnimatedItems(boundModules, inChat);

        List<KeybindItem> visibleItems = new ArrayList<>();
        for (KeybindItem item : animatedItems) {
            if (item.anim.getValue() > 0.005f) {
                visibleItems.add(item);
            }
        }

        if (visibleItems.isEmpty() && !inChat) return;

        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        if(layout.custom.get()){
            layout.place(posX.getValueFloat(),posY.getValueFloat(),s,
                    visibleItems.size(),false,combatAlpha,Interface.getInstance().getWatermarkBgColor(),opacity.get());
            lastX=layout.x; lastY=layout.y; lastW=layout.w; lastH=layout.h;
            int row=0;
            for(KeybindItem item:visibleItems){
                item.pressAnim.setTarget(item.isPressed()?1:0);
                drawBinding(row++,item.getName(),item.getKeyStr(),item.isEnabled(),item.pressAnim.getValue(),
                        item.anim.getValue()*combatAlpha,visibleItems.size());
            }
            DrawBatcher.flushPending();
            return;
        }
        float maxNameW = Fonts.b.a("Кейбинды", 11.0f * s);
        float maxBadgeW = 19f * s;
        for (KeybindItem item : visibleItems) {
            float nw = Fonts.b.a(item.getName(), 10.0f * s);
            if (nw > maxNameW) maxNameW = nw;
            float bw = Keycap.width(item.getKeyStr(), s);
            if (bw > maxBadgeW) maxBadgeW = bw;
        }

        float cardW = Math.max(98.0f * s, maxNameW + maxBadgeW + 28.0f * s);
        float headerH = showHeader.get() ? 19.0f * s : 4.0f * s;
        float rowH = 17f * s;
        float rowGap = 3.0f * s;
        float padBottom = 4.0f * s;

        float totalRowsH = 0.0f;
        for (KeybindItem item : visibleItems) {
            totalRowsH += (rowH + rowGap) * item.anim.getValue();
        }
        float cardH = headerH + totalRowsH + padBottom;

        float radius = rounding.getValueFloat() * s;

        int baseBg = iface != null ? iface.getWatermarkBgColor() : 0xFF14151E;
        float op = opacity.getValueFloat() / 255.0f;
        int bgAlpha = (int) (op * 255.0f * combatAlpha);
        int finalBg = ColorUtil.rgba(ColorUtil.red(baseBg), ColorUtil.green(baseBg), ColorUtil.blue(baseBg), bgAlpha);
        int borderColor = ColorUtil.rgba(255, 255, 255, (int) (22 * combatAlpha));

        float userX = posX.getValueFloat() * (screenW - cardW);
        float userY = posY.getValueFloat() * (screenH - cardH);
        float px = Math.clamp(userX, 4.0f, screenW - cardW - 4.0f);
        float py = Math.clamp(userY, 15.0f, screenH - cardH - 15.0f);

        float targetY = iface != null ? iface.getAdjustedY(px, py, cardW, cardH) : py;
        if (dragging || animatedY < 0.0f) {
            animatedY = dragging ? py : targetY;
        } else if (Math.abs(animatedY - targetY) > 0.1f) {
            animatedY += (targetY - animatedY) * 0.25f;
        } else {
            animatedY = targetY;
        }
        py = animatedY;

        this.lastX = px;
        this.lastY = py;
        this.lastW = cardW;
        this.lastH = cardH;

        Interface.drawHudShadow(null, px, py, cardW, cardH, radius, combatAlpha, s);
        Draw2DProcessor.INSTANCE.drawPanelBlur(null, px, py, cardW, cardH, radius, combatAlpha);
        Draw2DProcessor.INSTANCE.drawRect(null, px, py, cardW, cardH, radius, finalBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, px, py, cardW, cardH, radius, 0.8f, borderColor);

        if (iface != null && iface.isHudThemeGradient()) {
            int gradC = iface.computeHudGradientColor(iface.getHudGradientStrength(), combatAlpha);
            Draw2DProcessor.INSTANCE.drawGradient(null, px, py, cardW, cardH, radius, gradC, 0x00000000, 0x00000000, gradC);
        }
        DrawBatcher.flushPending();
        if (iface != null && iface.isHudThemeGradient() && combatAlpha > 0.15f) {
            Render2D.drawDiagonalSheen(context, px, py, cardW, cardH, radius, 800L, combatAlpha);
        }

        if (showHeader.get()) {
            Fonts.d.a(null, "Кейбинды", px + 8.0f * s, py + 5.0f * s, 10.5f * s, ColorUtil.rgba(255, 255, 255, (int) (245 * combatAlpha)));
            Draw2DProcessor.INSTANCE.drawRect(null, px + 7.0f * s, py + headerH - 1.5f * s, cardW - 14.0f * s, 1.0f, 0.0f, ColorUtil.rgba(255, 255, 255, (int) (18 * combatAlpha)));
        }

        float curY = py + headerH + 2.0f * s;
        for (KeybindItem item : visibleItems) {
            float anim = item.anim.getValue();
            if (anim <= 0.005f) continue;

            float rowAlpha = anim * combatAlpha;
            float effectiveH = (rowH + rowGap) * anim;
            float rowCenterY = curY + rowH / 2.0f;

            boolean pressed = item.isPressed();
            item.pressAnim.setTarget(pressed ? 1.0f : 0.0f);
            float pressT = item.pressAnim.getValue();

            boolean enabled = item.isEnabled();
            int baseNameColor = enabled ? 0xFFF0F3FA : 0xFFA0A8B8;
            int nameColor = ColorUtil.interpolate(baseNameColor, 0xFFFFFFFF, pressT);
            nameColor = ColorUtil.withAlphaFloat(nameColor, rowAlpha);

            float nameFontSize = 9.8f * s;
            float nameX = px + 8.0f * s;
            float nameY = rowCenterY - Fonts.b.a(nameFontSize) / 2.0f;
            Fonts.b.a(null, item.getName(), nameX, nameY, nameFontSize, nameColor);

            Keycap.draw(null, px + cardW - 8f * s - maxBadgeW, rowCenterY, maxBadgeW, s,
                    item.getKeyStr(), rowAlpha, pressT, Theme.getAccent());

            curY += effectiveH;
        }

        DrawBatcher.flushPending();
    }

    private void updateAnimatedItems(List<Module> boundModules, boolean inChat) {
        if (boundModules.isEmpty() && inChat) {
            String[][] previews = new String[][]{
                    {"ThirdPerson", "M4"},
                    {"Sprint", "V"},
                    {"FullBright", "B"}
            };
            for (String[] p : previews) {
                KeybindItem found = null;
                for (KeybindItem item : animatedItems) {
                    if (item.isPreview && p[0].equals(item.previewName)) {
                        found = item;
                        break;
                    }
                }
                if (found != null) {
                    if (found.removing) {
                        found.removing = false;
                        found.anim.setTarget(1.0f);
                    }
                } else {
                    KeybindItem newItem = new KeybindItem(p[0], p[1]);
                    newItem.anim.setValue(0.0f);
                    newItem.anim.setTarget(1.0f);
                    animatedItems.add(newItem);
                }
            }

            for (KeybindItem item : animatedItems) {
                if (!item.isPreview && !item.removing) {
                    item.removing = true;
                    item.anim.setTarget(0.0f);
                }
            }
        } else {
            for (Module m : boundModules) {
                KeybindItem found = null;
                for (KeybindItem item : animatedItems) {
                    if (!item.isPreview && item.module == m) {
                        found = item;
                        break;
                    }
                }
                if (found != null) {
                    if (found.removing) {
                        found.removing = false;
                        found.anim.setTarget(1.0f);
                    }
                } else {
                    KeybindItem newItem = new KeybindItem(m);
                    newItem.anim.setValue(0.0f);
                    newItem.anim.setTarget(1.0f);
                    animatedItems.add(newItem);
                }
            }

            for (KeybindItem item : animatedItems) {
                if (item.isPreview) {
                    if (!item.removing) {
                        item.removing = true;
                        item.anim.setTarget(0.0f);
                    }
                } else {
                    if (!boundModules.contains(item.module) && !item.removing) {
                        item.removing = true;
                        item.anim.setTarget(0.0f);
                    }
                }
            }
        }

        Iterator<KeybindItem> it = animatedItems.iterator();
        while (it.hasNext()) {
            KeybindItem item = it.next();
            if (item.removing && item.anim.getValue() <= 0.005f) {
                it.remove();
            }
        }
    }

    public void renderChatOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        var bounds = new HudSnapHelper.HudElementBounds("keybinds", lastX, lastY, lastW, lastH);
        int scalePercent = Math.round(scale.getValueFloat() * 100.0f);
        if (dragging) {
            onChatMouseDragged(mouseX, mouseY, 0);
            HudSnapHelper.renderDragOverlay(bounds, currentSnap, screenW, screenH, scalePercent);
        } else {
            HudSnapHelper.renderHoverOverlay(bounds, screenW, screenH, mouseX, mouseY, scalePercent);
        }

        if (contextMenu.isOpen()) {
            contextMenu.setScale(scale.getValueFloat());
            contextMenu.render(context, mouseX, mouseY);
        }
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isEnabled()) return false;
        boolean inside = mouseX >= lastX - 2.0f && mouseX <= lastX + lastW + 2.0f && mouseY >= lastY - 2.0f && mouseY <= lastY + lastH + 2.0f;
        if (inside) {
            double cur = scale.getValue();
            double step = amount > 0 ? 0.05 : -0.05;
            scale.setValue(Math.clamp(Math.round((cur + step) * 100.0) / 100.0, 0.5, 1.5));
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseClicked(double mx, double my, int button) {
        if (!isEnabled()) return false;
        if (contextMenu.isOpen()) {
            contextMenu.setScale(scale.getValueFloat());
            if (contextMenu.mouseClicked(mx, my, button)) return true;
        }

        boolean inside = mx >= lastX - 2.0f && mx <= lastX + lastW + 2.0f && my >= lastY - 2.0f && my <= lastY + lastH + 2.0f;
        if (inside) {
            if (button == 1) {
                contextMenu.openSmart("keybinds", lastX, lastY, lastW, lastH, (float) mx, (float) my, scale.getValueFloat());
                return true;
            } else if (button == 0) {
                this.dragging = true;
                this.dragOffsetX = (float) mx - lastX;
                this.dragOffsetY = (float) my - lastY;
                return true;
            }
        }
        return false;
    }

    public void onChatMouseReleased(double mx, double my, int button) {
        if (button == 0 && this.dragging) {
            this.dragging = false;
            this.currentSnap = null;
            ConfigManager.save();
        }
    }

    public void onChatMouseDragged(double mx, double my, int button) {
        if (this.dragging && button == 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return;
            float screenW = mc.getWindow().getGuiScaledWidth();
            float screenH = mc.getWindow().getGuiScaledHeight();

            float proposedX = (float) mx - dragOffsetX;
            float proposedY = (float) my - dragOffsetY;

            HudSnapHelper.SnapResult snap = HudSnapHelper.calculateSnap("keybinds", proposedX, proposedY, lastW, lastH, screenW, screenH);
            this.currentSnap = snap;

            float maxAvailX = Math.max(1.0f, screenW - lastW);
            float maxAvailY = Math.max(1.0f, screenH - lastH);

            posX.setValue(Math.clamp(snap.snappedX / maxAvailX, 0.0, 1.0));
            posY.setValue(Math.clamp(snap.snappedY / maxAvailY, 0.0, 1.0));
        }
    }

    private static class KeybindItem {
        final Module module;
        final String previewName;
        final String previewKey;
        final boolean isPreview;
        final Animation anim = new Animation(0.0f, 220L, Easing.EASE_OUT_CUBIC);
        final Animation pressAnim = new Animation(0.0f, 130L, Easing.EASE_OUT_CUBIC);
        boolean removing = false;

        KeybindItem(Module module) {
            this.module = module;
            this.previewName = null;
            this.previewKey = null;
            this.isPreview = false;
        }

        KeybindItem(String name, String key) {
            this.module = null;
            this.previewName = name;
            this.previewKey = key;
            this.isPreview = true;
        }

        String getName() {
            return isPreview ? previewName : module.getName();
        }

        String getKeyStr() {
            return isPreview ? previewKey : formatKey(module.getKey());
        }

        boolean isEnabled() {
            return isPreview || module.isEnabled();
        }

        boolean isPressed() {
            if (isPreview) return false;
            return Keybinds.isKeyPressed(module.getKey());
        }
    }
}
