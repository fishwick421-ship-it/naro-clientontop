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

    private static final int COL_PANEL = 0xA0101018;
    private static final int COL_HEADER = 0xB01B1830;
    private static final int COL_ACCENT = 0xFF7C5CFF;
    private static final int COL_CARD = 0x38FFFFFF;
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_SUB = 0xFFB4B4C8;

    private Button stunBtn;
    private Button autoBtn;
    private Button hitBtn;
    private Button sizeBtn;

    public NaroScreen() {
        super(Component.literal("Naro Client"));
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
        sizeBtn.setMessage(Component.literal("+" + NaroState.hitboxExtra()));
    }

    /** Ohne Standard-Abdunklung, damit das Panel durchsichtig bleibt. */
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // absichtlich leer
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = x0();
        int y = y0();
        int h = panelH();

        // Panel + Kopf + Akzentlinie
        g.fill(x, y, x + PANEL_W, y + h, COL_PANEL);
        g.fill(x, y, x + PANEL_W, y + HEADER_H, COL_HEADER);
        g.fill(x, y + HEADER_H - 2, x + PANEL_W, y + HEADER_H, COL_ACCENT);
        g.fill(x, y, x + 3, y + h, COL_ACCENT);

        // Karten
        for (int i = 0; i < ROWS; i++) {
            int ry = rowY(i);
            g.fill(x + PAD, ry, x + PANEL_W - PAD, ry + ROW_H, COL_CARD);
        }

        // Widgets (Buttons) zeichnen
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        // Texte
        g.text(this.font, Component.literal("Naro Client").withStyle(ChatFormatting.BOLD),
                x + PAD + 4, y + 8, COL_TEXT, false);
        g.text(this.font, Component.literal("Deine Mods"), x + PAD + 4, y + 20, COL_SUB, false);

        row(g, 0, "StunSlam",
                StunSlamBridge.isAvailable() ? "Axt + Streitkolben-Kombo  (Taste J)" : "StunSlam-JAR nicht gefunden");
        row(g, 1, "Auto-Hit", "Streitkolben in der Hand + in der Luft");
        row(g, 2, "Große Hitbox", "Gegner leichter treffen (Größe rechts)");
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
