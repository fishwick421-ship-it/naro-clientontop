package de.naro.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 3D-Quader aus 12 roten Linien um jeden Gegner. Die 8 Ecken sitzen fest in der Welt am Gegner
 * (nicht am Bildschirm) und werden nur auf dein Bild umgerechnet.
 * Wird nur benutzt, wenn der Quader der Hitbox-Anzeige (F3+B, NaroGizmos) nicht aktiv ist.
 * Hellrot = in Reichweite, dunkelrot = zu weit weg.
 */
public final class HitboxOverlay {
    private static final int COLOR_NEAR = 0xFFFF2A2A;
    private static final int COLOR_FAR = 0xFFB3141E;
    private static final double NEAR_PLANE = 0.05;
    private static final double DRAW_RANGE = 24.0;

    // Nachbildung des Sprint-/Speed-FOV von Minecraft, damit die Linien auch beim Sprinten passen
    private static float fovMod = 1.0f;
    private static float fovModOld = 1.0f;

    private HitboxOverlay() {}

    public static void register() {
        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(NaroClient.MOD_ID, "hitbox_overlay"),
                HitboxOverlay::extract);
    }

    public static void tick(Minecraft mc) {
        fovModOld = fovMod;
        LocalPlayer p = mc.player;
        if (p == null) return;
        float target = (float) ((p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1 + 1.0) / 2.0);
        if (Float.isNaN(target) || Float.isInfinite(target)) target = 1.0f;
        float scale = mc.options.fovEffectScale().get().floatValue();
        target = 1.0f + (target - 1.0f) * scale;
        fovMod += (target - fovMod) * 0.5f;
        fovMod = Math.max(0.1f, Math.min(1.5f, fovMod));
    }

    private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (!NaroState.bigHitbox) return;
        if (NaroGizmos.active()) return; // echter 3D-Quader (F3+B) ist schon da
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;

        float pt = delta.getGameTimeDeltaPartialTick(false);
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        if (w <= 0 || h <= 0) return;

        // Kamera
        Vec3 eye = p.getEyePosition(pt);
        Vec3 f = p.getViewVector(pt).normalize();
        double rx = -f.z, rz = f.x;
        double rl = Math.sqrt(rx * rx + rz * rz);
        if (rl < 1.0e-6) return;
        rx /= rl;
        rz /= rl;
        double ux = -rz * f.y;
        double uy = rz * f.z - rx * f.x;
        double uz = rx * f.y;

        double fovDeg = mc.options.fov().get() * (fovModOld + (fovMod - fovModOld) * pt);
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = (double) w / (double) h;

        double extra = NaroClient.currentExtra();
        AABB around = p.getBoundingBox().inflate(DRAW_RANGE);

        for (Entity e : mc.level.getEntities(p, around, ent -> NaroClient.isValidTarget(ent))) {
            Vec3 ip = e.getPosition(pt);
            AABB box = NaroClient.lockedBox(e, extra, ip.x, ip.y, ip.z);
            int color = NaroClient.canHit(eye, e, extra) ? COLOR_NEAR : COLOR_FAR;

            // 8 Ecken im Kamera-Raum (x = rechts, y = hoch, z = vorwaerts)
            double[][] c = new double[8][];
            for (int i = 0; i < 8; i++) {
                double x = ((i & 1) == 0 ? box.minX : box.maxX) - eye.x;
                double y = ((i & 2) == 0 ? box.minY : box.maxY) - eye.y;
                double z = ((i & 4) == 0 ? box.minZ : box.maxZ) - eye.z;
                c[i] = new double[] {
                        x * rx + z * rz,
                        x * ux + y * uy + z * uz,
                        x * f.x + y * f.y + z * f.z};
            }

            // 12 Kanten: Ecken, die sich in genau einem Bit unterscheiden
            for (int a = 0; a < 8; a++) {
                for (int bit = 1; bit <= 4; bit <<= 1) {
                    int b = a ^ bit;
                    if (b > a) edge(g, c[a], c[b], tanHalf, aspect, w, h, color);
                }
            }
        }
    }

    private static void edge(GuiGraphicsExtractor g, double[] p0, double[] p1,
                             double tanHalf, double aspect, int w, int h, int color) {
        double[] a = p0;
        double[] b = p1;
        if (a[2] < NEAR_PLANE && b[2] < NEAR_PLANE) return;
        if (a[2] < NEAR_PLANE) {
            a = clip(a, b);
        } else if (b[2] < NEAR_PLANE) {
            b = clip(b, a);
        }
        double x0 = (a[0] / a[2] / (tanHalf * aspect) * 0.5 + 0.5) * w;
        double y0 = (0.5 - a[1] / a[2] / tanHalf * 0.5) * h;
        double x1 = (b[0] / b[2] / (tanHalf * aspect) * 0.5 + 0.5) * w;
        double y1 = (0.5 - b[1] / b[2] / tanHalf * 0.5) * h;
        line(g, x0, y0, x1, y1, w, h, color);
    }

    private static double[] clip(double[] behind, double[] front) {
        double t = (NEAR_PLANE - behind[2]) / (front[2] - behind[2]);
        return new double[] {
                behind[0] + (front[0] - behind[0]) * t,
                behind[1] + (front[1] - behind[1]) * t,
                NEAR_PLANE};
    }

    /** Linie aus kleinen Rechtecken, 2 Pixel dick. */
    private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1,
                             int w, int h, int color) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        if (Math.abs(dx) < 1.0e-9 && Math.abs(dy) < 1.0e-9) return;
        if (Math.abs(dx) > 20000 || Math.abs(dy) > 20000) return;

        if (Math.abs(dx) >= Math.abs(dy)) {
            if (x0 > x1) { double t = x0; x0 = x1; x1 = t; t = y0; y0 = y1; y1 = t; }
            double slope = (y1 - y0) / (x1 - x0);
            int xs = (int) Math.max(Math.floor(x0), -1);
            int xe = (int) Math.min(Math.ceil(x1), w);
            int runStart = xs;
            int runY = Integer.MIN_VALUE;
            for (int x = xs; x <= xe; x++) {
                int y = (int) Math.round(y0 + (x - x0) * slope);
                if (y != runY) {
                    if (runY != Integer.MIN_VALUE && runY >= -2 && runY <= h) {
                        g.fill(runStart, runY, x + 1, runY + 2, color);
                    }
                    runStart = x;
                    runY = y;
                }
            }
            if (runY != Integer.MIN_VALUE && runY >= -2 && runY <= h) {
                g.fill(runStart, runY, xe + 1, runY + 2, color);
            }
        } else {
            if (y0 > y1) { double t = x0; x0 = x1; x1 = t; t = y0; y0 = y1; y1 = t; }
            double slope = (x1 - x0) / (y1 - y0);
            int ys = (int) Math.max(Math.floor(y0), -1);
            int ye = (int) Math.min(Math.ceil(y1), h);
            int runStart = ys;
            int runX = Integer.MIN_VALUE;
            for (int y = ys; y <= ye; y++) {
                int x = (int) Math.round(x0 + (y - y0) * slope);
                if (x != runX) {
                    if (runX != Integer.MIN_VALUE && runX >= -2 && runX <= w) {
                        g.fill(runX, runStart, runX + 2, y + 1, color);
                    }
                    runStart = y;
                    runX = x;
                }
            }
            if (runX != Integer.MIN_VALUE && runX >= -2 && runX <= w) {
                g.fill(runX, runStart, runX + 2, ye + 1, color);
            }
        }
    }
}
