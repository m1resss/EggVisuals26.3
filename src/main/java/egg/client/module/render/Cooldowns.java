package egg.client.module.render;
import egg.client.render.hud.WidgetLayout;
import egg.client.render.hud.TargetLayout.Spec;

import egg.client.config.ConfigManager;
import egg.client.mixin.ItemCooldownEntryAccessor;
import egg.client.mixin.ItemCooldownManagerAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.hud.HudSnapHelper;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import java.util.*;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class Cooldowns extends Module implements WidgetLayout.Editable {
    private final WidgetLayout layout = new WidgetLayout(this,62,32,0,
            new Spec("Кольцо",5,5,22,22),
            new Spec("Предмет",9,9,14,14),
            new Spec("Время",30,9,28,14));
    @Override public WidgetLayout parts(){return layout;}
    @Override public void previewParts(GuiGraphicsExtractor context,float x,float y,float zoom){
        layout.preview(x,y,zoom,bgColor.get(),opacity.get());
        drawTimerPart(context,0,new ItemStack(Items.ENDER_PEARL),9.5f,.65f);
    }
    private void drawTimerPart(GuiGraphicsExtractor g,int row,ItemStack stack,float seconds,float progress){
        var ring=layout.cell(0,row);
        int color=ColorUtil.lerp(Theme.getAccent(),0xFFFFFFFF,Math.clamp(1f-seconds,.2f,1f));
        if(ring.visible())Draw2DProcessor.INSTANCE.drawTimerRing(ring.cx(),ring.cy(),ring.w()*.42f,ring.w()*.49f,
                progress,ColorUtil.withAlphaFloat(0x26FFFFFF,layout.alpha),ColorUtil.withAlphaFloat(color,layout.alpha));
        layout.cell(1,row).item(g,stack);
        layout.cell(2,row).text(formatTime(seconds),11,ColorUtil.withAlphaFloat(0xFFF2F6FF,layout.alpha),true);
    }

    private static Cooldowns instance;

    public static Cooldowns getInstance() {
        return instance;
    }

    private final SliderSetting posX = new SliderSetting("X", 0.5, 0.0, 1.0, 0.001, "Позиция X");
    private final SliderSetting posY = new SliderSetting("Y", 0.76, 0.0, 1.0, 0.001, "Позиция Y");
    private final ColorSetting bgColor = new ColorSetting("Цвет фона", (int) 0xC4151515L, "Цвет фона капсулы кулдаунов");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 175.0, 10.0, 255.0, 5.0, "Прозрачность фона кулдаунов");
    private final SliderSetting scale = new SliderSetting("Размер", 1.0, 0.5, 1.5, 0.05, "Масштаб худа");
    private final BooleanSetting hudThemeGradient = new BooleanSetting("Градиент HUD", true, "Мягкий градиент по бокам капсулы");
    private final SliderSetting hudGradientStrength = new SliderSetting("Сила градиента", 60.0, 5.0, 100.0, 5.0, "Интенсивность градиента");
    private final BooleanSetting hotbarTimer = new BooleanSetting("Таймер в хотбаре", false, "Показывает оставшийся кулдаун поверх предметов в хотбаре");

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;
    private HudSnapHelper.SnapResult currentSnap = null;

    private float lastX = 200.0f;
    private float lastY = 300.0f;
    private float lastW = 100.0f;
    private float lastH = 34.0f;
    private float animatedY = -1.0f;
    private long lastFrame;

    @Override
    public void onDisable() {
        animatedY = -1.0f;
    }

    public float getLastX() { return lastX; }
    public float getLastY() { return lastY; }
    public float getLastW() { return lastW; }
    public float getLastH() { return lastH; }

    private static class DisplayEntry {
        final Identifier id;
        final ItemStack stack;
        final float remainingSec;
        final float progress;

        DisplayEntry(Identifier id, ItemStack stack, float remainingSec, float progress) {
            this.id = id;
            this.stack = stack;
            this.remainingSec = remainingSec;
            this.progress = progress;
        }
    }

    private static final Set<Item> BLACKLIST_ITEMS = Set.of(
            Items.ELYTRA,
            Items.FIREWORK_ROCKET,
            Items.FIREWORK_STAR,
            Items.SLIME_BLOCK,
            Items.WATER_BUCKET
    );

    public Cooldowns() {
        super("Cooldowns", "Показывает оставшееся время перезарядки предметов", Category.ESP);
        instance = this;
        posX.setVisible(() -> false);
        posY.setVisible(() -> false);
        addSettings(bgColor, opacity, scale, hudThemeGradient, hudGradientStrength, hotbarTimer, posX, posY);
        setEnabled(true);
    }

    public void drawHotbarTimer(GuiGraphicsExtractor context, int x, int y, Player player, ItemStack stack) {
        if (!isEnabled() || !hotbarTimer.get() || stack.isEmpty()) return;
        var manager = player.getCooldowns();
        var accessor = (ItemCooldownManagerAccessor) manager;
        if (!(accessor.getEntries().get(manager.getCooldownGroup(stack)) instanceof ItemCooldownEntryAccessor entry)) return;
        int ticksLeft = entry.getEndTick() - accessor.getTick();
        if (ticksLeft <= 0) return;

        int seconds = (int) Math.ceil(ticksLeft / 20.0);
        String label = seconds < 60 ? Integer.toString(seconds)
                : seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
        var font = Minecraft.getInstance().font;
        int textWidth = font.width(label);
        float scale = Math.min(0.8f, 17f / (textWidth + 4));
        var matrices = context.pose();
        context.nextStratum();
        matrices.pushMatrix();
        matrices.translate(x + 8f - (textWidth + 4) * scale / 2f, y - 1f);
        matrices.scale(scale, scale);
        context.fill(0, 0, textWidth + 4, 10, 0xDF171921);
        context.text(font, label, 2, 1, 0xFFF4F4FC, false);
        matrices.popMatrix();
    }

    private boolean isBlacklisted(Identifier id, Item item) {
        if (item != null && BLACKLIST_ITEMS.contains(item)) return true;
        if (id != null) {
            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("elytra") || path.contains("firework") || path.contains("slime_block") || path.equals("slime") || path.contains("water_bucket")) {
                return true;
            }
        }
        return false;
    }

    private List<DisplayEntry> collectCooldowns(Minecraft mc, float partialTick) {
        if (mc.player == null) return Collections.emptyList();

        ItemCooldownManagerAccessor mgr = (ItemCooldownManagerAccessor) (Object) mc.player.getCooldowns();
        if (mgr == null) return Collections.emptyList();

        Map<Identifier, Object> entries = mgr.getEntries();
        if (entries == null || entries.isEmpty()) return Collections.emptyList();

        int curTick = mgr.getTick();
        List<DisplayEntry> list = new ArrayList<>();

        for (Map.Entry<Identifier, Object> e : entries.entrySet()) {
            Identifier id = e.getKey();
            Object val = e.getValue();
            if (!(val instanceof ItemCooldownEntryAccessor entry)) continue;

            int startTick = entry.getStartTick();
            int endTick = entry.getEndTick();
            int remainingTicks = endTick - curTick;
            if (remainingTicks <= 0) continue;

            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (isBlacklisted(id, item)) continue;

            ItemStack stack = item != null ? new ItemStack(item) : ItemStack.EMPTY;
            int totalTicks = Math.max(1, endTick - startTick);
            float ticks = Math.max(0.001f, remainingTicks - partialTick);
            float remainingFrac = Math.min(1f, ticks / totalTicks);
            float remainingSec = ticks / 20f;

            list.add(new DisplayEntry(id, stack, remainingSec, remainingFrac));
        }

        list.sort(Comparator.comparingDouble((DisplayEntry a) -> a.remainingSec).thenComparing(a -> a.id));
        return list;
    }

    private static String formatTime(float seconds) {
        int tenths = Math.max(1, (int) Math.ceil(seconds * 10f));
        if (tenths < 100) return tenths / 10 + "." + tenths % 10 + "s";
        int whole = (tenths + 9) / 10;
        if (whole < 60) return whole + "s";
        return whole / 60 + ":" + (whole % 60 < 10 ? "0" : "") + whole % 60;
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        boolean inChat = (mc.gui.screen() instanceof ChatScreen || mc.gui.screen() instanceof egg.client.ui.HudEditorScreen);
        List<DisplayEntry> list = collectCooldowns(mc, tickCounter == null ? 0f : tickCounter.getGameTimeDeltaPartialTick(false));

        if (list.isEmpty()) {
            if (!inChat) return;
            list = List.of(
                    new DisplayEntry(Identifier.fromNamespaceAndPath("minecraft", "ender_pearl"), new ItemStack(Items.ENDER_PEARL), 9.5f, 0.65f),
                    new DisplayEntry(Identifier.fromNamespaceAndPath("minecraft", "chorus_fruit"), new ItemStack(Items.CHORUS_FRUIT), 1.2f, 0.15f),
                    new DisplayEntry(Identifier.fromNamespaceAndPath("minecraft", "sugar"), new ItemStack(Items.SUGAR), 14.0f, 0.90f)
            );
        }

        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        Interface iface = Interface.getInstance();
        float combatAlpha = iface != null ? iface.getCombatAlphaFactor("cooldowns") : 1.0f;
        float combatScale = iface != null ? iface.getCombatScaleFactor("cooldowns") : 1.0f;
        if (combatAlpha <= 0.01f) return;

        float s = scale.getValueFloat() * combatScale;

        if(layout.custom.get()){
            layout.place(posX.getValueFloat(),posY.getValueFloat(),s,
                    list.size(),true,combatAlpha,bgColor.get(),opacity.get());
            lastX=layout.x; lastY=layout.y; lastW=layout.w; lastH=layout.h;
            for(int i=0;i<list.size();i++){
                DisplayEntry e=list.get(i);
                drawTimerPart(context,i,e.stack,e.remainingSec,e.progress);
            }
            DrawBatcher.flushPending();
            return;
        }
        int count = list.size();
        float slotW = 58f * s;
        float slotH = 30f * s;
        int columns = Math.clamp((int) ((screenW - 8f) / slotW), 1, count);
        int rows = (count + columns - 1) / columns;
        float pillW = columns * slotW;
        float pillH = rows * slotH;
        float pillRadius = (rows == 1 ? 15f : 11f) * s;

        float userX = posX.getValueFloat() * (screenW - pillW);
        float userY = posY.getValueFloat() * (screenH - pillH);
        float px = Math.clamp(userX, 4.0f, Math.max(4.0f, screenW - pillW - 4.0f));
        float py = Math.clamp(userY, 15.0f, Math.max(15.0f, screenH - pillH - 15.0f));

        float targetY = iface != null ? iface.getAdjustedY(px, py, pillW, pillH) : py;
        long now = System.nanoTime();
        float dt = (now - lastFrame) * 1.0e-9f;
        lastFrame = now;
        if (dragging || animatedY < 0.0f || dt > 0.25f) {
            animatedY = dragging ? py : targetY;
        } else if (Math.abs(animatedY - targetY) > 0.1f) {
            animatedY += (targetY - animatedY) * (1f - (float) Math.exp(-18f * dt));
        } else {
            animatedY = targetY;
        }
        py = animatedY;

        this.lastX = px;
        this.lastY = py;
        this.lastW = pillW;
        this.lastH = pillH;

        float op = opacity.getValueFloat() / 255.0f;
        int c = bgColor.get();
        if (Interface.isHudBlurEnabled() && c == 0xC4151515) c = 0xC4030B0E;
        int finalBg = ColorUtil.rgba(ColorUtil.red(c), ColorUtil.green(c), ColorUtil.blue(c), (int) (op * 255.0f * combatAlpha));

        Interface.drawHudShadow(null, px, py, pillW, pillH, pillRadius, combatAlpha, s);
        Draw2DProcessor.INSTANCE.drawPanelBlur(null, px, py, pillW, pillH, pillRadius, combatAlpha);
        Draw2DProcessor.INSTANCE.drawRect(null, px, py, pillW, pillH, pillRadius, finalBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, px, py, pillW, pillH, pillRadius, 0.8f, ColorUtil.rgba(255, 255, 255, (int) (22 * combatAlpha)));

        if (hudThemeGradient.isEnabled()) {
            int gradC = iface != null ? iface.computeHudGradientColor(hudGradientStrength.getValueFloat(), combatAlpha)
                    : ColorUtil.rgba(168, 85, 247, (int) ((hudGradientStrength.getValueFloat() / 100.0f) * 45.0f * combatAlpha));
            Draw2DProcessor.INSTANCE.drawGradient(null, px, py, pillW, pillH, pillRadius, gradC, 0x00000000, 0x00000000, gradC);
        }
        DrawBatcher.flushPending();

        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, 0.18f);
        int track = ColorUtil.withAlphaFloat(0x24FFFFFF, combatAlpha);
        for (int i = 0; i < count; i++) {
            DisplayEntry entry = list.get(i);
            int row = i / columns;
            int col = i % columns;
            int rowCount = Math.min(columns, count - row * columns);
            float left = px + (pillW - rowCount * slotW) * 0.5f + col * slotW;
            float cx = left + 16f * s;
            float cy = py + (row + 0.5f) * slotH;
            float ready = Math.clamp(1f - entry.remainingSec, 0f, 1f);
            int ring = ColorUtil.lerp(accent, 0xFFFFFFFF, ready);
            Draw2DProcessor.INSTANCE.drawTimerRing(cx, cy, 9.25f * s, 10.6f * s, entry.progress,
                    track, ColorUtil.withAlphaFloat(ring, combatAlpha));

            if (col > 0) {
                Draw2DProcessor.INSTANCE.drawRect(null, left - 0.35f * s, cy - 6f * s,
                        0.7f * s, 12f * s, 0.35f * s, ColorUtil.withAlphaFloat(0x22FFFFFF, combatAlpha));
            }
            String label = formatTime(entry.remainingSec);
            float font = 11f * s;
            float width = Fonts.b.a(label, font);
            if (width > 25f * s) font *= 25f * s / width;
            float tx = left + 41f * s - Fonts.b.a(label, font) * 0.5f;
            int textColor = ColorUtil.lerp(0xFFE0E7EE, 0xFFFFFFFF, ready);
            Fonts.b.a(null, label, tx, cy - Fonts.b.a(font) * 0.5f, font,
                    ColorUtil.withAlphaFloat(textColor, combatAlpha));

            if (entry.stack.isEmpty()) {
                Fonts.b.a(null, "?", cx - Fonts.b.a("?", font) / 2f, cy - Fonts.b.a(font) / 2f,
                        font, ColorUtil.withAlphaFloat(ring, combatAlpha));
            } else {
                context.pose().pushMatrix();
                context.pose().translate(cx, cy);
                context.pose().scale(0.84f * s, 0.84f * s);
                context.pose().translate(-8f, -8f);
                context.item(entry.stack, 0, 0);
                context.pose().popMatrix();
            }
        }
        DrawBatcher.flushPending();
    }

    public void renderChatOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        var bounds = new HudSnapHelper.HudElementBounds("cooldowns", lastX, lastY, lastW, lastH);
        int scalePercent = Math.round(scale.getValueFloat() * 100.0f);
        if (dragging) {
            onChatMouseDragged(mouseX, mouseY, 0);
            HudSnapHelper.renderDragOverlay(bounds, currentSnap, screenW, screenH, scalePercent);
        } else {
            HudSnapHelper.renderHoverOverlay(bounds, screenW, screenH, mouseX, mouseY, scalePercent);
        }
        DrawBatcher.flushPending();
    }

    public boolean onChatMouseClicked(double mouseX, double mouseY, int button) {
        if (!isEnabled()) return false;
        boolean inside = mouseX >= lastX - 3.0f && mouseX <= lastX + lastW + 3.0f && mouseY >= lastY - 3.0f && mouseY <= lastY + lastH + 3.0f;
        if (inside && button == 0) {
            dragging = true;
            dragOffsetX = (float) mouseX - lastX;
            dragOffsetY = (float) mouseY - lastY;
            return true;
        }
        return false;
    }

    public boolean onChatMouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && dragging) {
            dragging = false;
            currentSnap = null;
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseDragged(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return false;
            int screenW = mc.getWindow().getGuiScaledWidth();
            int screenH = mc.getWindow().getGuiScaledHeight();

            float proposedX = (float) mouseX - dragOffsetX;
            float proposedY = (float) mouseY - dragOffsetY;

            HudSnapHelper.SnapResult snap = HudSnapHelper.calculateSnap("cooldowns", proposedX, proposedY, lastW, lastH, screenW, screenH);
            this.currentSnap = snap;

            float maxAvailX = Math.max(1.0f, screenW - lastW);
            float maxAvailY = Math.max(1.0f, screenH - lastH);

            posX.setValue(Math.clamp(snap.snappedX / maxAvailX, 0.0, 1.0));
            posY.setValue(Math.clamp(snap.snappedY / maxAvailY, 0.0, 1.0));
            return true;
        }
        return false;
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isEnabled()) return false;
        boolean inside = mouseX >= lastX - 5.0f && mouseX <= lastX + lastW + 5.0f && mouseY >= lastY - 5.0f && mouseY <= lastY + lastH + 5.0f;
        if (inside) {
            double cur = scale.get();
            double step = (amount > 0) ? 0.05 : -0.05;
            scale.setValue(Math.clamp(cur + step, 0.5, 1.5));
            ConfigManager.save();
            return true;
        }
        return false;
    }
}
