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

    /** Reichweite, in der die (vergroesserte) Hitbox getroffen werden kann. */
    static final double REACH = 3.0;
    /** Der Server lehnt Treffer ab, wenn die ECHTE Hitbox weiter als ~4 Bloecke weg ist. */
    static final double SERVER_LIMIT = 3.9;

    private static KeyMapping openKey;
    private static int autoHitCooldown = 0;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.open",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT,
                category));

        TripleTap.register(category);

        // Standard: die groesste Hitbox
        NaroState.hitboxStep = NaroState.HITBOX_STEPS.length - 1;

        // Sichtbare Hitbox (Overlay)
        HitboxOverlay.register();

        // Vor dem normalen Tick: Klick auf die grosse Hitbox trifft den Spieler sofort
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            // Kamera-Wackeln (Laufen) aus, damit der Quader fest am Gegner steht
            if (NaroState.bigHitbox && mc.options.bobView().get()) {
                mc.options.bobView().set(false);
            }
            bigHitboxClick(mc);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            HitboxOverlay.tick(mc);
            TripleTap.tick(mc);
            while (openKey.consumeClick()) {
                if (mc.screen == null) {
                    mc.setScreen(new NaroScreen());
                }
            }
            if (NaroState.autoHit) {
                autoHit(mc);
            }
        });
    }

    /** Aktuelle Zusatzgroesse der Hitbox (0, wenn die grosse Hitbox aus ist). */
    static double currentExtra() {
        return NaroState.bigHitbox ? NaroState.hitboxExtra() : 0.0;
    }

    /**
     * Feste Hitbox-Form: immer gleich gross (Breite/Hoehe des Entity-Typs im Stehen + extra auf allen Seiten),
     * egal ob der Gegner sich duckt, schwimmt oder rotiert. Sie haengt nur an der Position des Gegners.
     */
    static AABB lockedBox(Entity e, double extra, double x, double y, double z) {
        double half = e.getType().getWidth() / 2.0 + extra;
        double height = e.getType().getHeight();
        return new AABB(x - half, y - extra, z - half, x + half, y + height + extra, z + half);
    }

    static AABB lockedBox(Entity e, double extra) {
        return lockedBox(e, extra, e.getX(), e.getY(), e.getZ());
    }

    /** Abstand von einem Punkt zur naechsten Stelle einer Box (0 = Punkt ist in der Box). */
    static double distanceToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0.0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0.0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0.0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Genau DIE Regel, nach der die Box gruen wird UND Auto-Hit zuschlaegt:
     * Die sichtbare (vergroesserte) Box ist in Reichweite, und der Server nimmt den Treffer noch an.
     */
    static boolean canHit(Vec3 eye, Entity e, double extra) {
        AABB real = e.getBoundingBox();
        if (distanceToBox(eye, lockedBox(e, extra)) > REACH) return false;
        return distanceToBox(eye, real) <= SERVER_LIMIT;
    }

    static boolean isValidTarget(Entity e) {
        return e instanceof LivingEntity le && le.isAlive() && !e.isSpectator() && e.isAttackable();
    }

    /** Klick-Zielsuche: Blickstrahl gegen den sichtbaren 3D-Wuerfel (vergroesserte Box). */
    private static Entity findTargetByRay(Minecraft mc, double extra) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return null;

        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(REACH));

        double limit = REACH * REACH;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            limit = Math.min(limit, eye.distanceToSqr(mc.hitResult.getLocation()));
        }

        AABB search = p.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1.0 + extra);
        Entity best = null;
        double bestDist = limit;

        for (Entity e : mc.level.getEntities(p, search, ent -> isValidTarget(ent))) {
            if (!canHit(eye, e, extra)) continue;
            AABB box = lockedBox(e, extra);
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

    /** Auto-Hit-Zielsuche: alles, was in der sichtbaren Box-Reichweite ist. Fadenkreuz-Ziel hat Vorrang. */
    private static Entity findTargetInBox(Minecraft mc, double extra) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return null;

        Vec3 eye = p.getEyePosition();

        // 1) Gegner direkt im Fadenkreuz
        if (mc.hitResult instanceof EntityHitResult hit) {
            Entity e = hit.getEntity();
            if (isValidTarget(e) && canHit(eye, e, extra)) return e;
        }

        // 2) sonst der naechste Gegner, dessen sichtbare Box in Reichweite ist
        AABB search = p.getBoundingBox().inflate(REACH + extra + 1.0);
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(p, search, ent -> isValidTarget(ent))) {
            if (!canHit(eye, e, extra)) continue;
            double d = distanceToBox(eye, lockedBox(e, extra));
            if (d < bestDist) {
                best = e;
                bestDist = d;
            }
        }
        return best;
    }

    /**
     * Linksklick mit grosser Hitbox: Liegt das Fadenkreuz im roten Quader, wird der Spieler sofort
     * getroffen - auch bei einem ganz kurzen Klick und ohne dass man ihn vorher treffen muss.
     */
    private static void bigHitboxClick(Minecraft mc) {
        if (!NaroState.bigHitbox) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) return;
        if (mc.hitResult instanceof EntityHitResult) return; // normaler Treffer klappt schon

        Entity target = findTargetByRay(mc, NaroState.hitboxExtra());
        if (target == null) return;

        // Klick nur verbrauchen, wenn wir wirklich ein Ziel haben (Bloecke abbauen bleibt normal)
        if (!mc.options.keyAttack.consumeClick()) return;

        // Bildschirm direkt auf den Spieler ziehen, dann treffen
        aimAt(p, target);
        mc.gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
    }

    /** Dreht die Blickrichtung auf die Mitte des Gegners. */
    private static void aimAt(LocalPlayer p, Entity target) {
        Vec3 eye = p.getEyePosition();
        Vec3 c = target.getBoundingBox().getCenter();
        double dx = c.x - eye.x;
        double dy = c.y - eye.y;
        double dz = c.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horiz));
        p.setYRot(yaw);
        p.setXRot(pitch);
    }

    /** Spammt Angriffe: nur mit Streitkolben in der Hand und nur in der Luft. */
    private static void autoHit(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.screen != null) return;
        if (player.onGround()) return;
        if (!player.getMainHandItem().is(Items.MACE)) return;

        // Aufladung egal: er schlaegt auch ungeladen zu. Kleine Pause zwischen den Schlaegen,
        // damit nicht jeden Tick Pakete gesendet werden (das hat vorher geruckelt).
        if (autoHitCooldown > 0) {
            autoHitCooldown--;
            return;
        }

        Entity target = findTargetInBox(mc, currentExtra());
        if (target == null) return;

        autoHitCooldown = 3;
        mc.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND);
    }
}
