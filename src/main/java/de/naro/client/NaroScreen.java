package de.naro.client;

import java.util.Random;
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
    private static final int ROWS = 4;

    private static final int COL_PANEL = 0xA00E0C1C;
    private static final int COL_HEADER = 0xB01B1830;
    private static final int COL_ACCENT = 0xFF7C5CFF;
    private static final int COL_CARD = 0x30FFFFFF;
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_SUB = 0xFFB4B4C8;

    // Bubbles
    private static final int BUBBLES = 18;
    private final float[] bxFrac = new float[BUBBLES];
    private final float[] bOffset = new float[BUBBLES];
    private final float[] bSpeed = new float[BUBBLES];
    private final float[] bPhase = new float[BUBBLES];
    private final int[] bRadius = new int[BUBBLES];
    private final long startNanos = System.nanoTime();

    private Button stunBtn;
    private Button autoBtn;
    private Button hitBtn;
    private Button sizeBtn;
    private Button trapBtn;

    public NaroScreen() {
        super(Component.literal("Naro Client"));
        Random r = new Random(1337);
        for (int i = 0; i < BUBBLES; i++) {
            bxFrac[i] = r.nextFloat();
            bOffset[i] = r.nextFloat();
            bSpeed[i] = 0.04f + r.nextFloat() * 0.07f;
            bPhase[i] = r.nextFloat() * 6.28f;
            bRadius[i] = 3 + r.nextInt(9);
        }
    }

    private int panelH() {
        return HEADER_H + PAD + ROWS * (ROW_H + PAD);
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

        stunBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            StunSlamBridge.toggle();
            refresh();
        }).bounds(bx, rowY(0) + 10, 56, 20).build());

        autoBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.autoHit = !NaroState.autoHit;
            refresh();
        }).bounds(bx, rowY(1) + 10, 56, 20).build());

        hitBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.bigHitbox = !NaroState.bigHitbox;
            refresh();
        }).bounds(bx, rowY(2) + 10, 56, 20).build());

        sizeBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.cycleHitboxStep();
            refresh();
        }).bounds(bx - 50, rowY(2) + 10, 46, 20).build());

        trapBtn = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            NaroState.obiTrap = !NaroState.obiTrap;
            refresh();
        }).bounds(bx, rowY(3) + 10, 56, 20).build());

        refresh();
    }

    private static Component onOff(boolean on) {
        return Component.literal(on ? "AN" : "AUS")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private void refresh() {
        stunBtn.active = StunSlamBridge.isAvailable();
        stunBtn.setMessage(StunSlamBridge.isAvailable()
                ? onOff(StunSlamBridge.isEnabled())
                : Component.literal("—"));
        autoBtn.setMessage(onOff(NaroState.autoHit));
        hitBtn.setMessage(onOff(NaroState.bigHitbox));
        trapBtn.setMessage(onOff(NaroState.obiTrap));
        // Kantenlänge des Würfels in Blöcken
        sizeBtn.setMessage(Component.literal(String.valueOf(NaroState.hitboxHalf() * 2) + " B"));
    }

    /** Ohne Standard-Abdunklung, damit das Panel durchsichtig bleibt. */
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // absichtlich leer
    }

    /** Gefüllter Kreis aus Zeilen, begrenzt auf das Panel; mit hellem Rand und Glanzpunkt. */
    private void bubble(GuiGraphicsExtractor g, int cx, int cy, int r, int px, int py, int pw, int ph) {
        for (int dy = -r; dy <= r; dy++) {
            int yy = cy + dy;
            if (yy < py || yy >= py + ph) continue;
            int hw = (int) Math.sqrt((double) r * r - (double) dy * dy);
            int x1 = Math.max(cx - hw, px);
            int x2 = Math.min(cx + hw + 1, px + pw);
            if (x2 <= x1) continue;
            boolean edgeRow = Math.abs(dy) >= r - 1;
            g.fill(x1, yy, x2, yy + 1, edgeRow ? 0x70C9BBFF : 0x287C5CFF);
            if (!edgeRow) {
                if (cx - hw >= px) g.fill(cx - hw, yy, cx - hw + 1, yy + 1, 0x80C9BBFF);
                if (cx + hw < px + pw) g.fill(cx + hw, yy, cx + hw + 1, yy + 1, 0x80C9BBFF);
            }
        }
        // Glanzpunkt oben links
        int hx = cx - r / 2;
        int hy = cy - r / 2;
        if (r >= 5 && hx >= px && hx + 2 <= px + pw && hy >= py && hy + 2 <= py + ph) {
            g.fill(hx, hy, hx + 2, hy + 2, 0xB0FFFFFF);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = x0();
        int y = y0();
        int h = panelH();
        float t = (System.nanoTime() - startNanos) / 1_000_000_000f;

        // Panel + Kopf + Akzent
        g.fill(x, y, x + PANEL_W, y + h, COL_PANEL);
        g.fill(x, y, x + PANEL_W, y + HEADER_H, COL_HEADER);
        g.fill(x, y + HEADER_H - 2, x + PANEL_W, y + HEADER_H, COL_ACCENT);
        g.fill(x, y, x + 3, y + h, COL_ACCENT);

        // Bubbles steigen langsam nach oben und wackeln seitlich
        for (int i = 0; i < BUBBLES; i++) {
            float prog = (bOffset[i] + t * bSpeed[i]) % 1.0f;
            int cy = y + h + bRadius[i] - (int) (prog * (h + 2 * bRadius[i]));
            int cx = x + 8 + (int) (bxFrac[i] * (PANEL_W - 16))
                    + (int) (Math.sin(t * 0.9f + bPhase[i]) * 6);
            bubble(g, cx, cy, bRadius[i], x, y, PANEL_W, h);
        }

        // Karten (glasig, Bubbles scheinen durch)
        for (int i = 0; i < ROWS; i++) {
            int ry = rowY(i);
            g.fill(x + PAD, ry, x + PANEL_W - PAD, ry + ROW_H, COL_CARD);
            g.fill(x + PAD, ry, x + PANEL_W - PAD, ry + 1, 0x50FFFFFF);
        }

        // Buttons
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        // Texte
        g.text(this.font, Component.literal("Naro Client").withStyle(ChatFormatting.BOLD),
                x + PAD + 4, y + 8, COL_TEXT, false);
        g.text(this.font, Component.literal("Deine Mods"), x + PAD + 4, y + 20, COL_SUB, false);

        row(g, 0, "StunSlam",
                StunSlamBridge.isAvailable() ? "Axt + Streitkolben-Kombo  (Taste J)" : "StunSlam-JAR nicht gefunden");
        row(g, 1, "Auto-Hit", "Streitkolben + Luft: schlägt sofort zu");
        row(g, 2, "Hitbox-Würfel", "Würfel um Gegner (Größe rechts)");
        row(g, 3, "Obi Trap", "Obsidian in Hand, Rechtsklick baut");
    }

    private void row(GuiGraphicsExtractor g, int i, String name, String desc) {
        int tx = x0() + PAD + 8;
        int ry = rowY(i);
        g.text(this.font, Component.literal(name), tx, ry + 8, COL_TEXT, false);
        g.text(this.font, Component.literal(desc), tx, ry + 22, COL_SUB, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
