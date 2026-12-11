package de.naro.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.LineGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Zeichnet die vergroesserte Hitbox als echten 3D-Wuerfel fest in der Welt um jeden Gegner.
 * Der Wuerfel haengt nur am Gegner, nicht an deinem Bildschirm.
 * Alle 12 Kanten als rote Linien. Hellrot = in Reichweite (Auto-Hit / Klick trifft), dunkelrot = zu weit weg.
 */
public final class NaroGizmos {
    private static final int COLOR_NEAR = 0xFFFF2A2A; // hellrot: in Reichweite
    private static final int COLOR_FAR = 0xFFB3141E;  // dunkelrot: zu weit weg
    private static final double RANGE = 32.0;

    private static long lastDrawNanos = 0L;

    private NaroGizmos() {}

    /** True, wenn der Wuerfel in den letzten Momenten gezeichnet wurde. */
    public static boolean active() {
        return System.nanoTime() - lastDrawNanos < 700_000_000L;
    }

    /** Wird jedes Bild von der Hitbox-Anzeige aufgerufen. true = wir haben gezeichnet (Standard ersetzen). */
    public static boolean emit() {
        if (!NaroState.bigHitbox) return false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return false;

        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 eye = p.getEyePosition(pt);
        double extra = NaroClient.currentExtra();

        AABB around = p.getBoundingBox().inflate(RANGE);
        for (Entity e : mc.level.getEntities(p, around, ent -> NaroClient.isValidTarget(ent))) {
            Vec3 ip = e.getPosition(pt);
            AABB real = e.getBoundingBox().move(ip.x - e.getX(), ip.y - e.getY(), ip.z - e.getZ());
            AABB big = NaroClient.lockedBox(e, extra, ip.x, ip.y, ip.z);

            boolean near = NaroClient.distanceToBox(eye, big) <= NaroClient.REACH
                    && NaroClient.distanceToBox(eye, real) <= NaroClient.SERVER_LIMIT;

            drawBox(big, near ? COLOR_NEAR : COLOR_FAR);
        }
        lastDrawNanos = System.nanoTime();
        return true;
    }

    /** Zeichnet alle 12 Kanten des Wuerfels einzeln als Linien. */
    private static void drawBox(AABB b, int color) {
        Vec3[] c = new Vec3[8];
