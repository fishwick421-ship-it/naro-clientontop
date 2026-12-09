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
 * Zeichnet die (vergroesserte) Hitbox als Rahmen ueber das Bild.
 * Gruen = in Reichweite (Auto-Hit / Klick trifft), lila = noch zu weit weg.
 * Die Box ist exakt die, die NaroClient auch fuer Treffer benutzt.
 */
public final class HitboxOverlay {
    private static final int COLOR_NEAR = 0xFF4DFF88;
    private static final int COLOR_FAR = 0xFFB36BFF;
    private static final double NEAR_PLANE = 0.05;
    private static final double DRAW_RANGE = 12.0;

    // Nachbildung des Sprint-/Speed-FOV von Minecraft, damit die Box auch beim Sprinten passt
    private static float fovMod = 1.0f;
    private static float fovModOld = 1.0f;

    private HitboxOverlay() {}

    public static void register() {
        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(NaroClient.MOD_ID, "hitbox_overlay"),
                HitboxOverlay::extract);
    }

    /** Einmal pro Tick: FOV-Faktor wie in Minecraft nachfuehren. */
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
        // up = right x forward
        double ux = -rz * f.y;
        double uy = rz * f.z - rx * f.x;
        double uz = rx * f.y;

        double fovDeg = mc.options.fov().get() * (fovModOld + (fovMod - fovModOld) * pt);
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = (double) w / (double) h;

        double extra = NaroClient.currentExtra();
        AABB around = p.getBoundingBox().inflate(DRAW_RANGE);

        for (Entity e : mc.level.getEntities(p, around, ent -> NaroClient.isValidTarget(ent))) {
            // Position zwischen den Ticks glaetten, damit die Box mit dem Modell mitlaeuft
            Vec3 ip = e.getPosition(pt);
            AABB real = e.getBoundingBox().move(ip.x - e.getX(), ip.y - e.getY(), ip.z - e.getZ());
            AABB box = real.inflate(extra);

            boolean near = NaroClient.distanceToBox(eye, box) <= NaroClient.REACH
                    && NaroClient.distanceToBox(eye, real) <= NaroClient.SERVER_LIMIT;
            int color = near ? COLOR_NEAR : COLOR_FAR;

            double[][] c = new double[8][];
            int i = 0;
            for (int xi = 0; xi < 2; xi++) {
                for (int yi = 0; yi < 2; yi++) {
                    for (int zi = 0; zi < 2; zi++) {
                        double x = (xi == 0 ? box.minX : box.maxX) - eye.x;
                        double y = (yi == 0 ? box.minY : box.maxY) - eye.y;
                        double z = (zi == 0 ? box.minZ : box.maxZ) - eye.z;
                        // Kamera-Raum: x = rechts, y = hoch, z = vorwaerts
                        c[i++] = new double[] {
                                x * rx + z * rz,
                                x * ux + y * uy + z * uz,
                                x * f.x + y * f.y + z * f.z};
                    }
                }
            }
            // Ecken-Index = xi*4 + yi*2 + zi ; Kanten verbinden Ecken, die sich in genau 1 Bit unterscheiden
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
        // Gegen die Near-Plane abschneiden, damit nichts hinter der Kamera gezeichnet wird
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

    /** Liefert den Punkt auf der Strecke "behind" -> "front", der genau auf der Near-Plane liegt. */
    private static double[] clip(double[] behind, double[] front) {
        double t = (NEAR_PLANE - behind[2]) / (front[2] - behind[2]);
        return new double[] {
                behind[0] + (front[0] - behind[0]) * t,
                behind[1] + (front[1] - behind[1]) * t,
                NEAR_PLANE};
    }

    /** Einfache Linie aus kleinen Rechtecken (zusammenhaengende Stuecke werden zu einem Rechteck). */
    private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1,
                             int w, int h, int color) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        if (Math.abs(dx) < 1.0e-9 && Math.abs(dy) < 1.0e-9) return;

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
                    if (runY != Integer.MIN_VALUE && runY >= -1 && runY <= h) {
                        g.fill(runStart, runY, x, runY + 1, color);
                    }
                    runStart = x;
                    runY = y;
                }
            }
            if (runY != Integer.MIN_VALUE && runY >= -1 && runY <= h) {
                g.fill(runStart, runY, xe + 1, runY + 1, color);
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
                    if (runX != Integer.MIN_VALUE && runX >= -1 && runX <= w) {
                        g.fill(runX, runStart, runX + 1, y, color);
                    }
                    runStart = y;
                    runX = x;
                }
            }
            if (runX != Integer.MIN_VALUE && runX >= -1 && runX <= w) {
                g.fill(runX, runStart, runX + 1, ye + 1, color);
            }
        }
    }
}
