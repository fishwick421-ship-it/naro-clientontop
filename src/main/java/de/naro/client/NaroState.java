package de.naro.client;

/** Gemeinsamer Zustand der Panel-Schalter. */
public final class NaroState {
    public static boolean autoHit = false;
    public static boolean bigHitbox = false;

    /** Wählbare Hitbox-Vergrößerung (in Blöcken pro Seite). */
    public static final float[] HITBOX_STEPS = {0.25f, 0.5f, 1.0f, 1.5f};
    public static int hitboxStep = 1;

    public static float hitboxExtra() {
        return HITBOX_STEPS[hitboxStep];
    }

    public static void cycleHitboxStep() {
        hitboxStep = (hitboxStep + 1) % HITBOX_STEPS.length;
    }

    private NaroState() {}
}
