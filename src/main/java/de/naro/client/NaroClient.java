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
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class NaroClient implements ClientModInitializer {
    public static final String MOD_ID = "naroclient";
    private static final double REACH = 3.0;

    private static KeyMapping openKey;
    private static boolean attackWasDown = false;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.open",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT,
                category));

        // Vor dem normalen Tick: Klick mit großer Hitbox selbst ausführen
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            boolean down = mc.options.keyAttack.isDown();
            if (down && !attackWasDown) {
                bigHitboxClick(mc);
            }
            attackWasDown = down;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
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

    /** Eigene Zielsuche: Strahl gegen Entity-Boxen, die um "extra" Blöcke vergrößert sind. */
    private static Entity findTarget(Minecraft mc, double extra) {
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

        for (Entity e : mc.level.getEntities(p, search, ent -> !ent.isSpectator() && ent.isPickable())) {
            AABB box = e.getBoundingBox().inflate(extra);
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

    /** Linksklick mit großer Hitbox: trifft auch, wenn das Fadenkreuz knapp danebenliegt. */
    private static void bigHitboxClick(Minecraft mc) {
        if (!NaroState.bigHitbox) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) return;
        if (mc.hitResult instanceof EntityHitResult) return; // normaler Treffer klappt schon

        Entity target = findTarget(mc, NaroState.hitboxExtra());
        if (target == null || !target.isAttackable()) return;

        mc.gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
    }

    /** Spammt Angriffe: nur mit Streitkolben in der Hand und nur in der Luft. */
    private static void autoHit(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.screen != null) return;
        if (player.onGround()) return;
        if (!player.getMainHandItem().is(Items.MACE)) return;

        Entity target = null;
        if (mc.hitResult instanceof EntityHitResult hit) {
            target = hit.getEntity();
        }
        if (target == null) {
            target = findTarget(mc, NaroState.bigHitbox ? NaroState.hitboxExtra() : 0.0);
        }
        if (target == null || !target.isAttackable()) return;
        if (player.getAttackStrengthScale(0.0f) < 0.9f) return;

        mc.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND);
    }
}
