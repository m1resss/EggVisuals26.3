package egg.client.cosmetic;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class SwordSpecialModelRenderer implements SpecialModelRenderer<SwordSpecialModelRenderer.Model> {
    public static final SwordSpecialModelRenderer INSTANCE = new SwordSpecialModelRenderer();

    private SwordSpecialModelRenderer() {}

    @Override
    public void submit(@Nullable Model model, PoseStack matrices, SubmitNodeCollector queue, int light, int overlay, boolean glint, int seed) {
        var sword = model == null ? CosmeticsManager.getInstance().getSelectedSwordEntry() : model.sword();
        var mode = model == null ? ItemDisplayContext.NONE : model.mode();
        if (sword == null) return;
        CosmeticsManager.getInstance().renderSwordModel(sword, mode, matrices, queue, light, overlay, glint);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> consumer) {}

    @Override
    @Nullable
    public Model extractArgument(ItemStack stack) {
        return new Model(CosmeticsManager.getInstance().getSelectedSwordEntry(), ItemDisplayContext.NONE);
    }

    public record Model(CosmeticsManager.SwordEntry sword, ItemDisplayContext mode) {
    }
}
