import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** Draws icon.ico: the letter dal over a till-slip edge. Run: java MakeIcon.java */
public class MakeIcon {
    public static void main(String[] args) throws Exception {
        Font font = Font.createFont(Font.TRUETYPE_FONT,
                new File("../src/main/resources/fonts/IBMPlexSansArabic-Bold.ttf")).deriveFont(170f);
        var image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x1F4D39));
        g.fillRoundRect(0, 0, 256, 256, 56, 56);
        g.setColor(Color.WHITE);
        GlyphVector letter = font.createGlyphVector(g.getFontRenderContext(), "د");
        var box = letter.getVisualBounds();
        g.drawGlyphVector(letter, (float) (128 - box.getCenterX()), (float) (112 - box.getCenterY()));
        g.setColor(new Color(0xE07A2F));
        var edge = new Polygon();
        edge.addPoint(48, 196);
        for (int x = 48; x < 208; x += 32) {
            edge.addPoint(x + 16, 214);
            edge.addPoint(x + 32, 196);
        }
        edge.addPoint(208, 186);
        edge.addPoint(48, 186);
        g.fillPolygon(edge);
        g.dispose();
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        ImageIO.write(image, "png", new File("icon.png"));
        // An .ico file may hold one PNG: a 6 byte header, a 16 byte entry, then the image.
        try (var out = new DataOutputStream(new FileOutputStream("icon.ico"))) {
            out.write(new byte[]{0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 1, 0, 32, 0});
            out.writeInt(Integer.reverseBytes(png.size()));
            out.writeInt(Integer.reverseBytes(22));
            out.write(png.toByteArray());
        }
    }
}
