package dev.jason.gboardpatches.extension.aistyles;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.jason.gboardpatches.extension.settings.GboardPatchesFeatureAvailability;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;

/** Settings page that lets the user add, edit and toggle custom AI writing styles. */
public final class GboardAiStylesSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private static final String TAG = "GboardPatches";
    private static final String VALUE_UNUSED = "__unused__";
    private static final String ACTION_TOGGLE = "toggle";
    private static final String ACTION_EDIT = "edit";
    private static final String ACTION_UP = "up";
    private static final String ACTION_DELETE = "delete";

    private static final String TITLE = "AI Styles · أساليب الكتابة";
    private static final String SUMMARY = "أضف أسلوب الكتابة اللي تبيه، واستخدمه من الكيبورد.";
    private static final String HEADER_SUMMARY =
            "كل أسلوب له اسم وتعليمات. الأساليب المفعّلة (أول 10) تطلع في الصف العلوي: "
                    + "حدد النص، حوّل للإنجليزي، واسحب صف q–p واختر الأسلوب.";

    public GboardAiStylesSettingsFeature(Context context) {
    }

    @Override
    public String getEntryTitle() {
        return TITLE;
    }

    @Override
    public String getEntrySummary() {
        return SUMMARY;
    }

    @Override
    public boolean isAvailable(Context context) {
        return GboardPatchesFeatureAvailability.hasFeature(
                context,
                GboardPatchesFeatureAvailability.FEATURE_TOP_ROW_SWIPE);
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        try {
            Context context = host.getContext();
            SharedPreferences preferences = GboardAiStylesSettings.preferences(context);
            boolean enabled = GboardAiStylesSettings.readEnabled(preferences);
            String apiKey = GboardAiStylesSettings.readApiKey(preferences);
            String model = GboardAiStylesSettings.readModel(preferences);
            List<GboardAiStylesSettings.Style> styles =
                    GboardAiStylesSettings.readStyles(preferences);
            int enabledCount = GboardAiStylesSettings.enabledStyles(styles).size();

            List<GboardPatchesSettingsContract.StatusBlock> status =
                    new ArrayList<GboardPatchesSettingsContract.StatusBlock>();
            if (enabled && apiKey.isEmpty()) {
                status.add(new GboardPatchesSettingsContract.StatusBlock(
                        "ناقص مفتاح Gemini API",
                        "سوّ مفتاح مجاني من aistudio.google.com وحطه في خانة المفتاح تحت.",
                        GboardPatchesSettingsContract.StatusTone.WARNING));
            }
            if (enabledCount > GboardAiStylesSettings.MAX_KEYBOARD_STYLES) {
                status.add(new GboardPatchesSettingsContract.StatusBlock(
                        "أكثر من 10 أساليب مفعّلة",
                        "الكيبورد يعرض أول 10 أساليب مفعّلة بس.",
                        GboardPatchesSettingsContract.StatusTone.WARNING));
            }

            List<GboardPatchesSettingsContract.Row> setupRows =
                    new ArrayList<GboardPatchesSettingsContract.Row>();
            setupRows.add(new GboardPatchesSettingsContract.ToggleRow(
                    "تفعيل أساليب الكتابة",
                    "تنبيه: يستبدل خانات Snippets & scripts بأساليبك.",
                    true,
                    enabled,
                    value -> {
                        GboardAiStylesSettings.writeEnabled(context, value);
                        GboardPatchesSettingsContract.refresh(host);
                    }));
            String googleStyle = GboardAiStylesSettings.readGoogleStyleName(preferences);
            setupRows.add(new GboardPatchesSettingsContract.ActionRow(
                    "أسلوب زر Describe your edit (سيرفر Google)",
                    googleStyle.isEmpty() ? "بدون" : googleStyle,
                    true,
                    () -> showGoogleStylePicker(host, styles, googleStyle)));
            setupRows.add(new GboardPatchesSettingsContract.ActionRow(
                    "مفتاح Gemini API",
                    apiKey.isEmpty() ? "غير محدد" : maskKey(apiKey),
                    true,
                    () -> GboardPatchesSettingsContract.showTextInputDialog(host,
                            "مفتاح Gemini API",
                            "AIza...",
                            apiKey,
                            value -> {
                                GboardAiStylesSettings.writeApiKey(context, value);
                                GboardPatchesSettingsContract.refresh(host);
                            })));
            setupRows.add(new GboardPatchesSettingsContract.ActionRow(
                    "الموديل",
                    model,
                    true,
                    () -> GboardPatchesSettingsContract.showTextInputDialog(host,
                            "الموديل",
                            GboardAiStylesSettings.DEFAULT_MODEL,
                            model,
                            value -> {
                                GboardAiStylesSettings.writeModel(context, value);
                                GboardPatchesSettingsContract.refresh(host);
                            })));

            List<GboardPatchesSettingsContract.Row> styleRows =
                    new ArrayList<GboardPatchesSettingsContract.Row>();
            for (int index = 0; index < styles.size(); index++) {
                final int position = index;
                GboardAiStylesSettings.Style style = styles.get(index);
                styleRows.add(new GboardPatchesSettingsContract.ActionRow(
                        (style.enabled ? "☑  " : "☐  ") + style.name,
                        style.prompt,
                        true,
                        () -> showStyleActions(host, position)));
            }
            styleRows.add(new GboardPatchesSettingsContract.ActionRow(
                    "＋  إضافة أسلوب",
                    "اكتب اسم الأسلوب والتعليمات اللي يمشي عليها الذكاء الاصطناعي",
                    true,
                    () -> showStyleEditor(host, -1, null)));

            List<GboardPatchesSettingsContract.Section> sections =
                    new ArrayList<GboardPatchesSettingsContract.Section>();
            sections.add(new GboardPatchesSettingsContract.Section("الإعداد", setupRows));
            sections.add(new GboardPatchesSettingsContract.Section(
                    "الأساليب (" + enabledCount + " مفعّل)", styleRows));

            return new GboardPatchesSettingsContract.Screen(
                    TITLE,
                    "AI",
                    TITLE,
                    HEADER_SUMMARY,
                    status,
                    sections,
                    GboardPatchesSettingsContract.RefreshPolicy.none(),
                    GboardPatchesSettingsContract.PanelStyle.FLAT);
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to render AI Styles settings screen", throwable);
            List<GboardPatchesSettingsContract.StatusBlock> status =
                    new ArrayList<GboardPatchesSettingsContract.StatusBlock>();
            status.add(new GboardPatchesSettingsContract.StatusBlock(
                    "صار خطأ",
                    "ما قدرنا نعرض الصفحة. سكّر الإعدادات وافتحها مرة ثانية.",
                    GboardPatchesSettingsContract.StatusTone.WARNING));
            return new GboardPatchesSettingsContract.Screen(TITLE, "AI", TITLE, SUMMARY,
                    status, Collections.emptyList());
        }
    }

    private void showGoogleStylePicker(GboardPatchesSettingsContract.FeatureHost host,
            List<GboardAiStylesSettings.Style> styles, String current) {
        String[] labels = new String[styles.size() + 1];
        String[] values = new String[styles.size() + 1];
        labels[0] = "بدون";
        values[0] = "";
        for (int index = 0; index < styles.size(); index++) {
            labels[index + 1] = styles.get(index).name;
            values[index + 1] = styles.get(index).name;
        }
        GboardPatchesSettingsContract.showChoiceDialog(host,
                "أسلوب زر Describe your edit",
                labels,
                values,
                current,
                VALUE_UNUSED,
                () -> {
                },
                value -> {
                    GboardAiStylesSettings.writeGoogleStyleName(host.getContext(), value);
                    GboardPatchesSettingsContract.refresh(host);
                });
    }

    private static String maskKey(String apiKey) {
        if (apiKey.length() <= 4) {
            return "••••";
        }
        return "••••••••" + apiKey.substring(apiKey.length() - 4);
    }

    private void showStyleActions(GboardPatchesSettingsContract.FeatureHost host, int position) {
        Context context = host.getContext();
        List<GboardAiStylesSettings.Style> styles = new ArrayList<GboardAiStylesSettings.Style>(
                GboardAiStylesSettings.readStyles(GboardAiStylesSettings.preferences(context)));
        if (position < 0 || position >= styles.size()) {
            return;
        }
        GboardAiStylesSettings.Style style = styles.get(position);
        String[] labels = new String[]{
                style.enabled ? "إيقاف" : "تفعيل",
                "تعديل",
                "نقل لفوق",
                "حذف"
        };
        String[] values = new String[]{ACTION_TOGGLE, ACTION_EDIT, ACTION_UP, ACTION_DELETE};
        GboardPatchesSettingsContract.showChoiceDialog(host,
                style.name,
                labels,
                values,
                null,
                VALUE_UNUSED,
                () -> {
                },
                value -> {
                    if (ACTION_EDIT.equals(value)) {
                        showStyleEditor(host, position, style);
                        return;
                    }
                    if (ACTION_TOGGLE.equals(value)) {
                        styles.set(position, style.withEnabled(!style.enabled));
                    } else if (ACTION_UP.equals(value)) {
                        if (position == 0) {
                            return;
                        }
                        Collections.swap(styles, position, position - 1);
                    } else if (ACTION_DELETE.equals(value)) {
                        styles.remove(position);
                    } else {
                        return;
                    }
                    GboardAiStylesSettings.writeStyles(context, styles);
                    GboardPatchesSettingsContract.refresh(host);
                });
    }

    private void showStyleEditor(GboardPatchesSettingsContract.FeatureHost host, int position,
            GboardAiStylesSettings.Style existing) {
        Context context = host.getContext();
        if (!(context instanceof Activity activity)) {
            return;
        }
        GboardPatchesSettingsContract.showManagedDialog(host, onDismiss -> {
            if (activity.isFinishing()) {
                return false;
            }
            try {
                int padding = dp(activity, 24);
                LinearLayout container = new LinearLayout(activity);
                container.setOrientation(LinearLayout.VERTICAL);
                container.setPadding(padding, dp(activity, 8), padding, 0);

                TextView nameLabel = new TextView(activity);
                nameLabel.setText("الاسم (يطلع في الكيبورد)");
                container.addView(nameLabel);

                EditText nameInput = new EditText(activity);
                nameInput.setInputType(InputType.TYPE_CLASS_TEXT);
                nameInput.setSingleLine(true);
                nameInput.setHint("مثلاً: كويتي");
                nameInput.setText(existing != null ? existing.name : "");
                container.addView(nameInput, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView promptLabel = new TextView(activity);
                promptLabel.setText("التعليمات (شلون يكتب)");
                promptLabel.setPadding(0, dp(activity, 12), 0, 0);
                container.addView(promptLabel);

                EditText promptInput = new EditText(activity);
                promptInput.setInputType(InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                promptInput.setSingleLine(false);
                promptInput.setMinLines(3);
                promptInput.setMaxLines(8);
                promptInput.setHint("مثلاً: أعد كتابة النص باللهجة الكويتية بأسلوب ودي ومختصر");
                promptInput.setText(existing != null ? existing.prompt : "");
                container.addView(promptInput, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                AlertDialog dialog = new AlertDialog.Builder(activity)
                        .setTitle(existing == null ? "أسلوب جديد" : "تعديل الأسلوب")
                        .setView(container)
                        .setPositiveButton("حفظ", null)
                        .setNegativeButton("إلغاء", null)
                        .create();
                dialog.setOnShowListener(ignored -> dialog
                        .getButton(AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener(view -> {
                            String name = nameInput.getText() == null
                                    ? "" : nameInput.getText().toString().trim();
                            String prompt = promptInput.getText() == null
                                    ? "" : promptInput.getText().toString().trim();
                            if (name.isEmpty()) {
                                nameInput.setError("اكتب اسم");
                                return;
                            }
                            if (prompt.isEmpty()) {
                                promptInput.setError("اكتب التعليمات");
                                return;
                            }
                            saveStyle(context, position, existing, name, prompt);
                            dialog.dismiss();
                            GboardPatchesSettingsContract.refresh(host);
                        }));
                dialog.setOnDismissListener(ignored -> onDismiss.run());
                dialog.show();
                return true;
            } catch (Throwable throwable) {
                Log.w(TAG, "Failed to show AI style editor", throwable);
                return false;
            }
        });
    }

    private static void saveStyle(Context context, int position,
            GboardAiStylesSettings.Style existing, String name, String prompt) {
        List<GboardAiStylesSettings.Style> styles = new ArrayList<GboardAiStylesSettings.Style>(
                GboardAiStylesSettings.readStyles(GboardAiStylesSettings.preferences(context)));
        boolean enabled = existing == null || existing.enabled;
        GboardAiStylesSettings.Style updated =
                new GboardAiStylesSettings.Style(name, prompt, enabled);
        if (position >= 0 && position < styles.size()) {
            styles.set(position, updated);
        } else {
            styles.add(updated);
        }
        GboardAiStylesSettings.writeStyles(context, styles);
    }

    private static int dp(Context context, int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }
}
