package egg.client.module.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.GuiOverlays;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.ShulkerBoxBlock;

public class ShulkerPreview extends Module {
    private static final Identifier ATLAS_ID = Identifier.fromNamespaceAndPath("egg", "shulker_preview_atlas_v2");
    private static final int PATCH_SIZE = 128;
    private static final int ATLAS_W = PATCH_SIZE;
    private static final int ATLAS_H = PATCH_SIZE;

    private static final int COLS = 9;
    private static final int ROWS = 3;
    private static final int SLOT_COUNT = COLS * ROWS;
    private static final int PAD = 6;
    private static final int HEADER_H = 25;
    private static final int SLOT_STEP = 18;
    private static final int SLOT_SIZE = 16;
    private static final float CARD_W = PAD*2 + (COLS-1)*SLOT_STEP + SLOT_SIZE;
    private static final float CARD_H = HEADER_H + (ROWS-1)*SLOT_STEP + SLOT_SIZE + PAD;
    private static final float CARD_RADIUS = 6f;

    private static boolean atlasReady;

    private final BooleanSetting colorAccent = new BooleanSetting("Цвет шалкера", true, "Цвет иконки, ячеек и индикатора заполнения");
    private final BooleanSetting showEmpty = new BooleanSetting("Пустые шалкеры", true, "Показывать карточку при наведении на пустой шалкер");
    private final BooleanSetting hideVanilla = new BooleanSetting("Скрывать ванильный текст", true, "Заменять стандартный список предметов в подсказке на сетку 9x3");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 92.0, 45.0, 100.0, 5.0, "Непрозрачность фона карточки (%)");
    private final SliderSetting scale = new SliderSetting("Масштаб", 1.0, 0.75, 1.35, 0.05, "Масштаб карточки предпросмотра");

    private ItemStack lastStack = ItemStack.EMPTY;
    private long openStartedAt = 0L;

    public ShulkerPreview() {
        super("ShulkerPreview", "Показывает содержимое шалкеров и контейнеров сеткой 9x3 при наведении", Category.ESP);
        addSettings(colorAccent, showEmpty, hideVanilla, opacity, scale);
        setEnabled(true);
    }

    public boolean canPreview(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        boolean isShulker = stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        boolean hasItems = container != null && container.nonEmptyItemCopyStream().findAny().isPresent();
        if (isShulker) {
            return showEmpty.isEnabled() || hasItems;
        }
        return hasItems;
    }

    public boolean shouldSuppressVanilla(ItemStack stack) {
        if (!hideVanilla.isEnabled()) return false;
        ItemLore lore = stack.get(DataComponents.LORE);
        return lore == null || lore.lines().isEmpty();
    }

    public void renderPreview(GuiGraphicsExtractor context, ItemStack stack, int mouseX, int mouseY,
                              int screenWidth, int screenHeight, boolean replaceVanilla) {
        if (!canPreview(stack)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) return;

        ensureAtlas(mc);
        AbstractTexture atlasTex = mc.getTextureManager().getTexture(ATLAS_ID);
        if (atlasTex == null) return;
        GpuTextureView texView = atlasTex.getTextureView();
        if (texView == null) return;

        long now = System.nanoTime();
        if (stack != lastStack) {
            lastStack = stack;
            openStartedAt = now;
        }
        float openT = Math.clamp((now - openStartedAt) / 100_000_000.0f, 0.0f, 1.0f);
        float ease = 1.0f - (1.0f - openT) * (1.0f - openT);

        NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            container.copyInto(items);
        }

        int[] counts = new int[SLOT_COUNT];
        int filled = 0, total = 0;
        for (int i = 0; i < SLOT_COUNT; i++) {
            counts[i] = items.get(i).getCount();
            if (counts[i] > 0) {
                filled++;
                total += counts[i];
            }
        }

        float cardH = filled == 0 ? HEADER_H : CARD_H;
        Placement place = place(mouseX, mouseY, screenWidth, screenHeight, cardH, scale.getValueFloat(), replaceVanilla);
        float s = place.scale;
        float alpha = opacity.getValueFloat() * .01f;
        int accent = ColorUtil.lerp(resolveAccentColor(stack), 0xFFE6EEFF, .22f);
        context.nextStratum();
        var matrices = context.pose();
        matrices.pushMatrix();
        try {
            // Keep the item grid stationary while the surface and capacity meter appear.
            matrices.translate(place.x, place.y);
            matrices.scale(s, s);
            List<NineSlice> layers = new ArrayList<>(40);
            for (int i = 3; i > 0; i--) {
                layers.add(new NineSlice(-i, 1.5f-i, CARD_W+i*2, cardH+i*2, CARD_RADIUS+i,
                        ColorUtil.withAlphaFloat(0xFF01040B, (.094f-.023f*i)*ease*alpha)));
            }
            layers.add(new NineSlice(0,0,CARD_W,cardH,CARD_RADIUS,
                    ColorUtil.withAlphaFloat(0xFF363B46,alpha*(.82f+.18f*ease))));


            for (int i = 0; i < SLOT_COUNT && filled > 0; i++) {
                float x = slotX(i), y = slotY(i);
                int surface = counts[i] > 0 ? ColorUtil.lerp(0xFF555C68,accent,.045f) : 0xFF262C36;
                layers.add(new NineSlice(x,y,SLOT_SIZE,SLOT_SIZE,2.4f,
                        ColorUtil.withAlphaFloat(surface,alpha*(counts[i] > 0 ? .82f : .55f))));
            }
            GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            ScreenRectangle bounds = new ScreenRectangle(
                    (int)Math.floor(place.x-4*s), (int)Math.floor(place.y-3*s),
                    (int)Math.ceil((CARD_W+8)*s)+1, (int)Math.ceil((cardH+9)*s)+1);
            context.guiRenderState.addGuiElement(new ShulkerCardRenderState(
                    RenderPipelines.GUI_TEXTURED, TextureSetup.singleTexture(texView,sampler),
                    new Matrix3x2f(matrices),bounds,layers));
            context.item(stack, PAD, 4);
            for (int i = 0; i < SLOT_COUNT; i++) {
                if (counts[i] == 0) continue;
                ItemStack item = items.get(i);
                int x = slotX(i), y = slotY(i);
                context.item(item,x,y);
                // Keep vanilla durability and cooldown overlays, draw counts in MSDF below.
                context.itemDecorations(mc.font,item,x,y,"");
            }
        } finally {
            matrices.popMatrix();
        }

        String name = stack.getHoverName().getString();
        int used = filled;
        String summary = itemSummary(total);
        GuiOverlays.defer(() -> drawLabels(place,cardH,name,summary,counts,used,accent,alpha,ease));
    }

    private static int slotX(int index) { return PAD + index % COLS * SLOT_STEP; }
    private static int slotY(int index) { return HEADER_H + index / COLS * SLOT_STEP; }

    private record Placement(float x, float y, float scale) {}

    private static Placement place(int mx,int my,int sw,int sh,float height,float requested,boolean replace) {
        float margin = 8f;
        float s = Math.min(requested,Math.min((sw-2*margin)/CARD_W,(sh-2*margin)/height));
        float across = (Math.max(mx,sw-mx)-margin-13)/CARD_W;
        float vertical = (Math.max(my,sh-my)-margin-15)/height;
        s = Math.min(s,Math.max(across,vertical));
        float w = CARD_W*s, h = height*s;
        boolean right = mx+13+w <= sw-margin+.001f;
        boolean left = mx-13-w >= margin-.001f;
        boolean above = my-15-h >= margin-.001f;
        boolean below = my+15+h <= sh-margin+.001f;
        // The standard tooltip prefers the right of the pointer, then flips to its left.
        boolean preferLeft = !replace && mx < sw*.65f;
        float x = left && (preferLeft || !right) ? mx-13-w : mx+13;
        float y = my-15;
        if (!replace || (!right && !left)) {
            x = !left && !right ? mx-w*.5f : x;
            if (above) y = my-15-h;
            else if (below) y = my+15;
            else if (!right && !left) y = my < sh*.5f ? sh-margin-h : margin;
        }
        x = Math.clamp(Math.round(x),margin,Math.max(margin,sw-margin-w));
        y = Math.clamp(Math.round(y),margin,Math.max(margin,sh-margin-h));
        return new Placement(x,y,s);
    }

    private static String itemSummary(int total) {
        if (total == 0) return "Пусто";
        int units = total % 10, lastTwo = total % 100;
        String word = lastTwo >= 11 && lastTwo <= 14 ? "предметов"
                : units == 1 ? "предмет" : units >= 2 && units <= 4 ? "предмета" : "предметов";
        return total + " " + word;
    }

    private static void drawLabels(Placement place,float height,String name,String summary,int[] counts,
                                   int filled,int accent,float alpha,float ease) {
        Matrix3x2f mat = new Matrix3x2f().translate(place.x,place.y).scale(place.scale);
        var draw = Draw2DProcessor.INSTANCE;
        draw.drawOutline(mat,0,0,CARD_W,height,CARD_RADIUS,.55f,ColorUtil.withAlphaFloat(0x36DEE7FF,alpha));
        float meterW = 29f, meterX = CARD_W-PAD-meterW;
        float titleX = PAD+19, maxTitle = meterX-titleX-4;
        float titleSize = Math.clamp(9f*maxTitle/Math.max(1f,Fonts.b.a(name,9f)),7.1f,9f);
        String title = trimMsdf(name,titleSize,maxTitle);
        Fonts.b.a(mat,title,titleX,Fonts.b.a(titleSize,8.4f),titleSize,0xFFF9FBFF);
        Fonts.d.a(mat,summary,titleX,Fonts.d.a(7.5f,17.4f),7.5f,0xFFD1D7E2);
        String used = Integer.toString(filled), capacity = " / 27";
        float split = CARD_W-PAD-Fonts.d.a(capacity,7.6f);
        Fonts.b.a(mat,used,split-Fonts.b.a(used,8.3f),Fonts.b.a(8.3f,9f),8.3f,0xFFFFFFFF);
        Fonts.d.a(mat,capacity,split,Fonts.d.a(7.6f,9f),7.6f,0xFFD1D7E2);
        draw.drawRect(mat,meterX,16,meterW,1.6f,.8f,0xFF525966);
        if (filled > 0) {
            float fill = meterW*filled/SLOT_COUNT*(.5f+.5f*ease);
            draw.drawRect(mat,meterX,16,fill,1.6f,Math.min(.8f,fill/2),accent);
        }
        for (int i=0;i<SLOT_COUNT;i++) {
            if (counts[i] <= 1) continue;
            String value = Integer.toString(counts[i]);
            float font = 7.6f;
            float width = Fonts.b.a(value,font);
            float x = slotX(i)+SLOT_SIZE-width-.7f;
            float y = slotY(i)+SLOT_SIZE-3.1f;
            draw.drawRect(mat,x-1.1f,y-3.5f,width+2.2f,7f,1.8f,0xD51C212B);
            Fonts.b.a(mat,value,x,Fonts.b.a(font,y),font,0xFFFFFFFF);
        }
        DrawBatcher.flushPending();
    }

    private static String trimMsdf(String text, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (Fonts.b.a(text, size) <= maxWidth) return text;
        StringBuilder sb = new StringBuilder(text);
        while (sb.length() > 2 && Fonts.b.a(sb + "...", size) > maxWidth) {
            sb.setLength(sb.offsetByCodePoints(sb.length(), -1));
        }
        return sb + "...";
    }

    private int resolveAccentColor(ItemStack stack) {
        if (!colorAccent.isEnabled()) {
            return Theme.getAccent();
        }
        if (stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock shulker) {
            DyeColor dye = shulker.getColor();
            if (dye == null) {
                return 0xFFB275E6;
            }
            if (dye == DyeColor.BLACK) {
                return 0xFF6B748C;
            }
            return 0xFF000000 | (dye.getTextureDiffuseColor() & 0xFFFFFF);
        }
        return Theme.getAccent();
    }

    private static void ensureAtlas(Minecraft client) {
        if (atlasReady || client == null || client.getTextureManager() == null) return;
        atlasReady = true;

        NativeImage image = new NativeImage(ATLAS_W, ATLAS_H, true);
        float half = PATCH_SIZE * 0.5f;
        float outerR = 28.0f;
        float halfExtent = half - 2.0f;

        for (int py = 0; py < PATCH_SIZE; py++) {
            float y = Math.abs((py + 0.5f) - half);
            for (int px = 0; px < PATCH_SIZE; px++) {
                float x = Math.abs((px + 0.5f) - half);
                float dx = Math.max(0.0f, x - (halfExtent - outerR));
                float dy = Math.max(0.0f, y - (halfExtent - outerR));
                float dist = (float) Math.hypot(dx, dy) - outerR;

                float fillAlpha = Math.clamp(0.5f - dist / 1.4f, 0.0f, 1.0f);
                int fillArgb = (Math.round(fillAlpha * 255.0f) << 24) | 0x00FFFFFF;
                image.setPixel(px, py, fillArgb);
            }
        }

        DynamicTexture texture = new DynamicTexture(() -> ATLAS_ID.toString(), image);
        texture.upload();
        client.getTextureManager().register(ATLAS_ID, texture);
    }

    private record NineSlice(float x, float y, float w, float h, float corner, int color) {}

    private static final class ShulkerCardRenderState implements GuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup textureSetup;
        private final Matrix3x2f pose;
        private final ScreenRectangle bounds;
        private final List<NineSlice> slices;

        ShulkerCardRenderState(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose,
                               ScreenRectangle bounds, List<NineSlice> slices) {
            this.pipeline = pipeline;
            this.textureSetup = textureSetup;
            this.pose = pose;
            this.bounds = bounds;
            this.slices = slices;
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (NineSlice slice : slices) {
                emitNineSlice(consumer, slice);
            }
        }

        private void emitNineSlice(VertexConsumer consumer, NineSlice s) {
            float c = Math.min(s.corner, Math.min(s.w, s.h) * 0.45f);
            float[] xs = {s.x, s.x + c, s.x + s.w - c, s.x + s.w};
            float[] ys = {s.y, s.y + c, s.y + s.h - c, s.y + s.h};

            float uEdge = 32.0f / ATLAS_W;
            float[] us = {0.0f, uEdge, 1.0f - uEdge, 1.0f};
            float vEdge = 32.0f / ATLAS_H;
            float[] vs = {0.0f, vEdge, 1.0f - vEdge, 1.0f};

            for (int r = 0; r < 3; r++) {
                float y0 = ys[r];
                float y1 = ys[r + 1];
                if (y1 <= y0 + 0.001f) continue;
                float v0 = vs[r];
                float v1 = vs[r + 1];
                for (int col = 0; col < 3; col++) {
                    float x0 = xs[col];
                    float x1 = xs[col + 1];
                    if (x1 <= x0 + 0.001f) continue;
                    float u0 = us[col];
                    float u1 = us[col + 1];
                    consumer.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(s.color);
                    consumer.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(s.color);
                    consumer.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(s.color);
                    consumer.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(s.color);
                }
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return pipeline;
        }

        @Override
        public TextureSetup textureSetup() {
            return textureSetup;
        }

        @Override
        public ScreenRectangle scissorArea() {
            return null;
        }

        @Override
        public ScreenRectangle bounds() {
            return bounds;
        }
    }
}
