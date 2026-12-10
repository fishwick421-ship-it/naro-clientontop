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
 * Zeichnet die (vergroesserte) Hitbox als Rechteck um jeden Gegner (folgt ihm immer).
 * Gruen = in Reichweite (Auto-Hit / Klick trifft), lila = noch zu weit weg.
 * Die Box ist exakt die, die NaroClient auch fuer Treffer benutzt.
 */
public final class HitboxOverlay {
    private static final int COLOR_NEAR = 0xFF4DFF88;
    private static final int COLOR_FAR = 0xFFB36BFF;
    private static final double NEAR_PLANE = 0.05;
    private static final double DRAW_RANGE = 24.0;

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
            // Rechteck um die ganze Box: kleinste/groesste Bildschirmkoordinate aller Kanten
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            boolean any = false;
            for (int a = 0; a < 8; a++) {
                for (int bit = 1; bit <= 4; bit <<= 1) {
                    int b = a ^ bit;
                    if (b < a) continue;
                    double[] pa = c[a];
                    double[] pb = c[b];
                    if (pa[2] < NEAR_PLANE && pb[2] < NEAR_PLANE) continue;
                    if (pa[2] < NEAR_PLANE) pa = clip(pa, pb);
                    else if (pb[2] < NEAR_PLANE) pb = clip(pb, pa);
                    for (double[] q : new double[][] {pa, pb}) {
                        double sx = (q[0] / q[2] / (tanHalf * aspect) * 0.5 + 0.5) * w;
                        double sy = (0.5 - q[1] / q[2] / tanHalf * 0.5) * h;
                        minX = Math.min(minX, sx);
                        maxX = Math.max(maxX, sx);
                        minY = Math.min(minY, sy);
                        maxY = Math.max(maxY, sy);
                        any = true;
                    }
                }
            }
            // Steht man IN der Box, fuellt sie den ganzen Bildschirm: Rahmen am Bildrand
            if (NaroClient.distanceToBox(eye, box) <= 0.0) {
                minX = 0; minY = 0; maxX = w; maxY = h;
            } else if (!any) {
                continue; // Box liegt komplett hinter dir
            }
            rect(g, minX, minY, maxX, maxY, w, h, color);
        }
    }

    /** Rechteck-Rahmen (2 Pixel dick), am Bildrand abgeschnitten. */
    private static void rect(GuiGraphicsExtractor g, double fx0, double fy0, double fx1, double fy1,
                             int w, int h, int color) {
        int x0 = (int) Math.max(Math.round(fx0), 0);
        int y0 = (int) Math.max(Math.round(fy0), 0);
        int x1 = (int) Math.min(Math.round(fx1), w);
        int y1 = (int) Math.min(Math.round(fy1), h);
        if (x1 - x0 < 4 || y1 - y0 < 4) return;
        int t = 2;
        g.fill(x0, y0, x1, y0 + t, color);          // oben
        g.fill(x0, y1 - t, x1, y1, color);          // unten
        g.fill(x0, y0 + t, x0 + t, y1 - t, color);  // links
        g.fill(x1 - t, y0 + t, x1, y1 - t, color);  // rechts
    }

    /** Liefert den Punkt auf der Strecke "behind" -> "front", der genau auf der Near-Plane liegt. */
    private static double[] clip(double[] behind, double[] front) {
        double t = (NEAR_PLANE - behind[2]) / (front[2] - behind[2]);
        return new double[] {
                behind[0] + (front[0] - behind[0]) * t,
                behind[1] + (front[1] - behind[1]) * t,
                NEAR_PLANE};
    }
}
