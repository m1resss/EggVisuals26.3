package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import egg.client.render.animation.HudAnimations;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EditBox.class)
public abstract class TextFieldWidgetAnimationMixin {
    @Shadow
    private String value;
    @Shadow
    private int displayPos;
    @Shadow
    private int cursorPos;
    @Unique
    private long egg$typedAt;
    @Unique
    private int egg$typedCursor = -1;
    @Unique
    private int egg$typedLength = -1;
    @Unique
    private int egg$lengthBeforeWrite;

    @Shadow
    private FormattedCharSequence applyFormat(String string, int i) {
        throw new AssertionError();
    }

    @Inject(method = "insertText", at = @At("HEAD"))
    private void egg$beforeWrite(String string, CallbackInfo callbackInfo) {
        this.egg$lengthBeforeWrite = this.value != null ? this.value.length() : 0;
    }

    @Inject(method = "insertText", at = @At("TAIL"))
    private void egg$markTyped(String string, CallbackInfo callbackInfo) {
        if (this.value != null && this.value.length() == this.egg$lengthBeforeWrite + 1) {
            this.egg$typedAt = System.currentTimeMillis();
            this.egg$typedCursor = this.cursorPos;
            this.egg$typedLength = this.value.length();
        }
    }

    @WrapOperation(
        method = "extractWidgetRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            ordinal = 0
        )
    )
    private void egg$revealTypedChar(
        GuiGraphicsExtractor drawContext, Font textRenderer, FormattedCharSequence orderedText, int i, int i2, int i3, boolean flag,
        Operation<Void> operation,
        @Local(ordinal = 1) String string
    ) {
        boolean flag2 = this.cursorPos == this.egg$typedCursor && this.value != null && this.value.length() == this.egg$typedLength;
        boolean flag3 = this.cursorPos - this.displayPos == (string != null ? string.length() : 0);
        float f = flag2 && flag3 ? HudAnimations.INSTANCE.getTypingProgress(this.egg$typedAt) : 1.0F;
        if (f < 1.0F && string != null && !string.isEmpty()) {
            int i4 = string.offsetByCodePoints(string.length(), -1);
            int i5 = i;
            if (i4 > 0) {
                FormattedCharSequence orderedText2 = this.applyFormat(string.substring(0, i4), this.displayPos);
                operation.call(drawContext, textRenderer, orderedText2, i, i2, i3, flag);
                i5 = i + textRenderer.width(orderedText2);
            }

            FormattedCharSequence orderedText3 = this.applyFormat(string.substring(i4), this.displayPos + i4);
            Matrix3x2fStack matrix3x2fStack = drawContext.pose();
            matrix3x2fStack.pushMatrix();
            matrix3x2fStack.translate(0.0F, (1.0F - f) * -3.0F);
            operation.call(drawContext, textRenderer, orderedText3, i5, i2, ARGB.color(Math.max(4, (int)(f * 255.0F)), i3), flag);
            matrix3x2fStack.popMatrix();
        } else {
            operation.call(drawContext, textRenderer, orderedText, i, i2, i3, flag);
        }
    }
}
