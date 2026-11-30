package dev.jason.gboardpatches.extension.aistyles;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * "Describe your edit" one-tap action: rewrites the selected text (or the whole field)
 * with the chosen AI style through Gemini and puts the result straight into the editor.
 */
public final class GboardAiStylesGeminiAction {
    private static final String TAG = "GboardPatches";
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private GboardAiStylesGeminiAction() {
    }

    /** Returns true when the tap was handled here (Gboard's own request must be skipped). */
    public static boolean run(Context keyboardContext) {
        try {
            InputMethodService service = unwrap(keyboardContext);
            Context appContext = service != null ? service.getApplicationContext() : null;
            if (service == null || appContext == null) {
                return false;
            }
            SharedPreferences preferences = GboardAiStylesSettings.preferences(appContext);
            String instruction = GboardAiStylesSettings.readGoogleInstruction(preferences);
            if (instruction == null) {
                return false;
            }
            String apiKey = GboardAiStylesSettings.readApiKey(preferences);
            if (apiKey.isEmpty()) {
                Log.w(TAG, "[ai-styles] gemini: missing api key");
                toast(appContext, "AI Styles: حط مفتاح Gemini في صفحة AI Styles");
                return true;
            }
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) {
                return false;
            }

            ExtractedText extracted = connection.getExtractedText(new ExtractedTextRequest(), 0);
            if (extracted == null || extracted.text == null || extracted.text.length() == 0) {
                toast(appContext, "AI Styles: ما في نص");
                return true;
            }
            String fullText = extracted.text.toString();
            int selStart = Math.min(extracted.selectionStart, extracted.selectionEnd);
            int selEnd = Math.max(extracted.selectionStart, extracted.selectionEnd);
            final int rangeStart;
            final int rangeEnd;
            String text;
            if (selStart >= 0 && selEnd > selStart && selEnd <= fullText.length()) {
                text = fullText.substring(selStart, selEnd);
                rangeStart = extracted.startOffset + selStart;
                rangeEnd = extracted.startOffset + selEnd;
            } else {
                text = fullText;
                rangeStart = extracted.startOffset;
                rangeEnd = extracted.startOffset + fullText.length();
            }
            Log.w(TAG, "[ai-styles] gemini start: chars=" + text.length()
                    + " range=" + rangeStart + "-" + rangeEnd);
            if (text.trim().isEmpty()) {
                return true;
            }
            if (!RUNNING.compareAndSet(false, true)) {
                return true;
            }
            String model = GboardAiStylesSettings.readModel(preferences);
            toast(appContext, "AI Styles: جاري الكتابة…");
            final String input = text;
            new Thread(() -> {
                try {
                    String result = callGemini(apiKey, model, instruction, input);
                    Log.w(TAG, "[ai-styles] gemini result chars="
                            + (result == null ? -1 : result.length()));
                    writeResult(service, appContext, result, rangeStart, rangeEnd);
                } catch (Throwable throwable) {
                    Log.w(TAG, "[ai-styles] Gemini request failed", throwable);
                    RUNNING.set(false);
                    toast(appContext, "AI Styles: خطأ — " + throwable.getMessage());
                }
            }, "ai-styles-gemini").start();
            return true;
        } catch (Throwable throwable) {
            Log.w(TAG, "[ai-styles] Describe your edit action failed", throwable);
            RUNNING.set(false);
            return false;
        }
    }

    private static void writeResult(InputMethodService service, Context appContext,
            String result, int rangeStart, int rangeEnd) {
        try {
            InputConnection current = service.getCurrentInputConnection();
            if (current == null) {
                Log.w(TAG, "[ai-styles] no input connection for result");
                toast(appContext, "AI Styles: الخانة تسكرت");
            } else if (result == null || result.isEmpty()) {
                toast(appContext, "AI Styles: ما رجع نص");
            } else {
                current.beginBatchEdit();
                boolean selected = current.setSelection(rangeStart, rangeEnd);
                boolean committed = current.commitText(result, 1);
                current.endBatchEdit();
                Log.w(TAG, "[ai-styles] replaced: select=" + selected + " commit=" + committed);
                MAIN.post(() -> {
                    try {
                        service.requestHideSelf(0);
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            service.requestShowSelf(0);
                        }
                    } catch (Throwable ignored) {
                        // Best effort: refresh the keyboard so the editor shows the new text.
                    }
                });
            }
        } catch (Throwable throwable) {
            Log.w(TAG, "[ai-styles] failed to write result", throwable);
        } finally {
            RUNNING.set(false);
        }
    }

    private static String callGemini(String apiKey, String model, String instruction, String text)
            throws Exception {
        JSONObject body = new JSONObject();
        body.put("system_instruction", new JSONObject().put("parts", new JSONArray().put(
                new JSONObject().put("text", instruction
                        + "\nReturn ONLY the rewritten text, no quotes, no explanations."))));
        body.put("contents", new JSONArray().put(new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)))));

        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("x-goog-api-key", apiKey);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300
                ? connection.getInputStream() : connection.getErrorStream();
        String response = read(stream);
        if (status < 200 || status >= 300) {
            throw new IllegalStateException("HTTP " + status + " " + shortError(response));
        }
        JSONObject json = new JSONObject(response);
        JSONArray candidates = json.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            return null;
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        JSONArray parts = content != null ? content.optJSONArray("parts") : null;
        if (parts == null) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < parts.length(); index++) {
            builder.append(parts.getJSONObject(index).optString("text", ""));
        }
        return builder.toString().trim();
    }

    private static String shortError(String response) {
        try {
            return new JSONObject(response).getJSONObject("error").optString("message", "");
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String read(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            return out.toString("UTF-8");
        }
    }

    private static void toast(Context context, String message) {
        MAIN.post(() -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show());
    }

    private static InputMethodService unwrap(Context context) {
        Context current = context;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (current instanceof InputMethodService service) {
                return service;
            }
            if (!(current instanceof ContextWrapper wrapper)) {
                return null;
            }
            Context base = wrapper.getBaseContext();
            if (base == current) {
                return null;
            }
            current = base;
        }
        return null;
    }
}
