package dev.jason.gboardpatches.extension.aistyles;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.jason.gboardpatches.extension.toprowswipe.GboardTopRowSwipeSettings;

/**
 * Storage for user-defined AI writing styles. Enabled styles are published into the
 * Custom Top Row JavaScript slots so they can be triggered from the keyboard.
 */
public final class GboardAiStylesSettings {
    private static final String TAG = "GboardPatches";

    static final String PREF_FILE = "gboard_ai_styles_settings";
    static final String PREF_KEY_ENABLED = "pref_ai_styles_enabled";
    static final String PREF_KEY_API_KEY = "pref_ai_styles_api_key";
    static final String PREF_KEY_MODEL = "pref_ai_styles_model";
    static final String PREF_KEY_STYLES = "pref_ai_styles_list";
    static final String PREF_KEY_GOOGLE_STYLE = "pref_ai_styles_google_style";

    static final String DEFAULT_MODEL = "gemini-flash-latest";
    static final int MAX_KEYBOARD_STYLES = GboardTopRowSwipeSettings.SLOT_COUNT;
    static final int SLOT_TIMEOUT_MS = 25000;
    static final int REQUIRED_TIMEOUT_MAX_MS = 30000;

    private GboardAiStylesSettings() {
    }

    public static final class Style {
        public final String name;
        public final String prompt;
        public final boolean enabled;

        public Style(String name, String prompt, boolean enabled) {
            this.name = name != null ? name.trim() : "";
            this.prompt = prompt != null ? prompt.trim() : "";
            this.enabled = enabled;
        }

        Style withEnabled(boolean value) {
            return new Style(name, prompt, value);
        }
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    static boolean readEnabled(SharedPreferences preferences) {
        return preferences.getBoolean(PREF_KEY_ENABLED, false);
    }

    static String readApiKey(SharedPreferences preferences) {
        String value = preferences.getString(PREF_KEY_API_KEY, "");
        return value != null ? value.trim() : "";
    }

    static String readModel(SharedPreferences preferences) {
        String value = preferences.getString(PREF_KEY_MODEL, DEFAULT_MODEL);
        return value == null || value.trim().isEmpty() ? DEFAULT_MODEL : value.trim();
    }

    static String readGoogleStyleName(SharedPreferences preferences) {
        String value = preferences.getString(PREF_KEY_GOOGLE_STYLE, "");
        return value != null ? value : "";
    }

    static String readGoogleInstruction(SharedPreferences preferences) {
        return GboardAiStylesGoogleBridge.instructionFor(readStyles(preferences),
                readGoogleStyleName(preferences));
    }

    static void writeGoogleStyleName(Context context, String name) {
        preferences(context).edit()
                .putString(PREF_KEY_GOOGLE_STYLE, name != null ? name : "")
                .apply();
    }

    static List<Style> readStyles(SharedPreferences preferences) {
        String raw = preferences.getString(PREF_KEY_STYLES, null);
        if (raw == null) {
            return defaultStyles();
        }
        List<Style> styles = new ArrayList<Style>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.optJSONObject(index);
                if (object == null) {
                    continue;
                }
                Style style = new Style(object.optString("name", ""),
                        object.optString("prompt", ""),
                        object.optBoolean("enabled", true));
                if (!style.name.isEmpty() && !style.prompt.isEmpty()) {
                    styles.add(style);
                }
            }
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to parse AI styles, using defaults", throwable);
            return defaultStyles();
        }
        return styles;
    }

    static List<Style> defaultStyles() {
        List<Style> styles = new ArrayList<Style>();
        styles.add(new Style("كويتي",
                "أعد كتابة النص باللهجة الكويتية، بأسلوب ودي وطبيعي", true));
        styles.add(new Style("رسمي",
                "أعد كتابة النص بالعربية الفصحى بأسلوب رسمي ومهذب", true));
        styles.add(new Style("صحح",
                "صحح الأخطاء الإملائية والنحوية وعلامات الترقيم فقط، ولا تغير أي شيء آخر، "
                        + "وحافظ على نفس اللغة واللهجة", true));
        styles.add(new Style("اختصر",
                "اختصر النص لنصف طوله تقريباً مع الحفاظ على الأفكار المهمة ونفس اللغة", true));
        styles.add(new Style("EN", "Translate the text into natural, fluent English", true));
        return styles;
    }

    static void writeEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(PREF_KEY_ENABLED, enabled).apply();
        publish(context);
    }

    static void writeApiKey(Context context, String apiKey) {
        preferences(context).edit()
                .putString(PREF_KEY_API_KEY, apiKey != null ? apiKey.trim() : "")
                .apply();
        publish(context);
    }

    static void writeModel(Context context, String model) {
        String value = model == null || model.trim().isEmpty() ? DEFAULT_MODEL : model.trim();
        preferences(context).edit().putString(PREF_KEY_MODEL, value).apply();
        publish(context);
    }

    static void writeStyles(Context context, List<Style> styles) {
        JSONArray array = new JSONArray();
        try {
            for (Style style : styles) {
                JSONObject object = new JSONObject();
                object.put("name", style.name);
                object.put("prompt", style.prompt);
                object.put("enabled", style.enabled);
                array.put(object);
            }
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to encode AI styles", throwable);
            return;
        }
        preferences(context).edit().putString(PREF_KEY_STYLES, array.toString()).apply();
        publish(context);
    }

    static List<Style> enabledStyles(List<Style> styles) {
        List<Style> enabled = new ArrayList<Style>();
        for (Style style : styles) {
            if (style.enabled) {
                enabled.add(style);
            }
        }
        return Collections.unmodifiableList(enabled);
    }

    /** Writes the enabled styles into the Custom Top Row slots when the feature is on. */
    static void publish(Context context) {
        if (context == null) {
            return;
        }
        try {
            SharedPreferences preferences = preferences(context);
            if (!readEnabled(preferences)) {
                return;
            }
            List<Style> keyboardStyles = enabledStyles(readStyles(preferences));

            GboardTopRowSwipeSettings.writeEnabled(context, true);
            GboardTopRowSwipeSettings.writeEnglishQwertyEnabled(context, true);

            GboardTopRowSwipeSettings.JavaScriptRuntimeLimits limits =
                    GboardTopRowSwipeSettings.readJavaScriptRuntimeLimits(context);
            if (limits.timeoutMaxMs < REQUIRED_TIMEOUT_MAX_MS) {
                GboardTopRowSwipeSettings.writeJavaScriptRuntimeLimits(context,
                        new GboardTopRowSwipeSettings.JavaScriptRuntimeLimits(
                                limits.responseBodyLimitBytes,
                                REQUIRED_TIMEOUT_MAX_MS,
                                limits.memoryLimitBytes,
                                limits.maxStackBytes));
            }

            GboardTopRowSwipeSettings.writeGlobalJavaScript(context,
                    buildGlobalJavaScript(readApiKey(preferences), readModel(preferences)));

            List<GboardTopRowSwipeSettings.SlotText> slots =
                    new ArrayList<GboardTopRowSwipeSettings.SlotText>();
            for (int index = 0; index < GboardTopRowSwipeSettings.SLOT_COUNT; index++) {
                if (index < keyboardStyles.size()) {
                    Style style = keyboardStyles.get(index);
                    slots.add(new GboardTopRowSwipeSettings.SlotText(
                            style.name,
                            style.name,
                            true,
                            buildSlotScript(style.prompt),
                            SLOT_TIMEOUT_MS));
                } else {
                    slots.add(GboardTopRowSwipeSettings.defaultSlot(index));
                }
            }
            GboardTopRowSwipeSettings.writeSlots(context, slots);
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to publish AI styles to the top row", throwable);
        }
    }

    static String buildSlotScript(String prompt) {
        return "return aiStyle(" + jsString(prompt) + ", input);";
    }

    static String buildGlobalJavaScript(String apiKey, String model) {
        return "// Generated by AI Styles. Edit styles from: AI & Voice > AI Styles\n"
                + "const AI_STYLES_KEY = " + jsString(apiKey) + ";\n"
                + "const AI_STYLES_MODEL = " + jsString(model) + ";\n"
                + "function aiStyle(style, text) {\n"
                + "  if (!text || !text.trim()) return \"\";\n"
                + "  if (!AI_STYLES_KEY) throw new Error(\"AI Styles: missing Gemini API key\");\n"
                + "  const res = JSON.parse(httpRequest({\n"
                + "    method: \"POST\",\n"
                + "    url: \"https://generativelanguage.googleapis.com/v1beta/models/\""
                + " + AI_STYLES_MODEL + \":generateContent\",\n"
                + "    headers: { \"Content-Type\": \"application/json\","
                + " \"x-goog-api-key\": AI_STYLES_KEY },\n"
                + "    body: JSON.stringify({\n"
                + "      system_instruction: { parts: [{ text: style +\n"
                + "        \"\\nReturn ONLY the rewritten text, no quotes, no explanations.\" }] },\n"
                + "      contents: [{ role: \"user\", parts: [{ text: text }] }]\n"
                + "    })\n"
                + "  }));\n"
                + "  const parts = res.candidates && res.candidates[0]"
                + " && res.candidates[0].content && res.candidates[0].content.parts;\n"
                + "  return parts ? parts.map(p => p.text || \"\").join(\"\").trim() : text;\n"
                + "}\n";
    }

    static String jsString(String value) {
        String source = value != null ? value : "";
        StringBuilder builder = new StringBuilder(source.length() + 2);
        builder.append('"');
        for (int index = 0; index < source.length(); index++) {
            char c = source.charAt(index);
            switch (c) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                default:
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        builder.append(String.format("\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
            }
        }
        builder.append('"');
        return builder.toString();
    }
}
