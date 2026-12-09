package de.naro.client;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Schaltet die separate StunSlam-Mod (falls installiert) per Reflection an/aus. */
public final class StunSlamBridge {
    private static Field enabledField;
    private static boolean resolved = false;

    private static void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> core = Class.forName("com.essentia.stunslam.StunSlamCore");
            Field f = core.getDeclaredField("enabled");
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class) {
                f.setAccessible(true);
                enabledField = f;
            }
        } catch (Throwable ignored) {
            enabledField = null;
        }
    }

    public static boolean isAvailable() {
        resolve();
        return enabledField != null;
    }

    public static boolean isEnabled() {
        resolve();
        try {
            return enabledField != null && enabledField.getBoolean(null);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void toggle() {
        resolve();
        try {
            if (enabledField != null) {
                enabledField.setBoolean(null, !enabledField.getBoolean(null));
            }
        } catch (Throwable ignored) {
        }
    }

    private StunSlamBridge() {}
}
