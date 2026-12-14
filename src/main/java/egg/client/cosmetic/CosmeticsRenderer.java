package egg.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.module.ModuleManager;
import egg.client.module.misc.Globals;
import egg.client.util.EntityUtil;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public class CosmeticsRenderer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static String previewOverrideCat = null;
    public static String previewOverrideId = null;

    public CosmeticsRenderer(RenderLayerParent<AvatarRenderState, PlayerModel> context) {
        super(context);
    }

    @Override
    public void submit(PoseStack matrices, SubmitNodeCollector queue, int light, AvatarRenderState state, float limbAngle, float limbDistance) {
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = false;
        Entity entity = null;
        if (mc.level != null) {
            entity = mc.level.getEntity(state.id);
            if (mc.player != null && (entity == mc.player || state.id == mc.player.getId())) {
                isLocal = true;
            }
        }
        if (mc.player != null) {
            if (state.id == mc.player.getId() || state.id <= 0) {
                isLocal = true;
            }
            if (entity == mc.player) {
                isLocal = true;
            }
            String myName = mc.player.getScoreboardName();
            if (myName != null && !myName.isEmpty()) {
                if (state.nameTag != null && state.nameTag.getString().contains(myName)) {
                    isLocal = true;
                }
                if (state.scoreText != null && state.scoreText.getString().contains(myName)) {
                    isLocal = true;
                }
            }
        }
        if (entity instanceof Player wearer && Globals.wearsCape(wearer)) {
            DynamicCape.submit(matrices, queue, getParentModel(), state, wearer, light);
        }
        if (isLocal || state.id <= 0) {
            CosmeticsManager.getInstance().renderAttached(matrices, queue, getParentModel(), light);
            return;
        }

        if (entity != null && EntityUtil.isNakedInvisible(entity)) {
            return;
        }

        Globals globals = ModuleManager.getInstance().getModule(Globals.class);
        if (globals != null && globals.isEnabled() && globals.isCosmeticsEnabled()) {
            Map<String, String> playerCosmetics = null;
            if (entity instanceof Player player && Globals.isEggUser(player)) {
                playerCosmetics = Globals.getPlayerCosmetics(player);
            } else if (Globals.isEggUser(state)) {
                playerCosmetics = Globals.getPlayerCosmetics(state);
            }
            if (playerCosmetics != null && !playerCosmetics.isEmpty()) {
                CosmeticsManager.getInstance().renderAttachedForPlayer(matrices, queue, getParentModel(), light, playerCosmetics);
            }
        }
    }
}
