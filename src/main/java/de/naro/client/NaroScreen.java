package de.naro.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class NaroScreen extends Screen {
    private static final int PANEL_W = 340;
    private static final int HEADER_H = 44;
    private static final int ROW_H = 44;
    private static final int PAD = 8;
    private static final int ROWS = 3;
    private static final int FOOTER_H = 22;

    private static final int BUBBLES = 46;

    private Button stunBtn;
    private Button autoBtn;
    private Button hitBtn;
    private Button sizeBtn;

    public NaroScreen() {
        super(Component.literal("Naro Client"));
    }

    private int panelH() {
        return HEADER_H + PAD + ROWS * (ROW_H + PAD) + FOOTER_H;
    }

    private int x0() {
        return (this.width - PANEL_W) / 2;
    }

    private int y0() {
        return (this.height - panelH()) / 2;
    }

    private int rowY(int i) {
        return y0() + HEADER_H + PAD + i * (ROW_H + PAD);
    }

    @Override
    protected void init() {
        int bx = x0() + PANEL_W - PAD - 8 - 56;

        stunBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            StunSlamBridge.toggle();
            refresh();
        }).bounds(bx, rowY(0) + 12, 56, 20).build());

        autoBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.autoHit = !NaroState.autoHit;
            refresh();
        }).bounds(bx, rowY(1) + 12, 56, 20).build());

        hitBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.bigHitbox = !NaroState.bigHitbox;
            refresh();
        }).bounds(bx, rowY(2) + 12, 56, 20).build());

        sizeBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.cycleHitboxStep();
            refresh();
        }).bounds(bx - 54, rowY(2) + 12, 50, 20).build());

        refresh();
    }

    private static Component onOff(boolean on) {
        return Component.literal(on ? "AN" : "AUS").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private void refresh() {
        stunBtn.active = StunSlamBridge.isAvailable();
        stunBtn.setMessage(StunSlamBridge.isAvailable() ? onOff(StunSlamBridge.isEnabled()) : Component.literal("?"));
        autoBtn.setMessage(onOff(NaroState.autoHit));
        hitBtn.setMessage(onOff(NaroState.bigHitbox));
        sizeBtn.setMessage(Component.literal("+" + NaroState.hitboxExtra()));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // eigener Hintergrund in extractRenderState
    }

    // ---------------------------------------------------------------- Zeichnen

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        double t = now / 1000.0;
        int x = x0();
        int y = y0();
        int h = panelH();

        // Bildschirm abdunkeln (Farbverlauf: oben dunkler)
        for (int yy = 0; yy < this.height; yy += 2) {
            double f = (double) yy / this.height;
            int a = (int) (0x90 - 0x30 * f);
            g.fill(0, yy, this.width, Math.min(yy + 2, this.height), (a << 24) | 0x05020F);
        }

        // Blasen ueber den ganzen Bildschirm (hinten)
        drawBubbles(g, 0, 0, this.width, this.height, now, 0.6, 0.35);

        // Leuchten um das Panel (weiche Huellen)
        double pulse = 0.5 + 0.5 * Math.sin(t * 2.0);
        for (int i = 6; i >= 1; i--) {
            int a = (int) ((10 + 14 * pulse) * (7 - i) / 6.0);
            rfill(g, x - i * 2, y - i * 2, x + PANEL_W + i * 2, y + h + i * 2, 10 + i * 2, (a << 24) | 0xB36BFF);
        }

        // Panel-Hintergrund mit Verlauf
        for (int yy = 0; yy < h; yy++) {
            double f = (double) yy / h;
            int col = lerp(0xEE170B33, 0xEE0A1030, f);
            int inset = cornerInset(yy, h, 12);
            g.fill(x + inset, y + yy, x + PANEL_W - inset, y + yy + 1, col);
        }

        // Kopfbereich mit Verlauf (animiert)
        for (int yy = 0; yy < HEADER_H; yy++) {
            double f = (double) yy / HEADER_H;
            int col = lerp(0xF05A2BC4, 0xF02A1470, f);
            int inset = cornerInset(yy, h, 12);
            g.fill(x + inset, y + yy, x + PANEL_W - inset, y + yy + 1, col);
        }
        // Lichtstreifen, der ueber den Kopf wandert
        int sweep = (int) ((t * 90) % (PANEL_W + 80)) - 40;
        for (int i = 0; i < 24; i++) {
            int sx = x + sweep + i;
            if (sx > x + 12 && sx < x + PANEL_W - 12) {
                int a = (int) (40 * Math.sin(Math.PI * i / 24.0));
                g.fill(sx, y + 4, sx + 1, y + HEADER_H - 2, (a << 24) | 0xFFFFFF);
            }
        }
        // Akzentlinie unter dem Kopf (Regenbogen-Lila)
        for (int xx = 12; xx < PANEL_W - 12; xx++) {
            int col = hsv(0.72 + 0.12 * Math.sin(xx / 40.0 + t * 1.5), 0.55, 1.0);
            g.fill(x + xx, y + HEADER_H, x + xx + 1, y + HEADER_H + 2, 0xFF000000 | col);
        }

        // Kacheln
        for (int i = 0; i < ROWS; i++) {
            int ry = rowY(i);
            boolean hover = mouseX >= x + PAD && mouseX <= x + PANEL_W - PAD && mouseY >= ry && mouseY <= ry + ROW_H;
            rfill(g, x + PAD, ry, x + PANEL_W - PAD, ry + ROW_H, 7, hover ? 0x40FFFFFF : 0x26FFFFFF);
            rfill(g, x + PAD, ry + 6, x + PAD + 3, ry + ROW_H - 6, 1, 0xFFB36BFF); // Akzent links
        }

        // Leuchten hinter den Schaltern
        glow(g, stunBtn, StunSlamBridge.isAvailable() && StunSlamBridge.isEnabled(), StunSlamBridge.isAvailable());
        glow(g, autoBtn, NaroState.autoHit, true);
        glow(g, hitBtn, NaroState.bigHitbox, true);

        // Blasen im Panel (vorne, kleiner und heller)
        drawBubbles(g, x + 4, y + HEADER_H + 2, x + PANEL_W - 4, y + h - 4, now + 5000, 1.0, 1.0);

        // Buttons
        super.extractRenderState(g, mouseX, mouseY, delta);

        // Titel mit wandernden Farben
        int tx = x + 16;
        String title = "NARO CLIENT";
        for (int i = 0; i < title.length(); i++) {
            String ch = String.valueOf(title.charAt(i));
            int col = 0xFF000000 | hsv(0.74 + 0.1 * Math.sin(t * 1.4 + i * 0.5), 0.35, 1.0);
            Component c = Component.literal(ch).withStyle(ChatFormatting.BOLD);
            g.text(this.font, c, tx, y + 9, col, true);
            tx += this.font.width(c);
        }
        g.text(this.font, Component.literal("Deine Mods & Kampf-Hilfen"), x + 16, y + 26, 0xFFC9B8F0, false);

        // Texte der Kacheln
        row(g, 0, "StunSlam", StunSlamBridge.isAvailable() ? "Axt + Streitkolben-Kombo  (Taste J)" : "StunSlam-JAR nicht gefunden");
        row(g, 1, "Auto-Hit", "Streitkolben + in der Luft: schlägt automatisch zu");
        row(g, 2, "Große Hitbox", "Roter Quader um Gegner (F3+B), Größe links");

        // Fusszeile
        g.text(this.font, Component.literal("Rechts-Shift: Menü    ·    F3+B: Hitbox anzeigen"),
                x + 16, y + h - FOOTER_H + 6, 0xFF8C7FB5, false);
    }

    private void row(GuiGraphicsExtractor g, int i, String title, String sub) {
        int tx = x0() + PAD + 12;
        int ry = rowY(i);
        g.text(this.font, Component.literal(title), tx, ry + 10, 0xFFFFFFFF, true);
        g.text(this.font, Component.literal(sub), tx, ry + 24, 0xFFB9B2D6, false);
    }

    private void glow(GuiGraphicsExtractor g, Button b, boolean on, boolean available) {
        int bx = b.getX();
        int by = b.getY();
        int col = !available ? 0x808080 : (on ? 0x35FF7A : 0xFF3A4A);
        for (int i = 4; i >= 1; i--) {
            int a = on ? 26 : 14;
            rfill(g, bx - i, by - i, bx + b.getWidth() + i, by + b.getHeight() + i, 5 + i, (a << 24) | col);
        }
    }

    // ---------------------------------------------------------------- Blasen

    private void drawBubbles(GuiGraphicsExtractor g, int minX, int minY, int maxX, int maxY,
                             long now, double sizeScale, double alphaScale) {
        int w = maxX - minX;
        int h = maxY - minY;
        if (w <= 0 || h <= 0) return;
        int count = alphaScale >= 1.0 ? 24 : BUBBLES;

        for (int i = 0; i < count; i++) {
            double s1 = frac(Math.sin((i + 1) * 12.9898) * 43758.5453);
            double s2 = frac(Math.sin((i + 1) * 78.233) * 12345.6789);
            double s3 = frac(Math.sin((i + 1) * 39.346) * 98765.4321);

            int r = Math.max(2, (int) ((2 + s1 * 9) * sizeScale));
            double speed = (0.015 + s2 * 0.035) * (0.6 + 0.4 * (r / 10.0 + 0.3));
            double travel = h + 2 * r + 24;
            double pos = (now * speed + s3 * travel) % travel;

            int cy = maxY + r + 12 - (int) pos;
            double sway = Math.sin(now / 800.0 + i * 1.7) * (4.0 + r * 0.6);
            int cx = minX + (int) (s2 * Math.max(1, w - 2 * r)) + r + (int) sway;

            int base = (i % 3 == 0) ? 0x7FD8FF : (i % 3 == 1 ? 0xB36BFF : 0xFF7AD9);
            circle(g, cx, cy, r, minX, minY, maxX, maxY, base, alphaScale);
        }
    }

    private static void circle(GuiGraphicsExtractor g, int cx, int cy, int r,
                               int minX, int minY, int maxX, int maxY, int rgb, double alphaScale) {
        int fillA = (int) (0x1E * alphaScale);
        int edgeA = (int) (0x80 * alphaScale);
        for (int dy = -r; dy <= r; dy++) {
            int yy = cy + dy;
            if (yy < minY || yy >= maxY) continue;
            int half = (int) Math.round(Math.sqrt((double) r * r - (double) dy * dy));
            int xa = Math.max(cx - half, minX);
            int xb = Math.min(cx + half + 1, maxX);
            if (xb <= xa) continue;
            g.fill(xa, yy, xb, yy + 1, (fillA << 24) | rgb);
            if (cx - half >= minX) g.fill(cx - half, yy, cx - half + 1, yy + 1, (edgeA << 24) | rgb);
            if (cx + half < maxX) g.fill(cx + half, yy, cx + half + 1, yy + 1, (edgeA << 24) | rgb);
        }
        int hx = cx - r / 2;
        int hy = cy - r / 2;
        if (r >= 3 && hx >= minX && hx + 2 <= maxX && hy >= minY && hy + 2 <= maxY) {
            g.fill(hx, hy, hx + 2, hy + 2, ((int) (0xC0 * alphaScale) << 24) | 0xFFFFFF);
        }
    }

    // ---------------------------------------------------------------- Helfer

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    /** Wie weit die Ecke am Zeilenrand nach innen rutscht (fuer runde Ecken). */
    private static int cornerInset(int row, int total, int r) {
        int d = Math.min(row, total - 1 - row);
        if (d >= r) return 0;
        double dy = r - d - 0.5;
        return r - (int) Math.round(Math.sqrt(Math.max(0.0, (double) r * r - dy * dy)));
    }

    /** Gefuelltes Rechteck mit runden Ecken. */
    private static void rfill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int r, int color) {
        int total = y1 - y0;
        for (int yy = 0; yy < total; yy++) {
            int inset = cornerInset(yy, total, r);
            g.fill(x0 + inset, y0 + yy, x1 - inset, y0 + yy + 1, color);
        }
    }

    private static int lerp(int a, int b, double f) {
        int aa = (int) (((a >>> 24) & 0xFF) + ((((b >>> 24) & 0xFF) - ((a >>> 24) & 0xFF)) * f));
        int ar = (int) (((a >> 16) & 0xFF) + ((((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f));
        int ag = (int) (((a >> 8) & 0xFF) + ((((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f));
        int ab = (int) ((a & 0xFF) + (((b & 0xFF) - (a & 0xFF)) * f));
        return (aa << 24) | (ar << 16) | (ag << 8) | ab;
    }

    /** HSV (0..1) nach RGB (ohne Alpha). */
    private static int hsv(double h, double s, double v) {
        h = h - Math.floor(h);
        double c = v * s;
        double hh = h * 6.0;
        double x = c * (1.0 - Math.abs(hh % 2.0 - 1.0));
        double r = 0, gg = 0, b = 0;
        if (hh < 1) { r = c; gg = x; }
        else if (hh < 2) { r = x; gg = c; }
        else if (hh < 3) { gg = c; b = x; }
        else if (hh < 4) { gg = x; b = c; }
        else if (hh < 5) { r = x; b = c; }
        else { r = c; b = x; }
        double m = v - c;
        return ((int) ((r + m) * 255) << 16) | ((int) ((gg + m) * 255) << 8) | (int) ((b + m) * 255);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
