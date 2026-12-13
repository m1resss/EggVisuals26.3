package egg.client.render;

import egg.client.module.Category;
import egg.client.render.msdf.Draw2DProcessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

public final class IconRenderer {
    private static final Identifier CAT_MOVEMENT = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_movement.png");
    private static final Identifier CAT_VISUALS = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_visuals.png");
    private static final Identifier CAT_INVENTORY = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_inventory.png");
    private static final Identifier CAT_MISC = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_misc.png");
    private static final Identifier CAT_COSMETICS = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_cosmetics.png");
    private static final Identifier CAT_CONFIGS = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_configs.png");
    private static final Identifier CAT_SETTINGS = Identifier.fromNamespaceAndPath("egg", "textures/icons/cat_settings.png");

    private static final Identifier GUI_SEARCH = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_search.png");
    private static final Identifier GUI_STAR_FILLED = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_star_filled.png");
    private static final Identifier GUI_STAR_EMPTY = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_star_empty.png");
    private static final Identifier GUI_CHEVRON_LEFT = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_chevron_left.png");
    private static final Identifier GUI_CHEVRON_RIGHT = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_chevron_right.png");
    private static final Identifier GUI_CHEVRON_DOWN = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_chevron_down.png");
    private static final Identifier GUI_CHEVRON_UP = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_chevron_up.png");
    private static final Identifier GUI_DOTS = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_dots.png");
    private static final Identifier GUI_CROSS = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_cross.png");

    private IconRenderer() {}

    private static Identifier getCategoryTexture(Category category) {
        if (category == null) return CAT_MISC;
        return switch (category) {
            case MOVEMENT -> CAT_MOVEMENT;
            case ESP -> CAT_VISUALS;
            case INVENTORY -> CAT_INVENTORY;
            case COSMETICS -> CAT_COSMETICS;
            case MISC -> CAT_MISC;
            case CONFIGS -> CAT_CONFIGS;
            case SETTINGS -> CAT_SETTINGS;
        };
    }

    public static void drawCategoryIcon(GuiGraphicsExtractor context, Category category, float x, float y, float size, int color) {
        drawTextureFloat(context, getCategoryTexture(category), x, y, size, size, color);
    }

    public static void drawSearchIcon(GuiGraphicsExtractor context, float cx, float cy, int color) {
        drawTextureCentered(context, GUI_SEARCH, cx, cy, 10.0f, color);
    }

    public static void drawSearchIcon(GuiGraphicsExtractor context, float x, float y, float size, int color) {
        drawTextureFloat(context, GUI_SEARCH, x, y, size, size, color);
    }

    public static void drawStarIcon(GuiGraphicsExtractor context, float cx, float cy, boolean filled, int color) {
        drawTextureCentered(context, GUI_STAR_FILLED, cx, cy, 8.5f, color);
    }

    public static void drawCollapseIcon(GuiGraphicsExtractor context, float cx, float cy, boolean collapsed, int color) {
        Identifier texture = collapsed ? GUI_CHEVRON_RIGHT : GUI_CHEVRON_LEFT;
        drawTextureCentered(context, texture, cx, cy, 8.0f, color);
    }

    public static void drawDropdownChevron(GuiGraphicsExtractor context, float cx, float cy, boolean opened, int color) {
        Identifier texture = opened ? GUI_CHEVRON_UP : GUI_CHEVRON_DOWN;
        drawTextureCentered(context, texture, cx, cy, 8.0f, color);
    }

    public static void drawDotsIcon(GuiGraphicsExtractor context, float cx, float cy, int color) {
        drawTextureCentered(context, GUI_DOTS, cx, cy, 9.0f, color);
    }

    public static void drawCrossIcon(GuiGraphicsExtractor context, float cx, float cy, float size, int color) {
        drawTextureCentered(context, GUI_CROSS, cx, cy, size, color);
    }

    public static void drawTextureCentered(GuiGraphicsExtractor context, Identifier texture, float cx, float cy, float size, int color) {
        drawTextureFloat(context, texture, cx - size / 2.0f, cy - size / 2.0f, size, size, color);
    }

    public static void drawTextureFloat(GuiGraphicsExtractor context, Identifier texture, float x, float y, float width, float height, int color) {
        drawTextureScaled(context, texture, x, y, width, height, 32, 32, color);
    }

    public static void drawTextureIcon(GuiGraphicsExtractor context, Identifier texture, float x, float y, float width, float height, int color) {
        drawTextureScaled(context, texture, x, y, width, height, 32, 32, color);
    }

    public static void drawTextureScaled(GuiGraphicsExtractor context, Identifier texture, float x, float y, float width, float height, int texW, int texH, int color) {
        if (context == null || texture == null || width <= 0.0f || height <= 0.0f) return;
        int alpha = (color >> 24) & 0xFF;
        if (alpha <= 0) return;
        Matrix3x2f mat = Render2D.getMatrix(context);
        Draw2DProcessor.INSTANCE.a(mat, texture, x, y, width, height, 0.0f, color);
    }
}
