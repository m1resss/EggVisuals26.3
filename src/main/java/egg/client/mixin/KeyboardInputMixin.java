package egg.client.mixin;

import egg.client.module.ModuleManager;
import egg.client.module.movement.Sprint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {

    @Inject(method = "tick", at = @At("TAIL"))
    private void onTick(CallbackInfo ci) {
        if (this.keyPresses.sprint()) {
            return;
        }
        Sprint sprint = ModuleManager.getInstance().getModule(Sprint.class);
        if (sprint != null && sprint.shouldHoldSprint(Minecraft.getInstance())) {
            ((InputAccessor) this).setPlayerInput(new Input(
                    this.keyPresses.forward(),
                    this.keyPresses.backward(),
                    this.keyPresses.left(),
                    this.keyPresses.right(),
                    this.keyPresses.jump(),
                    this.keyPresses.shift(),
                    true
            ));
        }
    }
}
