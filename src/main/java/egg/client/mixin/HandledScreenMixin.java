package egg.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.module.ModuleManager;
import egg.client.module.misc.ServerAssistant;
import egg.client.module.player.ContainerSearch;
import egg.client.module.player.ImportantItems;
import egg.client.module.player.ItemScroller;
import egg.client.module.render.ShulkerPreview;
import egg.client.ui.widget.ContainerSearchBar;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMixin extends Screen {

    protected HandledScreenMixin(Component title) {
        super(title);
    }

    @Shadow
    protected abstract void slotClicked(Slot slot, int slotId, int button, ContainerInput actionType);

    @Unique
    private Slot egg$lastScrolledSlot = null;

    @Unique
    private ContainerSearchBar egg$search;

    @Inject(method = "init", at = @At("RETURN"))
    private void egg$initSearch(CallbackInfo ci) {
        ContainerSearch module = ModuleManager.getInstance().getModule(ContainerSearch.class);
        if (!module.isEnabled()) {
            egg$search = null;
            return;
        }
        Screen screen = this;
        int slots;
        if (screen instanceof ContainerScreen chest) {
            slots = chest.getMenu().getRowCount() * 9;
        } else if (screen instanceof ShulkerBoxScreen) {
            slots = 27;
        } else {
            return;
        }
        var bounds = (HandledScreenAccessor) this;
        String query = egg$search == null ? "" : egg$search.field().getValue();
        egg$search = new ContainerSearchBar(font, slots, width, bounds.getX(), bounds.getY(), bounds.getBackgroundWidth(), query);
        addWidget(egg$search.field());
    }

    @Inject(method = "extractSlots", at = @At("HEAD"))
    private void egg$updateSearch(GuiGraphicsExtractor context, int mouseX, int mouseY, CallbackInfo ci) {
        if (egg$search != null) {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
            egg$search.update(screen.getMenu());
        }
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void egg$highlightSearchResult(GuiGraphicsExtractor context, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        var importantItems = ModuleManager.getInstance().getModule(ImportantItems.class);
        if (importantItems != null) importantItems.drawSlot(context, slot);
        if (egg$search != null) egg$search.drawSlot(context, slot);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void egg$searchKeys(KeyEvent input, CallbackInfoReturnable<Boolean> cir) {
        if (egg$search == null) return;
        var field = egg$search.field();
        if (input.key() == InputConstants.KEY_F && input.hasControlDownWithQuirk()) {
            setFocused(field);
            cir.setReturnValue(true);
        } else if (field.isFocused()) {
            if (input.key() == InputConstants.KEY_ESCAPE || input.key() == InputConstants.KEY_TAB) {
                setFocused(null);
            } else {
                field.keyPressed(input);
            }
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void egg$pinComparisonItem(MouseButtonEvent click, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (egg$search != null) {
            var field = egg$search.field();
            if (egg$search.contains(click.x(), click.y())) {
                if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                    setFocused(field);
                    field.mouseClicked(click, doubleClick);
                    setDragging(true);
                }
                cir.setReturnValue(true);
                return;
            }
            if (field.isFocused()) setFocused(null);
        }
        ServerAssistant assistant = ServerAssistant.getInstance();
        if (click.button() == InputConstants.MOUSE_BUTTON_MIDDLE && assistant != null && assistant.pinComparisonItem((AbstractContainerScreen<?>) (Object) this)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void egg$renderAuctionOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ServerAssistant sa = ServerAssistant.getInstance();
        if (sa != null) {
            sa.renderAuctionOverlay(context, (AbstractContainerScreen<?>)(Object) this, mouseX, mouseY);
        }

        if (egg$search != null) {
            egg$search.render(context, font, mouseX, mouseY, delta);
            if (egg$search.field().isFocused() || egg$search.contains(mouseX, mouseY)) return;
        }

        ItemScroller scroller = ModuleManager.getInstance().getModule(ItemScroller.class);
        if (scroller != null && scroller.isEnabled()) {
            if (scroller.isKeyHeld()) {
                Slot focused = ((HandledScreenAccessor) this).getFocusedSlot();
                if (focused != null && focused.hasItem()) {
                    if (focused != egg$lastScrolledSlot && scroller.canMove()) {
                        egg$lastScrolledSlot = focused;
                        this.slotClicked(focused, focused.index, 0, ContainerInput.QUICK_MOVE);
                    }
                }
            } else {
                egg$lastScrolledSlot = null;
            }
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void egg$onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount, CallbackInfoReturnable<Boolean> cir) {
        if (egg$search != null && (egg$search.field().isFocused() || egg$search.contains(mouseX, mouseY))) return;
        ItemScroller scroller = ModuleManager.getInstance().getModule(ItemScroller.class);
        if (scroller != null && scroller.isEnabled() && scroller.isWheelEnabled()) {
            if (verticalAmount != 0) {
                Slot focused = ((HandledScreenAccessor) this).getFocusedSlot();
                if (focused != null && focused.hasItem() && scroller.canMove()) {
                    this.slotClicked(focused, focused.index, 0, ContainerInput.QUICK_MOVE);
                    cir.setReturnValue(true);
                }
            }
        }
    }

    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true)
    private void egg$renderShulkerPreviewHead(GuiGraphicsExtractor context, int mouseX, int mouseY, CallbackInfo ci) {
        Slot focused = ((HandledScreenAccessor) this).getFocusedSlot();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (focused == null || !focused.hasItem() || !self.getMenu().getCarried().isEmpty()) return;
        ShulkerPreview preview = ModuleManager.getInstance().getModule(ShulkerPreview.class);
        if (preview != null && preview.isEnabled() && preview.canPreview(focused.getItem()) && preview.shouldSuppressVanilla(focused.getItem())) {
            preview.renderPreview(context, focused.getItem(), mouseX, mouseY, width, height, true);
            ci.cancel();
        }
    }

    @Inject(method = "extractTooltip", at = @At("RETURN"))
    private void egg$renderShulkerPreviewTail(GuiGraphicsExtractor context, int mouseX, int mouseY, CallbackInfo ci) {
        Slot focused = ((HandledScreenAccessor) this).getFocusedSlot();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (focused == null || !focused.hasItem() || !self.getMenu().getCarried().isEmpty()) return;
        ShulkerPreview preview = ModuleManager.getInstance().getModule(ShulkerPreview.class);
        if (preview != null && preview.isEnabled() && preview.canPreview(focused.getItem()) && !preview.shouldSuppressVanilla(focused.getItem())) {
            preview.renderPreview(context, focused.getItem(), mouseX, mouseY, width, height, false);
        }
    }

    @ModifyArg(
        method = "extractLabels",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V",
            ordinal = 0
        ),
        index = 1
    )
    private Component egg$modifyContainerTitle(Component title) {
        ServerAssistant sa = ServerAssistant.getInstance();
        if (sa != null) {
            return sa.modifyTitle(title, (AbstractContainerScreen<?>)(Object) this);
        }
        return title;
    }
}
