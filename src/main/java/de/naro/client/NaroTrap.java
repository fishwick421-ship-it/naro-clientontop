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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Obi Trap: Käfig aus Obsidian (+ Spinnweben in der Zelle) um den nächsten sichtbaren Gegner.
 * Vorschau wird gezeichnet, solange Obsidian in der Hand liegt. Rechtsklick auf die Vorschau
 * (oder Taste R) baut ALLES auf einmal im selben Tick.
 */
public final class NaroTrap {
    private static final double SEARCH_RANGE = 8.0;
    private static final double PLACE_REACH = 4.5;
    private static final double CLICK_RANGE = 6.0;

    private static final List<BlockPos> plan = new ArrayList<>();
    private static BlockPos webPos = null;
    private static Entity target = null;
    private static boolean preview = false;

    /** Plant den Käfig um den nächsten sichtbaren Gegner. */
    private static boolean computePlan(Minecraft mc) {
        plan.clear();
        webPos = null;
        target = null;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return false;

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
        if (best == null) return false;

        BlockPos base = best.blockPosition();
        target = best;
        webPos = base;
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int dy = 0; dy <= 1; dy++) {
            for (int[] s : sides) plan.add(base.offset(s[0], dy, s[1]));      // Ring unten + oben
        }
        for (int[] s : sides) plan.add(base.offset(s[0], 2, s[1]));          // Dachring
        plan.add(base.offset(0, 2, 0));                                       // Dach Mitte
        return true;
    }

    /** Jeden Tick: Vorschau aktualisieren (nur mit Obsidian in der Hand und Obi Trap AN). */
    public static void refresh(Minecraft mc) {
        preview = false;
        LocalPlayer p = mc.player;
        if (!NaroState.obiTrap || p == null || mc.level == null) {
            plan.clear();
            webPos = null;
            target = null;
            return;
        }
        if (!p.getMainHandItem().is(Items.OBSIDIAN)) {
            plan.clear();
            webPos = null;
            target = null;
            return;
        }
        preview = computePlan(mc);
    }

    public static boolean hasPreview() {
        return preview;
    }

    /** Noch nicht gesetzte Obsidian-Positionen der Vorschau. */
    public static List<BlockPos> pendingBlocks(Minecraft mc) {
        List<BlockPos> out = new ArrayList<>();
        if (!preview || mc.level == null) return out;
        for (BlockPos pos : plan) {
            if (mc.level.getBlockState(pos).canBeReplaced()) out.add(pos);
        }
        return out;
    }

    public static BlockPos pendingWeb(Minecraft mc) {
        if (!preview || webPos == null || mc.level == null) return null;
        return mc.level.getBlockState(webPos).canBeReplaced() ? webPos : null;
    }

    /** Zeigt das Fadenkreuz auf einen Vorschau-Block oder auf den Gegner? */
    public static boolean crosshairOnPreview(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || !preview) return false;
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getViewVector(1.0f).scale(CLICK_RANGE));

        for (BlockPos pos : pendingBlocks(mc)) {
            if (new AABB(pos).clip(eye, end).isPresent()) return true;
        }
        BlockPos w = pendingWeb(mc);
        if (w != null && new AABB(w).clip(eye, end).isPresent()) return true;
        return target != null && target.getBoundingBox().inflate(0.3).clip(eye, end).isPresent();
    }

    /** Baut den kompletten Käfig sofort (alles im selben Tick). */
    public static void buildNow(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) return;
        if (!computePlan(mc)) return;

        int startSlot = p.getInventory().getSelectedSlot();
        boolean progress = true;
        int pass = 0;
        while (progress && pass++ < 10) {
            progress = false;
            if (webPos != null && mc.level.getBlockState(webPos).canBeReplaced()
                    && tryPlace(mc, webPos, Items.COBWEB)) {
                progress = true;
            }
            for (BlockPos pos : plan) {
                if (!mc.level.getBlockState(pos).canBeReplaced()) continue;
                if (tryPlace(mc, pos, Items.OBSIDIAN)) progress = true;
            }
        }
        p.getInventory().setSelectedSlot(startSlot);
    }

    private static int findSlot(LocalPlayer p, Item item) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    /** Setzt einen Block an pos durch Klick auf eine feste Nachbarfläche. */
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
            if (!mc.level.getBlockState(pos).canBeReplaced()) return true; // Client hat den Block gesetzt
        }
        return false;
    }

    private NaroTrap() {}
}
