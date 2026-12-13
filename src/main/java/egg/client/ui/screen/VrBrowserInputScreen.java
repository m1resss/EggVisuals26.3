package egg.client.ui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import egg.client.module.render.ChromeWorld;
import egg.client.render.Render2D;
import egg.client.render.msdf.Fonts;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Transparent non-dimming overlay screen that forwards keyboard typing, Ctrl+V paste,
 * and scroll wheel directly into the floating 3D VR browser window.
 */
public final class VrBrowserInputScreen extends Screen {
    private final ChromeWorld parent;

    public VrBrowserInputScreen(ChromeWorld parent) {
        super(Component.literal("VR Browser Input"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Intentionally empty so the 3D VR browser stays crisp and unblurred
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (parent == null || !parent.isEnabled()) {
            onClose();
            return;
        }
        String target = parent.getTypingTargetLabel();
        String label = "Ввод в " + target + "  •  Ctrl+V — вставить  •  Esc — выход";
        float w = Fonts.sfRegular.a(label, 11.0f) + 28.0f;
        float h = 26.0f;
        float x = (this.width - w) * 0.5f;
        float y = this.height - 42.0f;

        Render2D.drawRoundedRect(context, x, y, w, h, 8.0f, 0xE20F1116);
        Render2D.drawRoundedOutline(context, x + 0.8f, y + 0.8f, w - 1.6f, h - 1.6f, 7.2f, 1.0f,
                ColorUtil.withAlphaFloat(Theme.getAccent(), 0.55f));
        Fonts.sfRegular.a(Render2D.getMatrix(context), label, x + 14.0f, Fonts.sfRegular.a(label, 11.0f, y + h * 0.5f),
                11.0f, 0xFFFFFFFF);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (parent != null) {
            String s = input.codepointAsString();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 32 && c != 127) {
                    parent.sendBrowserChar(c);
                }
            }
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }

        if (parent != null) {
            boolean ctrl = InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                    || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
            if (ctrl && key == InputConstants.KEY_V) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.keyboardHandler != null) {
                    String clip = mc.keyboardHandler.getClipboard();
                    if (clip != null) {
                        for (int i = 0; i < clip.length(); i++) {
                            char c = clip.charAt(i);
                            if (c >= 32 && c != 127) {
                                parent.sendBrowserChar(c);
                            }
                        }
                    }
                }
                return true;
            }

            int vk = switch (key) {
                case InputConstants.KEY_BACKSPACE -> 0x08;
                case InputConstants.KEY_TAB -> 0x09;
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> 0x0D;
                case InputConstants.KEY_DELETE -> 0x2E;
                case InputConstants.KEY_LEFT -> 0x25;
                case InputConstants.KEY_UP -> 0x26;
                case InputConstants.KEY_RIGHT -> 0x27;
                case InputConstants.KEY_DOWN -> 0x28;
                case InputConstants.KEY_HOME -> 0x24;
                case InputConstants.KEY_END -> 0x23;
                case InputConstants.KEY_SPACE -> 0x20;
                default -> 0;
            };
            if (vk != 0) {
                parent.sendBrowserVirtualKey(vk, true);
                parent.sendBrowserVirtualKey(vk, false);
                return true;
            }
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (parent != null) {
            parent.sendBrowserScroll(verticalAmount);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
}
