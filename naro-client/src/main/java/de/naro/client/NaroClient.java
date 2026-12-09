package de.naro.client;

import com.mojang.blaze3d.platform.InputConstants;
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
import net.minecraft.world.phys.EntityHitResult;

public class NaroClient implements ClientModInitializer {
    public static final String MOD_ID = "naroclient";

    private static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.open",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT,
                category));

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

    /** Spammt Angriffe: nur mit Streitkolben in der Hand, nur in der Luft, nur mit Gegner im Fadenkreuz. */
    private static void autoHit(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.screen != null) return;
        if (player.onGround()) return;
        if (!player.getMainHandItem().is(Items.MACE)) return;
        if (!(mc.hitResult instanceof EntityHitResult hit)) return;

        Entity target = hit.getEntity();
        if (!target.isAttackable()) return;
        if (player.getAttackStrengthScale(0.0f) < 1.0f) return;

        mc.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND);
    }
}
