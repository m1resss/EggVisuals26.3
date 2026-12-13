import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

// Run from the project root using java tools/StartupAtlas.java
class StartupAtlas {
    static final Path ROOT = Path.of("src/main/resources/assets/egg");
    static final BufferedImage image = new BufferedImage(1024, 256, BufferedImage.TYPE_INT_ARGB);
    static final Graphics2D g = image.createGraphics();

    static void label(String text, int x, int y, int w, int h, Font font) {
        g.setFont(font);
        var metrics = g.getFontMetrics();
        if (metrics.stringWidth(text) >= w) throw new IllegalArgumentException(text);
        g.drawString(text, x + (w - metrics.stringWidth(text))/2, y + (h + metrics.getAscent() - metrics.getDescent())/2);
    }

    public static void main(String[] args) throws Exception {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font medium = Font.createFont(Font.TRUETYPE_FONT, ROOT.resolve("font/sf_medium.ttf").toFile());
        g.setColor(Color.WHITE);
        label("Egg Visuals",0,0,320,80,medium.deriveFont(52f));
        g.fillRoundRect(346,20,3,40,3,3);
        for (int i=0;i<11;i++) label(i==10 ? "%" : Integer.toString(i), 384+i*56,0,56,80,medium.deriveFont(52f));
        label("Нажмите любую клавишу",0,96,800,96,medium.deriveFont(54f));
        g.dispose();
        ImageIO.write(image,"png",ROOT.resolve("textures/startup_caption.png").toFile());
    }
}
