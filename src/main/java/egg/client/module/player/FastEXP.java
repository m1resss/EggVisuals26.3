package egg.client.module.player;

import egg.client.mixin.MinecraftClientAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;

public class FastEXP extends Module {

    public FastEXP() {
        super("FastEXP", "Убирает задержку при броске пузырьков опыта", Category.MISC);
    }

    @Override
    public void onTick(Minecraft client) {
        if (client.player == null) return;
        if (client.player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE) || client.player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE)) {
            ((MinecraftClientAccessor) client).setItemUseCooldown(0);
        }
    }
}
