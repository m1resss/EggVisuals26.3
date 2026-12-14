package egg.client.module.misc;

import egg.client.chess.ChessScreen;
import egg.client.module.Category;
import egg.client.module.Module;

public final class Chess extends Module {
    private ChessScreen screen;

    public Chess() {
        super("Chess","Шахматы вдвоём за одной доской или через код комнаты",Category.MISC);
    }

    @Override public void onEnable() {
        setEnabled(false);
        if (mc.player == null || mc.gui.screen() instanceof ChessScreen) return;
        if (screen == null) screen=new ChessScreen();
        mc.gui.setScreen(screen);
    }
}
