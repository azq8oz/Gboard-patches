package dev.jason.gboardpatches.extension.aistyles;

import android.content.Context;
import android.util.Log;

import java.util.List;

/**
 * Called from patched Gboard bytecode when the "Describe your edit" chip is tapped.
 * Returns the instruction of the style the user picked for Google's writing tools server,
 * or null to keep Gboard's stock behaviour.
 */
public final class GboardAiStylesGoogleBridge {
    private static final String TAG = "GboardPatches";

    private GboardAiStylesGoogleBridge() {
    }

    public static String activeInstruction() {
        try {
            Context context = applicationContext();
            if (context == null) {
                return null;
            }
            String instruction = GboardAiStylesSettings.readGoogleInstruction(
                    GboardAiStylesSettings.preferences(context));
            Log.i(TAG, "[ai-styles] Describe your edit instruction: "
                    + (instruction == null ? "<none>" : instruction));
            return instruction;
        } catch (Throwable throwable) {
            Log.w(TAG, "[ai-styles] Failed to read Google style", throwable);
            return null;
        }
    }

    private static Context applicationContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object application = activityThread.getMethod("currentApplication").invoke(null);
            return application instanceof Context context ? context : null;
        } catch (Throwable throwable) {
            return null;
        }
    }

    static String instructionFor(List<GboardAiStylesSettings.Style> styles, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        for (GboardAiStylesSettings.Style style : styles) {
            if (name.equals(style.name)) {
                return style.prompt;
            }
        }
        return null;
    }
}
