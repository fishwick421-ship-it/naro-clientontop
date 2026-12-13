package de.naro.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Auto-Triple-Tap per Tastendruck (Standard: R): Schwertschlag -> Obsidian -> Kristall -> poppen ->
 * Schlag auf den Gegner in der Luft -> Obsidian -> 2 Kristalle -> poppen. Alles in unter einer Sekunde.
 * Voraussetzung: Schwert, Obsidian und End-Kristalle in der Hotbar, ein Gegner (Spieler) in der Naehe.
 */
public final class TripleTap {
    private static KeyMapping key;

    private static int step = -1; // -1 = aus
    private static int wait = 0;
    private static int timeout = 0;
    private static Entity enemy;
    private static BlockPos p1;
    private static BlockPos p2;

    private TripleTap() {}

    public static void register(KeyMapping.Category category) {
        key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.naroclient.combo",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_R,
                category));
    }

    public static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.level == null || mc.screen != null) {
            step = -1;
            return;
        }
        while (key.consumeClick()) {
            if (step < 0) start(mc, p);
        }
        if (step < 0) return;
        if (wait > 0) {
            wait--;
            return;
        }
        run(mc, p);
    }

    private static void start(Minecraft mc, LocalPlayer p) {
        if (slotOf(p, Items.OBSIDIAN) < 0 || slotOf(p, Items.END_CRYSTAL) < 0) return;

        // naechster gegnerischer Spieler in 8 Bloecken
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(8.0), ent -> ent instanceof Player && NaroClient.isValidTarget(ent))) {
            double d = e.distanceToSqr(p);
            if (d < bestD) {
                best = e;
                bestD = d;
            }
        }
        if (best == null) return;

        BlockPos a = findSpot(mc, p, best, null);
        if (a == null) return;
        BlockPos b = findSpot(mc, p, best, a);
        if (b == null) b = a;

        enemy = best;
        p1 = a;
        p2 = b;
        timeout = 0;
        wait = 0;
        step = 0;
    }

    private static void run(Minecraft mc, LocalPlayer p) {
        switch (step) {
            case 0 -> { // 1. Schwertschlag: Gegner fliegt hoch
                hitEnemy(mc, p);
                step = 1;
            }
            case 1 -> { // Obsidian 1
                select(p, Items.OBSIDIAN);
                placeBlock(mc, p, p1);
                step = 2;
            }
            case 2 -> { // Kristall auf Obsidian 1
                select(p, Items.END_CRYSTAL);
                placeOn(mc, p, p1);
                step = 3;
                wait = 1;
            }
            case 3 -> { // Kristall poppen
                if (!hitCrystals(mc, p) && ++timeout < 6) return; // Kristall noch nicht da: kurz warten
                timeout = 0;
                step = 4;
            }
            case 4 -> { // 2. Schlag auf den Gegner in der Luft
                hitEnemy(mc, p);
                step = 5;
            }
            case 5 -> { // Obsidian 2
                select(p, Items.OBSIDIAN);
                placeBlock(mc, p, p2);
                step = 6;
            }
            case 6 -> { // Kristall 1 (wieder auf Obsidian 1)
                select(p, Items.END_CRYSTAL);
                placeOn(mc, p, p1);
                step = 7;
            }
            case 7 -> { // Kristall 2 (auf Obsidian 2)
                placeOn(mc, p, p2);
                step = 8;
                wait = 1;
            }
            default -> { // beide Kristalle poppen
                if (!hitCrystals(mc, p) && ++timeout < 6) return;
                step = -1;
            }
        }
    }

    /** Schwert aus der Hotbar nehmen und den Gegner schlagen (wenn er in Reichweite ist). */
    private static void hitEnemy(Minecraft mc, LocalPlayer p) {
        Item[] swords = {Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD,
                Items.STONE_SWORD, Items.GOLDEN_SWORD, Items.WOODEN_SWORD};
        for (Item s : swords) {
            if (slotOf(p, s) >= 0) {
                select(p, s);
                break;
            }
        }
        if (!enemy.isAlive()) return;
        if (!NaroClient.canHit(p.getEyePosition(), enemy, NaroClient.currentExtra())) return;
        mc.gameMode.attack(p, enemy);
        p.swing(InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------- Helfer

    private static int slotOf(LocalPlayer p, Item item) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private static void select(LocalPlayer p, Item item) {
        int slot = slotOf(p, item);
        if (slot >= 0) p.getInventory().setSelectedSlot(slot);
    }

    /** Obsidian auf pos setzen: auf die Oberseite des Blocks darunter klicken. */
    private static void placeBlock(Minecraft mc, LocalPlayer p, BlockPos pos) {
        BlockPos below = pos.below();
        Vec3 hit = Vec3.atCenterOf(below).add(0.0, 0.5, 0.0);
        mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, below, false));
        p.swing(InteractionHand.MAIN_HAND);
    }

    /** Kristall auf den Block pos setzen: auf dessen Oberseite klicken. */
    private static void placeOn(Minecraft mc, LocalPlayer p, BlockPos pos) {
        Vec3 hit = Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0);
        mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, pos, false));
        p.swing(InteractionHand.MAIN_HAND);
    }

    /** Schlaegt alle Kristalle um den Gegner. true, wenn mindestens einer da war. */
    private static boolean hitCrystals(Minecraft mc, LocalPlayer p) {
        AABB area = enemy.getBoundingBox().inflate(4.0);
        List<EndCrystal> list = mc.level.getEntitiesOfClass(EndCrystal.class, area);
        if (list.isEmpty()) return false;
        for (EndCrystal c : list) {
            mc.gameMode.attack(p, c);
        }
        p.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    /** Freies Feld neben den Fuessen des Gegners: Luft, fester Boden, 2 Luft darueber, in Reichweite. */
    private static BlockPos findSpot(Minecraft mc, LocalPlayer p, Entity target, BlockPos avoid) {
        BlockPos base = target.blockPosition();
        Vec3 eye = p.getEyePosition();
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int score = Math.abs(dx) + Math.abs(dz);
                if (score == 0) continue;
                BlockPos pos = base.offset(dx, 0, dz);
                if (pos.equals(avoid)) continue;
                if (!mc.level.getBlockState(pos).isAir()) continue;
                if (mc.level.getBlockState(pos.below()).isAir()) continue;
                if (!mc.level.getBlockState(pos.above()).isAir()) continue;
                if (!mc.level.getBlockState(pos.above(2)).isAir()) continue;
                if (eye.distanceTo(Vec3.atCenterOf(pos)) > 4.5) continue;
                if (score < bestScore) {
                    best = pos;
                    bestScore = score;
                }
            }
        }
        return best;
    }
}
