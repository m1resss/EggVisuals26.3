package egg.client.render;

import egg.client.render.msdf.pipeline.DrawBatcher;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class GuiOverlays {
    private static final List<Runnable> beforeGui = new ArrayList<>();
    private static final List<Runnable> pending = new ArrayList<>(2);

    private GuiOverlays() {
    }

    public static void defer(Runnable renderer) {
        pending.add(renderer);
    }

    public static void beginExtraction() {
        beforeGui.clear();
    }

    public static void beforeGui(GuiGraphicsExtractor context, Runnable renderer) {
        beforeGui.add(withPose(context, renderer));
    }

    public static void renderBeforeGui() {
        if (beforeGui.isEmpty()) return;
        try {
            for (Runnable renderer : beforeGui) renderer.run();
            DrawBatcher.flushPending();
        } finally {
            beforeGui.clear();
        }
    }

    public static void defer(GuiGraphicsExtractor context, Runnable renderer) {
        defer(withPose(context, renderer));
    }

    private static Runnable withPose(GuiGraphicsExtractor context, Runnable renderer) {
        var pose = Render2D.getMatrix(context);
        return () -> {
            var matrices = context.pose();
            matrices.pushMatrix();
            matrices.set(pose);
            try {
                renderer.run();
            } finally {
                matrices.popMatrix();
            }
        };
    }

    public static void renderPending() {
        if (pending.isEmpty()) return;

        DrawBatcher.flushPending();
        try {
            for (Runnable renderer : pending) renderer.run();
        } finally {
            pending.clear();
        }
    }
}
