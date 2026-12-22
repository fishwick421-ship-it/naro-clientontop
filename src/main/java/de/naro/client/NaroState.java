package de.naro.client;

/** Gemeinsamer Zustand der Panel-Schalter. */
public final class NaroState {
    public static boolean autoHit = false;
    public static boolean bigHitbox = false;
    public static boolean obiTrap = false;

    /** Halbe Kantenlänge des starren Hitbox-Würfels in Blöcken (Würfel = 2x so breit, hoch, tief). */
    public static final float[] HITBOX_STEPS = {1.0f, 1.5f, 2.0f, 3.0f};
    public static int hitboxStep = 2;

    /** Halbe Würfelkante. */
    public static float hitboxHalf() {
        return HITBOX_STEPS[hitboxStep];
    }

    /** Alter Name, damit ältere Dateien weiter kompilieren. */
    public static float hitboxExtra() {
        return hitboxHalf();
    }

    public static void cycleHitboxStep() {
        hitboxStep = (hitboxStep + 1) % HITBOX_STEPS.length;
    }

    private NaroState() {}
}
