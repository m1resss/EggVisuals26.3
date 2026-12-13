package egg.client.cosmetic.sword;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.module.cosmetic.CosmeticsModule;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class Sword3DSpecialModelRenderer implements SpecialModelRenderer<Sword3DSpecialModelRenderer.Model> {
    public static final Sword3DSpecialModelRenderer INSTANCE = new Sword3DSpecialModelRenderer();

    private Sword3DSpecialModelRenderer() {
    }

    @Override
    public void submit(@Nullable Model model, PoseStack matrices, SubmitNodeCollector queue, int light, int overlay, boolean glint, int seed) {
        SwordStyle style = model == null ? null : model.style();
        ItemDisplayContext mode = model == null ? ItemDisplayContext.NONE : model.mode();
        if (style == null || style == SwordStyle.NONE) {
            CosmeticsModule mod = CosmeticsModule.getInstance();
            if (mod != null && mod.isEnabled()) {
                style = mod.getSelectedSwordStyle();
            }
        }
        if (style == null || style == SwordStyle.NONE) return;
        matrices.pushPose();
        matrices.translate(0.5f, 0.5f, 0.5f);
        SwordRenderer.render(style, mode, matrices, queue, light);
        matrices.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> consumer) {
    }

    @Override
    @Nullable
    public Model extractArgument(ItemStack stack) {
        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null || !mod.isEnabled()) return null;
        SwordStyle style = mod.getSelectedSwordStyle();
        return style == SwordStyle.NONE ? null : new Model(style, ItemDisplayContext.NONE);
    }

    public record Model(SwordStyle style, ItemDisplayContext mode) {
    }
}
