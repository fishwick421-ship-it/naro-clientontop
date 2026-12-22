package de.naro.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Obi Trap: baut einen Käfig aus Obsidian um den nächsten sichtbaren Gegner
 * (Spinnweben in seine Zelle, dann Ring unten, Ring oben, Dach).
 * Braucht Obsidian (und optional Spinnweben) in der Hotbar.
 */
public final class NaroTrap {
    private static final double SEARCH_RANGE = 6.0;
    private static final double PLACE_REACH = 4.5;
    private static final int MAX_TICKS = 120;
    private static final int BLOCKS_PER_TICK = 2;

    private static final List<BlockPos> plan = new ArrayList<>();
    private static BlockPos webPos = null;
    private static boolean active = false;
    private static int ticks = 0;
    private static int previousSlot = -1;

    /** Sucht den nächsten sichtbaren Gegner und plant den Käfig um seine aktuelle Position. */
    public static void start(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || active) return;

        Entity best = null;
        double bestDist = SEARCH_RANGE * SEARCH_RANGE;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(SEARCH_RANGE), NaroClient::isVisibleTarget)) {
            if (!(e instanceof LivingEntity)) continue;
            double d = p.distanceToSqr(e);
            if (d < bestDist) {
                best = e;
                bestDist = d;
            }
        }
        if (best == null) return;

        BlockPos base = best.blockPosition();
        plan.clear();
        webPos = base;

        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int dy = 0; dy <= 1; dy++) {          // Ring unten + Ring oben
            for (int[] s : sides) plan.add(base.offset(s[0], dy, s[1]));
        }
        for (int[] s : sides) plan.add(base.offset(s[0], 2, s[1])); // Dachring
        plan.add(base.offset(0, 2, 0));                              // Dach in der Mitte

        previousSlot = p.getInventory().getSelectedSlot();
        ticks = 0;
        active = true;
    }

    public static void tick(Minecraft mc) {
        if (!active) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || ++ticks > MAX_TICKS) {
            finish(mc);
            return;
        }

        int placed = 0;

        BlockState webState = mc.level.getBlockState(webPos);
        if (webState.canBeReplaced() && tryPlace(mc, webPos, Items.COBWEB)) placed++;

        boolean allDone = true;
        for (BlockPos pos : plan) {
            if (!mc.level.getBlockState(pos).canBeReplaced()) continue; // schon gesetzt
            allDone = false;
            if (placed >= BLOCKS_PER_TICK) break;
            if (tryPlace(mc, pos, Items.OBSIDIAN)) placed++;
        }

        if (allDone) finish(mc);
    }

    private static void finish(Minecraft mc) {
        active = false;
        LocalPlayer p = mc.player;
        if (p != null && previousSlot >= 0) {
            p.getInventory().setSelectedSlot(previousSlot);
        }
    }

    private static int findSlot(LocalPlayer p, Item item) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    /** Setzt einen Block an pos, indem an einer festen Nachbarfläche geklickt wird. */
    private static boolean tryPlace(Minecraft mc, BlockPos pos, Item item) {
        LocalPlayer p = mc.player;
        int slot = findSlot(p, item);
        if (slot < 0) return false;
        if (p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > PLACE_REACH * PLACE_REACH) return false;

        for (Direction dir : Direction.values()) {
            BlockPos n = pos.relative(dir);
            BlockState ns = mc.level.getBlockState(n);
            if (ns.isAir() || ns.canBeReplaced()) continue;
            Direction face = dir.getOpposite();
            if (!ns.isFaceSturdy(mc.level, n, face)) continue;

            Vec3 hit = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            p.getInventory().setSelectedSlot(slot);
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, n, false));
            p.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private NaroTrap() {}
}
