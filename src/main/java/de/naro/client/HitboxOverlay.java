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
 * Festes Rechteck um jeden Gegner. Die Form dreht sich NICHT mit: Breite und Hoehe kommen
 * nur aus der Boxgroesse und der Entfernung. Gruen = in Reichweite, lila = zu weit weg.
 * Genau dieses Rechteck wird auch fuer den Klick-Treffer benutzt (Fadenkreuz im Rechteck = Treffer).
 */
public final class HitboxOverlay {
    private static final int COLOR_NEAR = 0xFF4DFF88;
    private static final int COLOR_FAR = 0xFFB36BFF;
    private static final double DRAW_RANGE = 24.0;
    private static final double MIN_DEPTH = 0.3;

    // Nachbildung des Sprint-/Speed-FOV von Minecraft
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

    /**
     * Bildschirm-Rechteck {x0, y0, x1, y1} (in GUI-Pixeln) fuer die vergroesserte Box des Gegners,
     * oder null, wenn er hinter dir ist. Gleiche Formel fuer Anzeige und Treffer.
     */
    static double[] screenRect(Minecraft mc, LocalPlayer p, Entity e, float pt, double extra) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        if (w <= 0 || h <= 0) return null;

        Vec3 eye = p.getEyePosition(pt);
        Vec3 f = p.getViewVector(pt).normalize();
        double rx = -f.z, rz = f.x;
        double rl = Math.sqrt(rx * rx + rz * rz);
        if (rl < 1.0e-6) return null;
        rx /= rl;
        rz /= rl;
        double ux = -rz * f.y;
        double uy = rz * f.z - rx * f.x;
        double uz = rx * f.y;

        double fovDeg = mc.options.fov().get() * (fovModOld + (fovMod - fovModOld) * pt);
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = (double) w / (double) h;

        Vec3 ip = e.getPosition(pt);
        AABB box = e.getBoundingBox().move(ip.x - e.getX(), ip.y - e.getY(), ip.z - e.getZ()).inflate(extra);

        // Mittelpunkt der Box im Kamera-Raum
        double x = (box.minX + box.maxX) / 2.0 - eye.x;
        double y = (box.minY + box.maxY) / 2.0 - eye.y;
        double z = (box.minZ + box.maxZ) / 2.0 - eye.z;
        double cx = x * rx + z * rz;
        double cy = x * ux + y * uy + z * uz;
        double cz = x * f.x + y * f.y + z * f.z;
        if (cz <= 0.0) return null; // hinter dir

        double d = Math.max(cz, MIN_DEPTH);
        double sx = (cx / d / (tanHalf * aspect) * 0.5 + 0.5) * w;
        double sy = (0.5 - cy / d / tanHalf * 0.5) * h;

        // feste Groesse: Breite = Mittel aus X- und Z-Ausdehnung, Hoehe = Y-Ausdehnung
        double boxW = ((box.maxX - box.minX) + (box.maxZ - box.minZ)) / 2.0;
        double boxH = box.maxY - box.minY;
        double halfW = boxW / 2.0 / d / (tanHalf * aspect) * 0.5 * w;
        double halfH = boxH / 2.0 / d / tanHalf * 0.5 * h;

        return new double[] {sx - halfW, sy - halfH, sx + halfW, sy + halfH};
    }

    private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (!NaroState.bigHitbox) return;
        if (NaroGizmos.active()) return; // 3D-Wuerfel ist da, Rechteck nicht noetig
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;

        float pt = delta.getGameTimeDeltaPartialTick(false);
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        double extra = NaroClient.currentExtra();
        Vec3 eye = p.getEyePosition(pt);
        AABB around = p.getBoundingBox().inflate(DRAW_RANGE);

        for (Entity e : mc.level.getEntities(p, around, ent -> NaroClient.isValidTarget(ent))) {
            double[] r = screenRect(mc, p, e, pt, extra);
            if (r == null) continue;
            int color = NaroClient.canHit(eye, e, extra) ? COLOR_NEAR : COLOR_FAR;
            rect(g, r[0], r[1], r[2], r[3], w, h, color);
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
        g.fill(x0, y0, x1, y0 + t, color);
        g.fill(x0, y1 - t, x1, y1, color);
        g.fill(x0, y0 + t, x0 + t, y1 - t, color);
        g.fill(x1 - t, y0 + t, x1, y1 - t, color);
    }
}
