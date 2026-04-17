import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class MakeIcon {
    public static void main(String[] args) throws Exception {
        int sz = 1024;
        BufferedImage img = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Rounded background — Catppuccin ACCENT blue
        int r = (int)(sz * 0.22);
        GradientPaint bg = new GradientPaint(0, 0, new Color(0x89B4FA),
                                             sz, sz, new Color(0x74C7EC));
        g.setPaint(bg);
        g.fillRoundRect(0, 0, sz, sz, r, r);

        // Two overlapping rounded rectangles = "merge"
        int w = (int)(sz * 0.42);
        int h = (int)(sz * 0.60);
        int rr = (int)(sz * 0.08);
        int cx = sz / 2, cy = sz / 2;

        // Back tile (translucent white)
        g.setColor(new Color(255, 255, 255, 140));
        g.fillRoundRect(cx - w + (int)(sz * 0.06), cy - h/2 - (int)(sz * 0.05), w, h, rr, rr);

        // Front tile (solid white)
        g.setColor(Color.WHITE);
        g.fillRoundRect(cx - (int)(sz * 0.06), cy - h/2 + (int)(sz * 0.05), w, h, rr, rr);

        // Plus sign on overlap
        g.setColor(new Color(0x1E1E2E));
        int ps = (int)(sz * 0.16);
        int pt = (int)(sz * 0.035);
        g.fillRoundRect(cx - ps/2, cy - pt/2, ps, pt, pt, pt);
        g.fillRoundRect(cx - pt/2, cy - ps/2, pt, ps, pt, pt);

        g.dispose();
        ImageIO.write(img, "png", new File(args.length > 1 ? args[1] : "base_1024.png"));
        System.out.println("wrote " + (args.length > 1 ? args[1] : "base_1024.png"));
    }
}
