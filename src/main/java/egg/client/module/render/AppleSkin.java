package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.render.msdf.Draw2DProcessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import org.joml.Matrix3x2f;

public final class AppleSkin extends Module {
    // Ten 9px food sprites overlap by one pixel each.
    private static final float WIDTH = 81f;
    private final BooleanSetting preview = new BooleanSetting("Прогноз от еды", false,
            "Светло-жёлтым показать прибавку насыщения от еды в руке");

    public AppleSkin() {
        super("Apple Skin", "Жёлтая полоска насыщения над шкалой голода", Category.ESP);
        addSettings(preview);
        setEnabled(true);
    }

    public void render(GuiGraphicsExtractor context, Player player, int foodY, int right) {
        var food = player.getFoodData();
        float current = Math.clamp(food.getSaturationLevel(), 0f, 20f);
        boolean air = player.isEyeInFluid(FluidTags.WATER) || player.getAirSupply() < player.getMaxAirSupply();
        float y = foodY - (air ? 14f : 4f);
        Matrix3x2f mat = new Matrix3x2f(context.pose());
        var draw = Draw2DProcessor.INSTANCE;
        draw.drawRect(mat, right-WIDTH-.5f, y-.5f, WIDTH+1f, 3f, 1.5f, 0xAD17130C);

        if (preview.isEnabled()) {
            FoodProperties held = player.getMainHandItem().get(DataComponents.FOOD);
            if (held == null) held = player.getOffhandItem().get(DataComponents.FOOD);
            if (held != null && player.canEat(held.canAlwaysEat())) {
                float cap = Math.min(20, food.getFoodLevel()+held.nutrition());
                float after = Math.min(cap, current+held.saturation());
                if (after > current) bar(mat, right, y, after, 0xBFFFF0A6);
            }
        }
        if (current > 0) bar(mat, right, y, current, 0xFFFFD43B);
    }

    private static void bar(Matrix3x2f mat, int right, float y, float amount, int color) {
        float width = WIDTH * amount / 20f;
        Draw2DProcessor.INSTANCE.drawRect(mat, right-width, y, width, 2f, Math.min(1f, width*.5f), color);
    }
}
