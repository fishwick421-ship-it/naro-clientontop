package de.naro.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Optional;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class NaroClient implements ClientModInitializer {
    public static final String MOD_ID = "naroclient";
    public static final double REACH = 3.0;
    /** Maximale Entfernung (zur echten Box), die der Server noch akzeptiert. */
    public static final double SERVER_LIMIT = 6.0;

    private static KeyMapping openKey;
    private static KeyMapping trapKey;
    private static boolean attackWasDown = false;
    private static boolean useWasDown = false;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.open",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT,
                category));

        trapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.trap",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_R,
                category));

        NaroRender.register();

        // Vor dem normalen Tick: Klicks selbst auswerten
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            boolean down = mc.options.keyAttack.isDown();
            if (down && !attackWasDown) {
                bigHitboxClick(mc);
            }
            attackWasDown = down;

            boolean useDown = mc.options.keyUse.isDown();
            if (useDown && !useWasDown) {
                rightClickTrap(mc);
            }
            useWasDown = useDown;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openKey.consumeClick()) {
                if (mc.screen == null) {
                    mc.setScreen(new NaroScreen());
                }
            }
            while (trapKey.consumeClick()) {
                if (mc.screen == null && NaroState.obiTrap) {
                    NaroTrap.buildNow(mc);
                }
            }
            NaroTrap.refresh(mc);
            if (NaroState.autoHit) {
                autoHit(mc);
            }
        });
    }

    /**
     * Starrer Würfel um den Gegner: Mittelpunkt = Mitte des Gegners, Kantenlänge = 2 * half,
     * in alle Richtungen gleich und ohne Drehung (achsenparallel) - unabhängig von jeder Blickrichtung.
     * Nie kleiner als die echte Box. half <= 0 ergibt die normale Box.
     */
    public static AABB hitCube(Entity e, double half) {
        AABB base = e.getBoundingBox();
        if (half <= 0) return base;
        Vec3 c = base.getCenter();
        AABB cube = new AABB(c.x - half, c.y - half, c.z - half, c.x + half, c.y + half, c.z + half);
        return base.minmax(cube);
    }

    // --- Hilfsmethoden, die HitboxOverlay.java verwendet ---

    /** Aktuelle halbe Würfelkante (für die Anzeige). */
    public static double currentExtra() {
        return NaroState.hitboxHalf();
    }

    /** Gegner, den ich sehen kann (Sichtlinie frei, nicht durch Wände). */
    public static boolean isVisibleTarget(Entity e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (e == null || e == p || e.isSpectator() || !e.isPickable()) return false;
        return p == null || p.hasLineOfSight(e);
    }

    /** Ziel für Würfel-Hitbox und Anzeige: nur wenn die Hitbox im Panel AN ist und ich den Gegner sehe. */
    public static boolean isValidTarget(Entity e) {
        return NaroState.bigHitbox && isVisibleTarget(e);
    }

    /** Berührt der Würfel dieses Gegners meine eigene Box? (Blickrichtung egal) */
    public static boolean canHit(Vec3 eye, Entity e, double extra) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || e == null) return false;
        return hitCube(e, extra).intersects(p.getBoundingBox());
    }

    /** Eigene Zielsuche für Klicks: Strahl entlang der Blickrichtung gegen die Würfel-Boxen. */
    private static Entity findTarget(Minecraft mc, double half) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return null;

        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(REACH));

        double limit = REACH * REACH;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            limit = Math.min(limit, eye.distanceToSqr(mc.hitResult.getLocation()));
        }

        AABB search = p.getBoundingBox().expandTowards(look.scale(REACH)).inflate(2.0 + half);
        Entity best = null;
        double bestDist = limit;

        for (Entity e : mc.level.getEntities(p, search, NaroClient::isValidTarget)) {
            if (distanceToBox(eye, e.getBoundingBox()) > SERVER_LIMIT - 0.3) continue; // Server würde ablehnen
            AABB box = hitCube(e, half);
            Vec3 hit;
            if (box.contains(eye)) {
                hit = eye;
            } else {
                Optional<Vec3> clip = box.clip(eye, end);
                if (clip.isEmpty()) continue;
                hit = clip.get();
            }
            double d = eye.distanceToSqr(hit);
            if (d <= bestDist) {
                best = e;
                bestDist = d;
            }
        }
        return best;
    }

    /** Abstand eines Punktes zur Oberfläche/dem Inneren einer Box (0 = Punkt liegt in der Box). */
    public static double distanceToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0.0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0.0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0.0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Fester Würfel um eine vorgegebene Fußposition (x, y, z) des Gegners, z.B. die
     * weich interpolierte Position beim Zeichnen. Nie kleiner als die echte Box.
     */
    public static AABB lockedBox(Entity e, double extra, double x, double y, double z) {
        double w = e.getBbWidth() / 2.0;
        double h = e.getBbHeight();
        AABB base = new AABB(x - w, y, z - w, x + w, y + h, z + w);
        if (extra <= 0) return base;
        double cy = y + h / 2.0;
        AABB cube = new AABB(x - extra, cy - extra, z - extra, x + extra, cy + extra, z + extra);
        return base.minmax(cube);
    }

    /** Rechtsklick auf die Obi-Trap-Vorschau (Obsidian in der Hand): ganzer Käfig sofort. */
    private static void rightClickTrap(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (!NaroState.obiTrap || p == null || mc.screen != null) return;
        if (!p.getMainHandItem().is(Items.OBSIDIAN)) return;

        NaroTrap.refresh(mc);
        if (!NaroTrap.hasPreview() || !NaroTrap.crosshairOnPreview(mc)) return;

        NaroTrap.buildNow(mc);
        while (mc.options.keyUse.consumeClick()) {
            // Klick verbrauchen, damit Minecraft nicht zusätzlich einen Block setzt
        }
    }

    /** Linksklick mit Würfel-Hitbox: trifft auch, wenn das Fadenkreuz knapp danebenliegt. */
    private static void bigHitboxClick(Minecraft mc) {
        if (!NaroState.bigHitbox) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) return;
        if (mc.hitResult instanceof EntityHitResult) return; // normaler Treffer klappt schon

        Entity target = findTarget(mc, NaroState.hitboxHalf());
        if (target == null || !target.isAttackable()) return;

        mc.gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
    }

    /**
     * Auto-Hit: Streitkolben in der Hand + in der Luft + ein Gegner-Würfel berührt meine Box
     * -> sofort zuschlagen, jeden Tick (Spam). Die Blickrichtung spielt keine Rolle.
     */
    private static void autoHit(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.level == null || mc.screen != null) return;
        if (p.onGround()) return;
        if (!p.getMainHandItem().is(Items.MACE)) return;

        // Hitbox AN = Würfel, Hitbox AUS = normale Box des Gegners
        double half = NaroState.bigHitbox ? NaroState.hitboxHalf() : 0.0;
        AABB mine = p.getBoundingBox();
        AABB search = mine.inflate(half + 3.0);

        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(p, search, NaroClient::isVisibleTarget)) {
            if (!(e instanceof LivingEntity) || !e.isAttackable()) continue;
            if (!hitCube(e, half).intersects(mine)) continue;
            double d = p.distanceToSqr(e);
            if (d < bestDist) {
                best = e;
                bestDist = d;
            }
        }
        if (best == null) return;

        mc.gameMode.attack(p, best);
        p.swing(InteractionHand.MAIN_HAND);
    }
}
