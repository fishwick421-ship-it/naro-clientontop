package de.naro.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class NaroScreen extends Screen {
    private static final int PANEL_W = 320;
    private static final int HEADER_H = 34;
    private static final int ROW_H = 40;
    private static final int PAD = 8;
    private static final int ROWS = 3;

    private static final int COL_PANEL = 0xA0141420;
    private static final int COL_HEADER = 0xB0281A4A;
    private static final int COL_ACCENT = 0xFFB36BFF;
    private static final int COL_CARD = 0x3CFFFFFF;
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_SUB = 0xFFB4B4B8;

    private static final int BUBBLES = 22;

    private Button stunBtn;
    private Button autoBtn;
    private Button hitBtn;
    private Button sizeBtn;

    public NaroScreen() {
        super(Component.literal("Naro Client"));
    }

    private int panelH() {
        return HEADER_H + PAD + ROWS * (ROW_H + PAD) + PAD;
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
        int bx = x0() + PANEL_W - PAD - 56;

        stunBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            StunSlamBridge.toggle();
            refresh();
        }).bounds(bx, rowY(0) + 10, 56, 20).build());

        autoBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.autoHit = !NaroState.autoHit;
            refresh();
        }).bounds(bx, rowY(1) + 10, 56, 20).build());

        hitBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.bigHitbox = !NaroState.bigHitbox;
            refresh();
        }).bounds(bx, rowY(2) + 10, 56, 20).build());

        sizeBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.cycleHitboxStep();
            refresh();
        }).bounds(bx - 50, rowY(2) + 10, 46, 20).build());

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
        // kein Standard-Hintergrund, wir malen selbst
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = x0();
        int y = y0();
        int h = panelH();

        // Panel + Kopf + Akzentstreifen
        g.fill(x, y, x + PANEL_W, y + h, COL_PANEL);
        g.fill(x, y, x + PANEL_W, y + HEADER_H, COL_HEADER);
        g.fill(x, y + HEADER_H, x + PANEL_W, y + HEADER_H + 2, COL_ACCENT);
        g.fill(x, y, x + 3, y + h, COL_ACCENT);

        // Karten
        for (int i = 0; i < ROWS; i++) {
            int ry = rowY(i);
            g.fill(x + PAD, ry, x + PANEL_W - PAD, ry + ROW_H, 0x3CFFFFFF);
        }

        // Bubbles
        drawBubbles(g, x + 3, y + HEADER_H + 2, x + PANEL_W, y + h);

        // Buttons
        super.extractRenderState(g, mouseX, mouseY, delta);

        // Texte
        g.text(this.font, Component.literal("Naro Client").withStyle(ChatFormatting.BOLD), x + 14, y + 6, COL_TEXT, false);
        g.text(this.font, Component.literal("Deine Mods"), x + 14, y + 20, COL_SUB, false);

        row(g, 0, "StunSlam", StunSlamBridge.isAvailable() ? "Axt + Streitkolben-Kombo  (Taste J)" : "StunSlam-JAR nicht gefunden");
        row(g, 1, "Auto-Hit", "Streitkolben in der Hand + in der Luft");
        row(g, 2, "Große Hitbox", "Gegner leichter treffen (Größe rechts)");
    }

    private void row(GuiGraphicsExtractor g, int i, String title, String sub) {
        int tx = x0() + PAD + 8;
        int ry = rowY(i);
        g.text(this.font, Component.literal(title), tx, ry + 8, COL_TEXT, false);
        g.text(this.font, Component.literal(sub), tx, ry + 22, COL_SUB, false);
    }

    /** Aufsteigende, leicht schwankende Blasen im Panel. */
    private void drawBubbles(GuiGraphicsExtractor g, int minX, int minY, int maxX, int maxY) {
        long now = System.currentTimeMillis();
        int w = maxX - minX;
        int h = maxY - minY;
        if (w <= 0 || h <= 0) return;

        for (int i = 0; i < BUBBLES; i++) {
            // feste Zufallswerte pro Blase
            double s1 = frac(Math.sin(i * 12.9898) * 43758.5453);
            double s2 = frac(Math.sin(i * 78.233) * 12345.6789);
            double s3 = frac(Math.sin(i * 39.346) * 98765.4321);

            int r = 3 + (int) (s1 * 7);                 // Radius 3..9
            double speed = 0.018 + s2 * 0.030;          // Pixel pro ms
            double travel = h + 2 * r + 20;
            double pos = (now * speed + s3 * travel) % travel;

            int cy = maxY + r + 10 - (int) pos;
            double sway = Math.sin(now / 700.0 + i * 1.7) * 6.0;
            int cx = minX + (int) (s2 * (w - 2 * r)) + r + (int) sway;

            circle(g, cx, cy, r, minX, minY, maxX, maxY);
        }
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    private static void circle(GuiGraphicsExtractor g, int cx, int cy, int r,
                               int minX, int minY, int maxX, int maxY) {
        for (int dy = -r; dy <= r; dy++) {
            int yy = cy + dy;
            if (yy < minY || yy >= maxY) continue;
            int half = (int) Math.round(Math.sqrt((double) r * r - (double) dy * dy));
            int xa = Math.max(cx - half, minX);
            int xb = Math.min(cx + half + 1, maxX);
            if (xb <= xa) continue;
            g.fill(xa, yy, xb, yy + 1, 0x24B36BFF);               // Fuellung
            // Rand links/rechts
            if (cx - half >= minX) g.fill(cx - half, yy, cx - half + 1, yy + 1, 0x70D9B3FF);
            if (cx + half < maxX) g.fill(cx + half, yy, cx + half + 1, yy + 1, 0x70D9B3FF);
        }
        // Glanzpunkt oben links
        int hx = cx - r / 2;
        int hy = cy - r / 2;
        if (hx >= minX && hx + 2 <= maxX && hy >= minY && hy + 2 <= maxY) {
            g.fill(hx, hy, hx + 2, hy + 2, 0xB0FFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
