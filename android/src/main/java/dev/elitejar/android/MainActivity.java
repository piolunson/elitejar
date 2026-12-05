package dev.elitejar.android;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Html;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.EnumLayer;
import dev.elitejar.core.FileNames;
import dev.elitejar.core.HelpText;
import dev.elitejar.core.JunkLayer;
import dev.elitejar.core.KeyMode;
import dev.elitejar.core.MathLayer;
import dev.elitejar.core.MemberLayer;
import dev.elitejar.core.ModProfile;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;
import dev.elitejar.core.TinyMappings;
import dev.elitejar.core.StringLayer;

public final class MainActivity extends Activity {

    /** bg, surface, field, stroke, text, muted, accent, accent ink. */
    private static final int[][] PALETTES = {
            {0xFF0B0D12, 0xFF141A24, 0xFF1B2331, 0xFF273143, 0xFFE9EDF5, 0xFF8B95A9,
                    0xFF2DD4BF, 0xFF062420},
            {0xFF071A2B, 0xFF0E2740, 0xFF123253, 0xFF1E4468, 0xFFE6F1FB, 0xFF8FA9C2,
                    0xFF38BDF8, 0xFF03202F},
            {0xFF0C1A12, 0xFF14261A, 0xFF1B3324, 0xFF2A4633, 0xFFE8F3EA, 0xFF93AE9B,
                    0xFF4ADE80, 0xFF052310},
            {0xFF1B1512, 0xFF28201A, 0xFF342A22, 0xFF463A30, 0xFFF7EFE6, 0xFFC0AB98,
                    0xFFF59E0B, 0xFF2A1B02},
            {0xFF101114, 0xFF1A1C21, 0xFF23262D, 0xFF33373F, 0xFFEDEFF2, 0xFF9CA3AF,
                    0xFFE5E7EB, 0xFF111318},
    };

    private static final String[] PALETTE_NAMES = {"Midnight", "Ocean", "Forest", "Sand", "Mono"};

    private static final int[] ACCENTS = {
            0xFF2DD4BF, 0xFF38BDF8, 0xFFA78BFA, 0xFFF472B6,
            0xFFF59E0B, 0xFF4ADE80, 0xFFF87171, 0xFFE5E7EB,
    };

    private static final String[] FONT_NAMES = {"Default", "Sans serif", "Serif", "Monospace"};

    private static final int REQUEST_INPUT = 1;
    private static final int REQUEST_OUTPUT_DIR = 2;
    private static final int REQUEST_SAVE_JAR = 3;
    private static final int REQUEST_SAVE_MAPPING = 4;
    private static final int REQUEST_YARN = 5;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    // theme
    private int palette;
    private int accent;
    private int fontChoice;
    private int fontPercent = 100;
    private float fontScale = 1f;
    private int bg;
    private int surface;
    private int fieldBg;
    private int stroke;
    private int textColor;
    private int mutedColor;
    private int accentInk;

    private int tab;
    private FrameLayout host;
    private final List<ScrollView> tabViews = new ArrayList<>();
    private final List<TextView> tabButtons = new ArrayList<>();
    private LinearLayout bottomBarView;

    private TextView inputTitle;
    private TextView inputHint;
    private TextView folderValue;
    private TextView folderPath;
    private TextView status;
    private TextView log;
    private TextView resultMessage;
    private LinearLayout resultCard;
    private LinearLayout advancedPanel;
    private TextView advancedToggle;
    private ProgressBar progress;
    private SharedPreferences prefs;
    private String savedJarName;
    private EditText fileName;
    private EditText seed;
    private EditText stringGroup;
    private EditText mathPinCode;
    private EditText keep;
    private EditText rename;
    private EditText keepMembers;
    private TextView yarnValue;
    private CheckBox autodetect;
    private CheckBox dryRun;
    private CheckBox mathPinBox;
    private Button obfuscate;
    private final List<RadioButton> layerRadios = new ArrayList<>();
    private final List<RadioButton> stringRadios = new ArrayList<>();
    private final List<RadioButton> keyRadios = new ArrayList<>();
    private final List<RadioButton> mathRadios = new ArrayList<>();
    private final List<RadioButton> junkRadios = new ArrayList<>();
    private final List<RadioButton> methodRadios = new ArrayList<>();
    private final List<RadioButton> fieldRadios = new ArrayList<>();
    private final List<RadioButton> enumRadios = new ArrayList<>();
    private final List<RadioButton> paletteRadios = new ArrayList<>();
    private final List<RadioButton> fontRadios = new ArrayList<>();
    private final List<RadioButton> helpRadios = new ArrayList<>();
    private ScrollView logsView;
    private TextView fontPercentLabel;

    private File inputJar;
    private File yarnFile;
    private Uri outputTree;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("elitejar", MODE_PRIVATE);
        loadTheme();
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setBackgroundColor(bg);

        String savedLog = prefs.getString("log", "");
        setContentView(buildUi());
        restorePrefs();
        if (!savedLog.isEmpty() && log != null) {
            log.setText(savedLog);
        }
        selectTab(0);
        setBusy(false);
    }

    @Override
    protected void onPause() {
        if (log != null && prefs != null) {
            prefs.edit().putString("log", log.getText().toString()).apply();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void loadTheme() {
        palette = Math.max(0, Math.min(PALETTES.length - 1, prefs.getInt("theme.palette", 0)));
        int[] colors = PALETTES[palette];
        bg = colors[0];
        surface = colors[1];
        fieldBg = colors[2];
        stroke = colors[3];
        textColor = colors[4];
        mutedColor = colors[5];
        accent = prefs.getInt("theme.accent", colors[6]);
        accentInk = colors[7];
        fontChoice = Math.max(0, Math.min(FONT_NAMES.length - 1, prefs.getInt("theme.font", 0)));
        fontPercent = Math.max(85, Math.min(135, prefs.getInt("theme.scale", 100)));
        fontScale = fontPercent / 100f;
    }

    private void saveTheme() {
        prefs.edit()
                .putInt("theme.palette", palette)
                .putInt("theme.accent", accent)
                .putInt("theme.font", fontChoice)
                .putInt("theme.scale", fontPercent)
                .apply();
    }

    private String fontFamilyName() {
        return switch (fontChoice) {
            case 1 -> "sans-serif";
            case 2 -> "serif";
            case 3 -> "monospace";
            default -> null;
        };
    }

    private Typeface typeface(int style) {
        return Typeface.create(fontFamilyName(), style);
    }

    // ------------------------------------------------------------------ shell

    private LinearLayout buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        root.addView(headerBlock());
        root.addView(tabBar());

        host = new FrameLayout(this);
        tabViews.clear();
        tabViews.add(scroll(mainContent()));
        tabViews.add(scroll(logsContent()));
        tabViews.add(scroll(themesContent()));
        tabViews.add(scroll(helpContent()));
        logsView = tabViews.get(1);
        for (ScrollView view : tabViews) {
            view.setVisibility(View.GONE);
            host.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        root.addView(host, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bottomBarView = bottomBar();
        root.addView(bottomBarView);
        return root;
    }

    private LinearLayout headerBlock() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        int left = dp(18);
        header.setPadding(left, dp(22), left, dp(10));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("\u03B5lit\u03B5j\u03B1r", 30f, textColor);
        title.setTypeface(typeface(Typeface.BOLD));
        row.addView(title);
        TextView version = text(BuildConfig.VERSION_NAME, 12f, mutedColor);
        version.setPadding(dp(10), dp(10), 0, 0);
        row.addView(version);
        header.addView(row);

        TextView tagline = text("Class + string obfuscator for Fabric mods", 13f, mutedColor);
        tagline.setPadding(0, dp(2), 0, 0);
        header.addView(tagline);
        return header;
    }

    private LinearLayout tabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(8), 0, dp(8), 0);
        tabButtons.clear();
        String[] names = {"Main", "Logs", "Themes", "Help"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView label = text(names[i], 14f, mutedColor);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(12), 0, dp(12));
            label.setTypeface(typeface(Typeface.NORMAL));
            label.setOnClickListener(v -> selectTab(index));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tabButtons.add(label);
            bar.addView(label, params);
        }

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(bar);
        View divider = new View(this);
        divider.setBackgroundColor(stroke);
        wrapper.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return wrapper;
    }

    private ScrollView scroll(LinearLayout content) {
        ScrollView view = new ScrollView(this);
        view.setFillViewport(true);
        view.setBackgroundColor(bg);
        view.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    private void selectTab(int index) {
        tab = Math.max(0, Math.min(tabViews.size() - 1, index));
        for (int i = 0; i < tabViews.size(); i++) {
            tabViews.get(i).setVisibility(i == tab ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < tabButtons.size(); i++) {
            boolean selected = i == tab;
            tabButtons.get(i).setTextColor(selected ? accent : mutedColor);
            tabButtons.get(i).setTypeface(typeface(selected ? Typeface.BOLD : Typeface.NORMAL));
        }
        if (bottomBarView != null) {
            bottomBarView.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        }
        if (tab == 1 && logsView != null) {
            logsView.post(() -> logsView.fullScroll(View.FOCUS_DOWN));
        }
        prefs.edit().putInt("tab", tab).apply();
    }

    // ------------------------------------------------------------------- main

    private LinearLayout mainContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        content.setPadding(padding, dp(14), padding, dp(24));

        content.addView(inputCard());
        content.addView(outputCard(), spaced(dp(14)));
        content.addView(optionsCard(), spaced(dp(14)));
        content.addView(resultCard(), spaced(dp(14)));
        return content;
    }

    private LinearLayout inputCard() {
        LinearLayout card = card();
        card.addView(section("1 \u00B7 INPUT"));

        LinearLayout picker = new LinearLayout(this);
        picker.setOrientation(LinearLayout.VERTICAL);
        picker.setBackground(rounded(fieldBg, 14, stroke));
        int p = dp(14);
        picker.setPadding(p, p, p, p);
        picker.setClickable(true);
        picker.setFocusable(true);
        picker.setOnClickListener(v -> pickInput());

        inputTitle = text("Choose mod jar", 16f, textColor);
        inputTitle.setTypeface(typeface(Typeface.BOLD));
        picker.addView(inputTitle);

        inputHint = text("Opens your file browser \u00B7 .jar files", 12f, mutedColor);
        inputHint.setPadding(0, dp(4), 0, 0);
        picker.addView(inputHint);

        card.addView(picker, spaced(dp(10)));
        return card;
    }

    private LinearLayout outputCard() {
        LinearLayout card = card();
        card.addView(section("2 \u00B7 OUTPUT"));

        card.addView(fieldLabel("File name"));
        fileName = input("mod-obf.jar", InputType.TYPE_CLASS_TEXT, 0);
        card.addView(fileName, spaced(dp(6)));

        card.addView(fieldLabel("Folder"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        folderValue = text("Ask on save (file picker)", 13f, mutedColor);
        folderValue.setPadding(0, 0, dp(10), 0);
        row.addView(folderValue, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button change = button("Change", false);
        change.setTextSize(13f * fontScale);
        change.setMinWidth(dp(96));
        change.setOnClickListener(v -> pickOutputFolder());
        row.addView(change);

        card.addView(row, spaced(dp(6)));

        folderPath = text("", 11f, mutedColor);
        folderPath.setPadding(dp(2), dp(2), 0, 0);
        folderPath.setVisibility(View.GONE);
        card.addView(folderPath);
        return card;
    }

    private LinearLayout optionsCard() {
        LinearLayout card = card();
        card.addView(section("3 \u00B7 CLASS ENCRYPTION"));

        RadioGroup layers = new RadioGroup(this);
        layers.setOrientation(RadioGroup.VERTICAL);
        layerRadios.clear();
        layerRadios.add(radio(layers, "Off - keep the original packages\n"
                + "only the class names change"));
        layerRadios.add(radio(layers, "Layer 1 - quick\n"
                + "short names + SHA-256 package paths"));
        layerRadios.add(radio(layers, "Layer 2 - strongest\n"
                + "class name = SHA-256 of its bytes"));
        layerRadios.get(1).setChecked(true);
        card.addView(layers, spaced(dp(2)));

        card.addView(section("4 \u00B7 STRING ENCRYPTION"), spaced(dp(16)));

        RadioGroup strings = new RadioGroup(this);
        strings.setOrientation(RadioGroup.VERTICAL);
        stringRadios.clear();
        stringRadios.add(radio(strings, "Off - leave every string readable"));
        stringRadios.add(radio(strings, "Light - one key per payload, Base64"));
        stringRadios.add(radio(strings, "Strong - the key follows the character index"));
        stringRadios.add(radio(strings, "Insane - two key stages, reversed payload"));
        stringRadios.get(2).setChecked(true);
        card.addView(strings, spaced(dp(2)));

        card.addView(fieldLabel("Key mode"));
        RadioGroup keys = new RadioGroup(this);
        keys.setOrientation(RadioGroup.VERTICAL);
        keyRadios.clear();
        for (KeyMode mode : KeyMode.values()) {
            keyRadios.add(radio(keys, mode.label() + " - " + mode.hint()));
        }
        keyRadios.get(1).setChecked(true);
        card.addView(keys);

        LinearLayout groupRow = new LinearLayout(this);
        groupRow.setOrientation(LinearLayout.HORIZONTAL);
        groupRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView groupLabel = text("Files per decryptor", 14f, textColor);
        groupRow.addView(groupLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stringGroup = input("8", InputType.TYPE_CLASS_NUMBER, 0);
        groupRow.addView(stringGroup, new LinearLayout.LayoutParams(dp(90),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(groupRow, spaced(dp(10)));
        TextView groupHint = text("Each group gets its own decryptor in its own hashed package.",
                11f, mutedColor);
        groupHint.setPadding(0, dp(4), 0, 0);
        card.addView(groupHint);

        card.addView(section("5 \u00B7 MATH ENCRYPTION"), spaced(dp(16)));

        RadioGroup math = new RadioGroup(this);
        math.setOrientation(RadioGroup.VERTICAL);
        mathRadios.clear();
        mathRadios.add(radio(math, "Off - leave every number readable"));
        mathRadios.add(radio(math, "Light - two-operand expressions, e.g. a ^ b"));
        mathRadios.add(radio(math, "Strong - three-operand expressions, e.g. a * b + c"));
        mathRadios.add(radio(math, "Insane - nested four-operand expressions"));
        mathRadios.get(2).setChecked(true);
        card.addView(math, spaced(dp(2)));

        TextView mathHint = text("int and long constants become equivalent arithmetic; "
                + "float and double stay as they are.", 11f, mutedColor);
        mathHint.setPadding(0, dp(4), 0, 0);
        card.addView(mathHint);

        LinearLayout pinRow = new LinearLayout(this);
        pinRow.setOrientation(LinearLayout.HORIZONTAL);
        pinRow.setGravity(Gravity.CENTER_VERTICAL);
        mathPinBox = check("PIN code");
        mathPinCode = input("code", InputType.TYPE_CLASS_TEXT, 0);
        mathPinCode.setEnabled(false);
        mathPinBox.setOnCheckedChangeListener((button, checked) ->
                mathPinCode.setEnabled(checked));
        pinRow.addView(mathPinBox);
        LinearLayout.LayoutParams pinParams =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pinParams.leftMargin = dp(10);
        pinRow.addView(mathPinCode, pinParams);
        card.addView(pinRow, spaced(dp(8)));
        TextView mathPinHint = text("Optional: operands are derived from the code plus the "
                + "number, file and project size.", 11f, mutedColor);
        mathPinHint.setPadding(0, dp(4), 0, 0);
        card.addView(mathPinHint);

        card.addView(section("6 \u00B7 JUNK CODE"), spaced(dp(16)));

        RadioGroup junk = new RadioGroup(this);
        junk.setOrientation(RadioGroup.VERTICAL);
        junkRadios.clear();
        junkRadios.add(radio(junk, "Off - no junk code"));
        junkRadios.add(radio(junk, "Light - one junk block per method"));
        junkRadios.add(radio(junk, "Strong - two junk blocks per method"));
        junkRadios.add(radio(junk, "Insane - four junk blocks per method"));
        junkRadios.get(2).setChecked(true);
        card.addView(junk, spaced(dp(2)));

        TextView junkHint = text("Dead arithmetic at the start of every method; it never "
                + "branches, allocates or touches a local.", 11f, mutedColor);
        junkHint.setPadding(0, dp(4), 0, 0);
        card.addView(junkHint);

        card.addView(section("7 \u00B7 METHOD NAMES"), spaced(dp(16)));

        RadioGroup methodNames = new RadioGroup(this);
        methodNames.setOrientation(RadioGroup.VERTICAL);
        methodRadios.clear();
        methodRadios.add(radio(methodNames, "Off - method names stay readable"));
        methodRadios.add(radio(methodNames, "Safe - private methods only"));
        methodRadios.add(radio(methodNames, "Full - every method whose hierarchy is known"));
        methodRadios.get(0).setChecked(true);
        card.addView(methodNames, spaced(dp(2)));
        TextView methodHint = text("Overrides move together with their whole group; mixin and "
                + "entrypoint methods keep their names.", 11f, mutedColor);
        methodHint.setPadding(0, dp(4), 0, 0);
        card.addView(methodHint);

        card.addView(section("8 \u00B7 FIELD NAMES"), spaced(dp(16)));

        RadioGroup fieldNames = new RadioGroup(this);
        fieldNames.setOrientation(RadioGroup.VERTICAL);
        fieldRadios.clear();
        fieldRadios.add(radio(fieldNames, "Off - field names stay readable"));
        fieldRadios.add(radio(fieldNames, "Safe - private fields only"));
        fieldRadios.add(radio(fieldNames, "Full - every field of a renamed class"));
        fieldRadios.get(0).setChecked(true);
        card.addView(fieldNames, spaced(dp(2)));
        TextView fieldHint = text("serialVersionUID and access widener fields keep their "
                + "names; use the enum stage for constants.", 11f, mutedColor);
        fieldHint.setPadding(0, dp(4), 0, 0);
        card.addView(fieldHint);

        card.addView(section("9 \u00B7 ENUM CONSTANTS"), spaced(dp(16)));

        RadioGroup enumConstants = new RadioGroup(this);
        enumConstants.setOrientation(RadioGroup.VERTICAL);
        enumRadios.clear();
        enumRadios.add(radio(enumConstants, "Off - enum constant names stay readable"));
        enumRadios.add(radio(enumConstants, "Safe - constants of renamed enums only"));
        enumRadios.add(radio(enumConstants, "Full - constants of every enum in the jar"));
        enumRadios.get(0).setChecked(true);
        card.addView(enumConstants, spaced(dp(2)));
        TextView enumHint = text("Constant fields get opaque names; name(), valueOf() and "
                + "ordinal() keep working.", 11f, mutedColor);
        enumHint.setPadding(0, dp(4), 0, 0);
        card.addView(enumHint);

        advancedToggle = text("\u25B8 Advanced options", 13f, accent);
        advancedToggle.setPadding(0, dp(16), 0, dp(4));
        advancedToggle.setClickable(true);
        advancedToggle.setOnClickListener(v -> toggleAdvanced());
        card.addView(advancedToggle);

        advancedPanel = new LinearLayout(this);
        advancedPanel.setOrientation(LinearLayout.VERTICAL);
        advancedPanel.setVisibility(View.GONE);

        LinearLayout seedRow = new LinearLayout(this);
        seedRow.setOrientation(LinearLayout.HORIZONTAL);
        seedRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView seedLabel = text("Seed", 14f, textColor);
        seedRow.addView(seedLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        seed = input("0", InputType.TYPE_CLASS_NUMBER, 0);
        seedRow.addView(seed, new LinearLayout.LayoutParams(dp(120),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        advancedPanel.addView(seedRow, spaced(dp(6)));

        autodetect = check("Autodetect keep rules from mod metadata");
        autodetect.setChecked(true);
        advancedPanel.addView(autodetect, spaced(dp(8)));

        dryRun = check("Dry run (write nothing)");
        advancedPanel.addView(dryRun, spaced(dp(2)));

        advancedPanel.addView(fieldLabel("Keep - one glob or class name per line"));
        keep = input("com.example.api.*", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 3);
        advancedPanel.addView(keep, spaced(dp(6)));

        advancedPanel.addView(fieldLabel("Rename - one glob per line"));
        rename = input("com.example.internal.*", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 2);
        advancedPanel.addView(rename, spaced(dp(6)));

        advancedPanel.addView(fieldLabel("Keep members - owner#name, one per line"));
        keepMembers = input("com.example.Mod#setup", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 2);
        advancedPanel.addView(keepMembers, spaced(dp(6)));

        advancedPanel.addView(fieldLabel("Yarn mappings - a Yarn -v2 jar or mappings.tiny"));
        yarnValue = text("No mappings", 13f, mutedColor);
        yarnValue.setTextIsSelectable(true);
        advancedPanel.addView(yarnValue, spaced(dp(2)));
        Button pickYarn = button("Pick Yarn mappings", false);
        pickYarn.setTextSize(13f * fontScale);
        pickYarn.setOnClickListener(v -> pickYarn());
        advancedPanel.addView(pickYarn, spaced(dp(6)));

        card.addView(advancedPanel);
        return card;
    }

    private void toggleAdvanced() {
        boolean show = advancedPanel.getVisibility() != View.VISIBLE;
        advancedPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        advancedToggle.setText(show ? "\u25BE Advanced options" : "\u25B8 Advanced options");
    }

    private LinearLayout resultCard() {
        resultCard = card();
        resultCard.setVisibility(View.GONE);
        resultCard.addView(section("RESULT"));

        resultMessage = text("", 13f, textColor);
        resultMessage.setTextIsSelectable(true);
        resultCard.addView(resultMessage, spaced(dp(6)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        Button share = button("Share jar", false);
        share.setTextSize(13f * fontScale);
        share.setOnClickListener(v -> shareJar());
        actions.addView(share, weighted(dp(8)));

        Button copy = button("Copy mapping", false);
        copy.setTextSize(13f * fontScale);
        copy.setOnClickListener(v -> copyMapping());
        actions.addView(copy, weighted(0));

        resultCard.addView(actions, spaced(dp(10)));
        return resultCard;
    }

    // ------------------------------------------------------------------- logs

    private LinearLayout logsContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        content.setPadding(padding, dp(14), padding, dp(24));

        LinearLayout card = card();
        card.addView(section("LOG"));

        log = text("", 11f, mutedColor);
        log.setTypeface(Typeface.create("monospace", Typeface.NORMAL));
        log.setTextIsSelectable(true);
        log.setLineSpacing(dp(2), 1f);
        card.addView(log, spaced(dp(8)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Button copy = button("Copy log", false);
        copy.setTextSize(13f * fontScale);
        copy.setOnClickListener(v -> {
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("elitejar log", log.getText()));
            Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
        });
        actions.addView(copy, weighted(dp(8)));

        Button clear = button("Clear", false);
        clear.setTextSize(13f * fontScale);
        clear.setOnClickListener(v -> log.setText(""));
        actions.addView(clear, weighted(0));
        card.addView(actions, spaced(dp(10)));

        content.addView(card);
        return content;
    }

    // ----------------------------------------------------------------- themes

    private LinearLayout themesContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        content.setPadding(padding, dp(14), padding, dp(24));

        LinearLayout paletteCard = card();
        paletteCard.addView(section("PALETTE"));
        RadioGroup palettes = new RadioGroup(this);
        palettes.setOrientation(RadioGroup.VERTICAL);
        paletteRadios.clear();
        for (String name : PALETTE_NAMES) {
            paletteRadios.add(radio(palettes, name));
        }
        if (palette >= 0 && palette < paletteRadios.size()) {
            paletteRadios.get(palette).setChecked(true);
        }
        palettes.setOnCheckedChangeListener((group, checkedId) -> {
            int index = indexOf(paletteRadios, checkedId);
            if (index < 0 || index == palette) {
                return;
            }
            palette = index;
            accent = PALETTES[index][6];
            saveTheme();
            rebuild();
        });
        paletteCard.addView(palettes);
        content.addView(paletteCard);

        LinearLayout accentCard = card();
        accentCard.addView(section("ACCENT COLOUR"));
        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int color : ACCENTS) {
            Button swatch = new Button(this);
            swatch.setBackground(rounded(color, 20, 0));
            swatch.setStateListAnimator(null);
            swatch.setText(color == accent ? "\u2713" : "");
            swatch.setTextColor(contrast(color));
            swatch.setTextSize(15f);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, dp(40), 1f);
            params.rightMargin = dp(6);
            swatch.setOnClickListener(v -> {
                accent = color;
                saveTheme();
                rebuild();
            });
            swatchRow.addView(swatch, params);
        }
        accentCard.addView(swatchRow, spaced(dp(12)));
        content.addView(accentCard, spaced(dp(14)));

        LinearLayout fontCard = card();
        fontCard.addView(section("FONT"));
        RadioGroup fonts = new RadioGroup(this);
        fonts.setOrientation(RadioGroup.VERTICAL);
        fontRadios.clear();
        for (String name : FONT_NAMES) {
            fontRadios.add(radio(fonts, name));
        }
        if (fontChoice >= 0 && fontChoice < fontRadios.size()) {
            fontRadios.get(fontChoice).setChecked(true);
        }
        fonts.setOnCheckedChangeListener((group, checkedId) -> {
            int index = indexOf(fontRadios, checkedId);
            if (index < 0 || index == fontChoice) {
                return;
            }
            fontChoice = index;
            saveTheme();
            rebuild();
        });
        fontCard.addView(fonts);

        fontPercentLabel = text("Text size " + fontPercent + "%", 13f, textColor);
        fontPercentLabel.setPadding(0, dp(14), 0, dp(6));
        fontCard.addView(fontPercentLabel);

        SeekBar size = new SeekBar(this);
        size.setMax(50);
        size.setProgress(fontPercent - 85);
        size.getProgressDrawable().setColorFilter(accent, PorterDuff.Mode.SRC_IN);
        size.getThumb().setColorFilter(accent, PorterDuff.Mode.SRC_IN);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                fontPercent = 85 + value;
                if (fontPercentLabel != null) {
                    fontPercentLabel.setText("Text size " + fontPercent + "%");
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                saveTheme();
                rebuild();
            }
        });
        fontCard.addView(size);
        content.addView(fontCard, spaced(dp(14)));

        TextView note = text("Changes are applied immediately and remembered.", 11f, mutedColor);
        note.setPadding(dp(2), dp(14), 0, 0);
        content.addView(note);
        return content;
    }

    private int indexOf(List<RadioButton> radios, int checkedId) {
        for (int i = 0; i < radios.size(); i++) {
            if (radios.get(i).getId() == checkedId) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------- help

    private LinearLayout helpContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        content.setPadding(padding, dp(14), padding, dp(24));

        LinearLayout card = card();
        card.addView(section("HELP"));

        RadioGroup languages = new RadioGroup(this);
        languages.setOrientation(RadioGroup.HORIZONTAL);
        helpRadios.clear();
        for (String language : HelpText.LANGUAGES) {
            RadioButton button = radio(languages, language);
            helpRadios.add(button);
        }
        int language = Math.max(0, Math.min(HelpText.LANGUAGES.size() - 1,
                prefs.getInt("help.language", 0)));
        helpRadios.get(language).setChecked(true);
        card.addView(languages, spaced(dp(4)));

        TextView page = text("", 13f, textColor);
        page.setLineSpacing(dp(3), 1f);
        page.setText(Html.fromHtml(HelpText.html(HelpText.languageId(language)),
                Html.FROM_HTML_MODE_COMPACT));
        languages.setOnCheckedChangeListener((group, checkedId) -> {
            int index = indexOf(helpRadios, checkedId);
            if (index < 0) {
                return;
            }
            prefs.edit().putInt("help.language", index).apply();
            page.setText(Html.fromHtml(HelpText.html(HelpText.languageId(index)),
                    Html.FROM_HTML_MODE_COMPACT));
        });
        card.addView(page, spaced(dp(10)));

        content.addView(card);
        return content;
    }

    // --------------------------------------------------------------- rebuild

    private void rebuild() {
        State state = capture();
        setContentView(buildUi());
        restore(state);
        selectTab(state.tab);
        setBusy(busy);
    }

    private State capture() {
        State state = new State();
        state.tab = tab;
        state.inputTitle = inputTitle == null ? "Choose mod jar" : inputTitle.getText().toString();
        state.inputHint = inputHint == null ? "" : inputHint.getText().toString();
        state.fileName = fileName == null ? "mod-obf.jar" : fileName.getText().toString();
        state.seed = seed == null ? "0" : seed.getText().toString();
        state.group = stringGroup == null ? "8" : stringGroup.getText().toString();
        state.keep = keep == null ? "" : keep.getText().toString();
        state.rename = rename == null ? "" : rename.getText().toString();
        state.autodetect = autodetect == null || autodetect.isChecked();
        state.dryRun = dryRun != null && dryRun.isChecked();
        state.layer = selectedLayerIndex();
        state.strings = selectedStringsIndex();
        state.key = selectedKeyIndex();
        state.math = selectedMathIndex();
        state.mathPin = mathPinBox != null && mathPinBox.isChecked();
        state.mathPinCode = mathPinCode == null ? "" : mathPinCode.getText().toString();
        state.junk = selectedJunkIndex();
        state.methods = selectedMethodsIndex();
        state.fields = selectedFieldsIndex();
        state.enums = selectedEnumsIndex();
        state.keepMembers = keepMembers == null ? "" : keepMembers.getText().toString();
        state.yarnPicked = yarnFile != null;
        state.yarn = yarnValue == null ? "" : yarnValue.getText().toString();
        state.status = status == null ? "Pick a mod jar to start" : status.getText().toString();
        state.log = log == null ? "" : log.getText().toString();
        state.result = resultMessage == null ? "" : resultMessage.getText().toString();
        state.resultVisible = resultCard != null && resultCard.getVisibility() == View.VISIBLE;
        state.advanced = advancedPanel != null && advancedPanel.getVisibility() == View.VISIBLE;
        return state;
    }

    private void restore(State state) {
        inputTitle.setText(state.inputTitle);
        inputHint.setText(state.inputHint);
        fileName.setText(state.fileName);
        seed.setText(state.seed);
        stringGroup.setText(state.group);
        keep.setText(state.keep);
        rename.setText(state.rename);
        autodetect.setChecked(state.autodetect);
        dryRun.setChecked(state.dryRun);
        if (state.layer >= 0 && state.layer < layerRadios.size()) {
            layerRadios.get(state.layer).setChecked(true);
        }
        if (state.strings >= 0 && state.strings < stringRadios.size()) {
            stringRadios.get(state.strings).setChecked(true);
        }
        if (state.key >= 0 && state.key < keyRadios.size()) {
            keyRadios.get(state.key).setChecked(true);
        }
        if (state.math >= 0 && state.math < mathRadios.size()) {
            mathRadios.get(state.math).setChecked(true);
        }
        if (state.junk >= 0 && state.junk < junkRadios.size()) {
            junkRadios.get(state.junk).setChecked(true);
        }
        if (state.methods >= 0 && state.methods < methodRadios.size()) {
            methodRadios.get(state.methods).setChecked(true);
        }
        if (state.fields >= 0 && state.fields < fieldRadios.size()) {
            fieldRadios.get(state.fields).setChecked(true);
        }
        if (state.enums >= 0 && state.enums < enumRadios.size()) {
            enumRadios.get(state.enums).setChecked(true);
        }
        if (keepMembers != null) {
            keepMembers.setText(state.keepMembers);
        }
        if (yarnValue != null) {
            File cachedYarn = new File(getCacheDir(), "yarn.mappings");
            yarnFile = state.yarnPicked && cachedYarn.isFile() ? cachedYarn : null;
            yarnValue.setText(yarnFile == null || state.yarn.isEmpty()
                    ? "No mappings" : state.yarn);
            yarnValue.setTextColor(yarnFile == null ? mutedColor : textColor);
        }
        if (mathPinBox != null) {
            mathPinBox.setChecked(state.mathPin);
        }
        if (mathPinCode != null) {
            mathPinCode.setText(state.mathPinCode);
            mathPinCode.setEnabled(state.mathPin);
        }
        status.setText(state.status);
        log.setText(state.log);
        resultMessage.setText(state.result);
        resultCard.setVisibility(state.resultVisible ? View.VISIBLE : View.GONE);
        advancedPanel.setVisibility(state.advanced ? View.VISIBLE : View.GONE);
        advancedToggle.setText(state.advanced
                ? "\u25BE Advanced options" : "\u25B8 Advanced options");
        restoreFolderLabel();
    }

    private static final class State {
        int tab;
        String inputTitle;
        String inputHint;
        String fileName;
        String seed;
        String group;
        String keep;
        String rename;
        boolean autodetect;
        boolean dryRun;
        int layer;
        int strings;
        int key;
        int math;
        boolean mathPin;
        String mathPinCode;
        int junk;
        int methods;
        int fields;
        int enums;
        String keepMembers;
        boolean yarnPicked;
        String yarn;
        String status;
        String log;
        String result;
        boolean resultVisible;
        boolean advanced;
    }

    // -------------------------------------------------------------- prefs

    private void restorePrefs() {
        seed.setText(prefs.getString("seed", "0"));
        fileName.setText(prefs.getString("fileName", "mod-obf.jar"));
        stringGroup.setText(prefs.getString("stringGroup", "8"));

        int layer = prefs.getInt("layer", 1);
        if (layer >= 0 && layer < layerRadios.size()) {
            layerRadios.get(layer).setChecked(true);
        }
        int strings = prefs.getInt("strings", StringLayer.STRONG.id());
        if (strings >= 0 && strings < stringRadios.size()) {
            stringRadios.get(strings).setChecked(true);
        }
        int key = prefs.getInt("stringKey", KeyMode.SEPARATE.ordinal());
        if (key >= 0 && key < keyRadios.size()) {
            keyRadios.get(key).setChecked(true);
        }
        int math = prefs.getInt("math", MathLayer.STRONG.id());
        if (math >= 0 && math < mathRadios.size()) {
            mathRadios.get(math).setChecked(true);
        }
        mathPinBox.setChecked(prefs.getBoolean("mathPin", false));
        mathPinCode.setText(prefs.getString("mathPinCode", ""));
        mathPinCode.setEnabled(mathPinBox.isChecked());
        int junk = prefs.getInt("junk", JunkLayer.STRONG.id());
        if (junk >= 0 && junk < junkRadios.size()) {
            junkRadios.get(junk).setChecked(true);
        }
        int methods = prefs.getInt("methods", MemberLayer.OFF.id());
        if (methods >= 0 && methods < methodRadios.size()) {
            methodRadios.get(methods).setChecked(true);
        }
        int fields = prefs.getInt("fields", MemberLayer.OFF.id());
        if (fields >= 0 && fields < fieldRadios.size()) {
            fieldRadios.get(fields).setChecked(true);
        }
        int enums = prefs.getInt("enums", EnumLayer.OFF.id());
        if (enums >= 0 && enums < enumRadios.size()) {
            enumRadios.get(enums).setChecked(true);
        }

        String tree = prefs.getString("outputTree", null);
        if (tree != null) {
            Uri uri = Uri.parse(tree);
            for (android.content.UriPermission permission
                    : getContentResolver().getPersistedUriPermissions()) {
                if (permission.isWritePermission() && permission.getUri().equals(uri)) {
                    outputTree = uri;
                    break;
                }
            }
        }
        restoreFolderLabel();
    }

    private void restoreFolderLabel() {
        if (outputTree != null) {
            folderValue.setText(treeLabel(outputTree));
            folderValue.setTextColor(textColor);
            showFolderPath(outputTree);
        }
    }

    private void savePrefs() {
        prefs.edit()
                .putString("seed", seed.getText().toString())
                .putString("fileName", fileName.getText().toString())
                .putString("stringGroup", stringGroup.getText().toString())
                .putInt("layer", selectedLayerIndex())
                .putInt("strings", selectedStringsIndex())
                .putInt("stringKey", selectedKeyIndex())
                .putInt("math", selectedMathIndex())
                .putBoolean("mathPin", mathPinBox.isChecked())
                .putString("mathPinCode", mathPinCode.getText().toString())
                .putInt("junk", selectedJunkIndex())
                .putInt("methods", selectedMethodsIndex())
                .putInt("fields", selectedFieldsIndex())
                .putInt("enums", selectedEnumsIndex())
                .apply();
    }

    private void showResult(String message) {
        resultMessage.setText(message);
        resultCard.setVisibility(View.VISIBLE);
    }

    private void hideResult() {
        if (resultCard != null) {
            resultCard.setVisibility(View.GONE);
        }
    }

    private void shareJar() {
        File jar = new File(getCacheDir(), "out.jar");
        if (!jar.exists()) {
            appendLog("no jar to share yet");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Sharing needs Android 10 or newer", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = savedJarName == null ? "mod-obf.jar" : savedJarName;
        worker.execute(() -> {
            try {
                Uri uri = publishToDownloads(jar, name);
                ui.post(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("application/java-archive");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "Share jar"));
                });
            } catch (Exception e) {
                ui.post(() -> appendLog("share failed: " + e.getMessage()));
            }
        });
    }

    private Uri publishToDownloads(File source, String name) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, "application/java-archive");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("cannot create a Downloads entry");
        }
        try (InputStream in = new FileInputStream(source);
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                throw new IOException("cannot open " + uri);
            }
            copyStream(in, out);
        }
        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        getContentResolver().update(uri, values, null, null);
        return uri;
    }

    private void copyMapping() {
        try {
            String mapping = new String(java.nio.file.Files.readAllBytes(
                    new File(getCacheDir(), "out.mapping.txt").toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("elitejar mapping", mapping));
            Toast.makeText(this, "Mapping copied", Toast.LENGTH_SHORT).show();
            appendLog("mapping copied to the clipboard");
        } catch (Exception e) {
            appendLog("copy failed: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- picking

    private void pickInput() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/java-archive",
                "application/x-java-archive",
                "application/zip",
                "application/octet-stream"});
        try {
            startActivityForResult(intent, REQUEST_INPUT);
        } catch (Exception e) {
            appendLog("no file browser available: " + e.getMessage());
        }
    }

    private void pickYarn() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/java-archive",
                "application/x-java-archive",
                "application/zip",
                "application/octet-stream",
                "text/plain"});
        try {
            startActivityForResult(intent, REQUEST_YARN);
        } catch (Exception e) {
            appendLog("no file browser available: " + e.getMessage());
        }
    }

    private void handleYarn(Uri uri) {
        String name = displayName(uri);
        worker.execute(() -> {
            try {
                File target = new File(getCacheDir(), "yarn.mappings");
                copy(uri, target);
                TinyMappings mappings = TinyMappings.load(target.toPath());
                ui.post(() -> {
                    yarnFile = target;
                    yarnValue.setText(name + " \u00B7 " + mappings.classCount() + " classes");
                    yarnValue.setTextColor(textColor);
                    appendLog("yarn: " + name + " \u00B7 " + mappings.classCount()
                            + " classes, " + mappings.methodCount() + " methods, "
                            + mappings.fieldCount() + " fields");
                });
            } catch (Exception e) {
                ui.post(() -> appendLog("yarn: " + e.getMessage()));
            }
        });
    }

    private void pickOutputFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_OUTPUT_DIR);
        } catch (Exception e) {
            appendLog("no folder picker available: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_INPUT) {
            handleInput(uri);
        } else if (requestCode == REQUEST_YARN) {
            handleYarn(uri);
        } else if (requestCode == REQUEST_OUTPUT_DIR) {
            handleOutputFolder(uri);
        } else if (requestCode == REQUEST_SAVE_JAR) {
            saveTo(uri, new File(getCacheDir(), "out.jar"), true);
        } else if (requestCode == REQUEST_SAVE_MAPPING) {
            saveTo(uri, new File(getCacheDir(), "out.mapping.txt"), false);
        }
    }

    private void handleOutputFolder(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
            // some providers grant access without persistence
        }
        outputTree = uri;
        String label = treeLabel(uri);
        folderValue.setText(label);
        folderValue.setTextColor(textColor);
        showFolderPath(uri);
        prefs.edit().putString("outputTree", uri.toString()).apply();
        appendLog("output folder: " + label + " (" + treePath(uri) + ")");
    }

    private void handleInput(Uri uri) {
        String name = displayName(uri);
        hideResult();
        inputTitle.setText(name);
        inputHint.setText("Reading jar\u2026");
        fileName.setText(suggestName(name));
        setBusy(true);
        status.setText("Reading jar\u2026");

        worker.execute(() -> {
            try {
                File target = new File(getCacheDir(), "input.jar");
                copy(uri, target);
                ModProfile.Profile profile = ModProfile.scan(target.toPath());

                ui.post(() -> {
                    inputJar = target;
                    inputTitle.setText(name);
                    inputHint.setText(describe(profile));
                    appendLog("loaded " + name);
                    appendLog(describe(profile).replace('\n', ' '));
                    for (String warning : profile.warnings()) {
                        appendLog("warning: " + warning);
                    }
                    status.setText("Ready - " + profile.classCount() + " classes");
                    setBusy(false);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    inputJar = null;
                    inputHint.setText("Could not read this file - try another jar");
                    status.setText("Not loaded");
                    appendLog("error: " + e.getMessage());
                    setBusy(false);
                });
            }
        });
    }

    private String describe(ModProfile.Profile profile) {
        StringBuilder text = new StringBuilder(profile.loader());
        String label = profile.modName().isBlank() ? profile.modId() : profile.modName();
        if (!label.isBlank()) {
            text.append(" \u00B7 ").append(label);
        }
        if (!profile.version().isBlank()) {
            text.append(' ').append(profile.version());
        }
        text.append('\n').append(profile.classCount()).append(" classes");
        if (!profile.kept().isEmpty()) {
            text.append(" \u00B7 ").append(profile.kept().size()).append(" kept automatically");
        }
        if (profile.entrypointCount() > 0) {
            text.append(" \u00B7 ").append(profile.entrypointCount()).append(" entrypoints");
        }
        if (profile.mixinCount() > 0) {
            text.append(" \u00B7 ").append(profile.mixinCount()).append(" mixin configs");
        }
        if (!profile.accessWidener().isBlank()) {
            text.append(" \u00B7 access widener");
        }
        if (!profile.isMod()) {
            text.append("\nNo fabric.mod.json - plain jar, classes renamed without metadata rules");
        }
        return text.toString();
    }

    // ------------------------------------------------------------- obfuscating

    private void runObfuscation() {
        if (inputJar == null || busy) {
            return;
        }

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = inputJar.toPath();
        options.output = new File(getCacheDir(), "out.jar").toPath();
        options.mappingFile = new File(getCacheDir(), "out.mapping.txt").toPath();
        options.autodetect = autodetect.isChecked();
        options.layer = selectedLayer();
        options.strings = selectedStrings();
        options.stringKey = selectedKeyMode();
        options.stringGroupSize = groupSize();
        options.math = selectedMath();
        options.mathPin = selectedMathPin();
        options.junk = selectedJunk();
        options.methods = selectedMethods();
        options.fields = selectedFields();
        options.enums = selectedEnums();
        options.dryRun = dryRun.isChecked();
        options.verbose = true;
        options.log = this::appendLog;

        try {
            options.seed = Long.parseLong(seed.getText().toString().trim());
        } catch (NumberFormatException e) {
            options.seed = 0L;
        }

        lines(keep).forEach(options.keepPatterns::add);
        lines(rename).forEach(options.renamePatterns::add);
        lines(keepMembers).forEach(options.keepMemberPatterns::add);
        options.yarn = yarnFile == null ? null : yarnFile.toPath();

        savePrefs();
        hideResult();
        setBusy(true);
        status.setText("Working\u2026");

        worker.execute(() -> {
            try {
                ObfuscationResult result = Obfuscator.run(options);
                for (String warning : result.warnings()) {
                    appendLog("warning: " + warning);
                }
                appendLog("classes: " + result.classCount() + ", renamed: " + result.renamedCount());

                if (!result.wroteFiles()) {
                    ui.post(() -> {
                        status.setText("Dry run - nothing written");
                        appendLog("dry run: nothing written");
                        setBusy(false);
                    });
                    return;
                }

                String jarName = outputFileName();
                ui.post(() -> {
                    status.setText("Done - renamed " + result.renamedCount() + " classes");
                    deliver(jarName);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    status.setText("Failed");
                    appendLog("error: " + e.getMessage());
                    setBusy(false);
                });
            }
        });
    }

    private void deliver(String jarName) {
        if (outputTree == null) {
            askSaveJar();
            return;
        }

        status.setText("Saving\u2026");
        worker.execute(() -> {
            try {
                Uri jarUri = createDocument("application/java-archive", jarName);
                String savedJar = displayName(jarUri);
                copy(new File(getCacheDir(), "out.jar"), jarUri);

                String mappingName = mappingName(savedJar);
                Uri mappingUri = createDocument("text/plain", mappingName);
                String savedMapping = displayName(mappingUri);
                copy(new File(getCacheDir(), "out.mapping.txt"), mappingUri);

                ui.post(() -> {
                    savedJarName = savedJar;
                    String folder = folderValue.getText().toString();
                    appendLog("saved " + savedJar + " + " + savedMapping + " to " + folder);
                    status.setText("Saved to " + folder);
                    showResult("Saved " + savedJar + " + " + savedMapping + "\nto " + folder);
                    Toast.makeText(this, "Saved " + savedJar, Toast.LENGTH_SHORT).show();
                    setBusy(false);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    appendLog("save failed: " + e.getMessage());
                    status.setText("Save failed - pick the jar file manually");
                    setBusy(false);
                    askSaveJar();
                });
            }
        });
    }

    /**
     * Creates a document in the chosen folder. When the name is already taken the new file gets
     * a numeric prefix, starting at 2: {@code 2mod-obf.jar}, {@code 3mod-obf.jar}, ...
     */
    private Uri createDocument(String mime, String name) throws IOException {
        Uri treeDocument = DocumentsContract.buildDocumentUriUsingTree(outputTree,
                DocumentsContract.getTreeDocumentId(outputTree));
        Set<String> taken = childNames();
        String candidate = FileNames.freeName(name, taken);
        for (int attempt = 0; attempt < 30; attempt++) {
            try {
                Uri created = DocumentsContract.createDocument(
                        getContentResolver(), treeDocument, mime, candidate);
                if (created != null) {
                    return created;
                }
            } catch (IllegalArgumentException | SecurityException ignored) {
                // this provider refused the name, fall through to the next one
            }
            taken.add(candidate);
            candidate = FileNames.freeName(name, taken);
        }
        throw new IOException("cannot create " + name);
    }

    private Set<String> childNames() {
        Set<String> names = new HashSet<>();
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(outputTree,
                    DocumentsContract.getTreeDocumentId(outputTree));
            try (Cursor cursor = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                while (cursor != null && cursor.moveToNext()) {
                    String name = cursor.getString(0);
                    if (name != null && !name.isBlank()) {
                        names.add(name);
                    }
                }
            }
        } catch (Exception ignored) {
            // provider without child listing: the create loop still resolves clashes
        }
        return names;
    }

    private void askSaveJar() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/java-archive");
        intent.putExtra(Intent.EXTRA_TITLE, outputFileName());
        startActivityForResult(intent, REQUEST_SAVE_JAR);
    }

    private void askSaveMapping() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, mappingName(outputFileName()));
        startActivityForResult(intent, REQUEST_SAVE_MAPPING);
    }

    private void saveTo(Uri uri, File source, boolean jar) {
        worker.execute(() -> {
            try {
                copy(source, uri);
                String savedName = jar ? displayName(uri) : null;
                ui.post(() -> {
                    appendLog("saved: " + displayName(uri));
                    if (jar) {
                        savedJarName = savedName;
                        showResult("Saved " + savedName + "\nto the selected location");
                    }
                    Toast.makeText(this, jar ? "Jar saved" : "Mapping saved",
                            Toast.LENGTH_SHORT).show();
                    if (jar) {
                        askSaveMapping();
                    } else {
                        setBusy(false);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    appendLog("save failed: " + e.getMessage());
                    setBusy(false);
                });
            }
        });
    }

    // ------------------------------------------------------------------ names

    private String outputFileName() {
        String value = fileName.getText().toString().trim();
        value = value.replace('/', '_').replace('\\', '_');
        if (value.isEmpty()) {
            value = "mod-obf.jar";
        }
        if (!value.toLowerCase().endsWith(".jar")) {
            value = value + ".jar";
        }
        return value;
    }

    private String mappingName(String jarName) {
        String base = jarName.toLowerCase().endsWith(".jar")
                ? jarName.substring(0, jarName.length() - 4)
                : jarName;
        return base + ".mapping.txt";
    }

    private String suggestName(String displayName) {
        String base = displayName.toLowerCase().endsWith(".jar")
                ? displayName.substring(0, displayName.length() - 4)
                : displayName;
        if (base.isBlank()) {
            base = "mod";
        }
        return base + "-obf.jar";
    }

    // ------------------------------------------------------------------- io

    private void copy(Uri uri, File target) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) {
                throw new IOException("cannot open " + uri);
            }
            copyStream(in, out);
        }
    }

    private void copy(File source, Uri uri) throws IOException {
        try (InputStream in = new FileInputStream(source);
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                throw new IOException("cannot write " + uri);
            }
            copyStream(in, out);
        }
    }

    private void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        out.flush();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String name = cursor.getString(index);
                    if (name != null && !name.isBlank()) {
                        return name;
                    }
                }
            }
        } catch (Exception ignored) {
            // fall through to the URI segment
        }
        String segment = uri.getLastPathSegment();
        return segment != null ? segment : "mod.jar";
    }

    private String treeLabel(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isBlank()) {
                    return name;
                }
            }
        } catch (Exception ignored) {
            // fall through to a generic label
        }
        return "Selected folder";
    }

    private void showFolderPath(Uri uri) {
        String path = treePath(uri);
        folderPath.setText(path);
        folderPath.setVisibility(path.isBlank() ? View.GONE : View.VISIBLE);
    }

    /** Human readable path of a tree URI, e.g. {@code Download/mods}. */
    private String treePath(Uri uri) {
        try {
            String id = DocumentsContract.getTreeDocumentId(uri);
            int colon = id.indexOf(':');
            String path = colon >= 0 ? id.substring(colon + 1) : id;
            if (path.isEmpty() || path.equals("/")) {
                return "Internal storage";
            }
            return path;
        } catch (Exception e) {
            return "";
        }
    }

    private List<String> lines(EditText field) {
        List<String> result = new ArrayList<>();
        for (String line : field.getText().toString().split("\n")) {
            String value = line.trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------- ui

    private void appendLog(String message) {
        ui.post(() -> log.append(message + "\n"));
    }

    private void setBusy(boolean value) {
        busy = value;
        boolean ready = inputJar != null && !value;
        obfuscate.setEnabled(ready);
        obfuscate.setText(value ? "WORKING\u2026" : "OBFUSCATE");
        obfuscate.setTextColor(ready ? accentInk : mutedColor);
        obfuscate.setBackground(rounded(ready ? accent : blend(surface, bg, 0.35f), 16, 0));
        if (progress != null) {
            progress.setVisibility(value ? View.VISIBLE : View.GONE);
        }
    }

    private int blend(int first, int second, float ratio) {
        float inverse = 1f - ratio;
        int red = Math.round(Color.red(first) * ratio + Color.red(second) * inverse);
        int green = Math.round(Color.green(first) * ratio + Color.green(second) * inverse);
        int blue = Math.round(Color.blue(first) * ratio + Color.blue(second) * inverse);
        return Color.rgb(red, green, blue);
    }

    private int contrast(int color) {
        double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color)
                + 0.114 * Color.blue(color)) / 255.0;
        return luminance > 0.55 ? Color.BLACK : Color.WHITE;
    }

    private LinearLayout bottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(surface);
        bar.setPadding(dp(18), dp(10), dp(18), dp(14));

        status = text("Pick a mod jar to start", 12f, mutedColor);
        bar.addView(status, spaced(dp(2)));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        progress.getIndeterminateDrawable().setColorFilter(accent, PorterDuff.Mode.SRC_IN);
        bar.addView(progress, spaced(dp(6)));

        obfuscate = button("OBFUSCATE", true);
        obfuscate.setEnabled(false);
        obfuscate.setOnClickListener(v -> runObfuscation());
        bar.addView(obfuscate, spaced(dp(6)));
        return bar;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackground(rounded(surface, 18, stroke));
        int p = dp(16);
        layout.setPadding(p, p, p, p);
        return layout;
    }

    private TextView section(String text) {
        TextView view = text(text, 11f, mutedColor);
        view.setLetterSpacing(0.14f);
        view.setTypeface(typeface(Typeface.BOLD));
        view.setPadding(0, 0, 0, dp(10));
        return view;
    }

    private TextView fieldLabel(String text) {
        TextView view = text(text, 12f, mutedColor);
        view.setPadding(0, dp(12), 0, dp(6));
        return view;
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size * fontScale);
        view.setTextColor(color);
        view.setTypeface(typeface(Typeface.NORMAL));
        return view;
    }

    private EditText input(String hint, int inputType, int minLines) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setHintTextColor(mutedColor);
        view.setTextColor(textColor);
        view.setTextSize(15f * fontScale);
        view.setTypeface(typeface(Typeface.NORMAL));
        view.setInputType(inputType);
        view.setBackground(rounded(fieldBg, 12, stroke));
        int ph = dp(12);
        int pv = dp(10);
        view.setPadding(ph, pv, ph, pv);
        if (minLines > 1) {
            view.setMinLines(minLines);
            view.setGravity(Gravity.TOP | Gravity.START);
        } else {
            view.setSingleLine(true);
        }
        return view;
    }

    private RadioButton radio(RadioGroup group, String label) {
        RadioButton button = new RadioButton(this);
        button.setText(label);
        button.setTextColor(textColor);
        button.setTextSize(14f * fontScale);
        button.setTypeface(typeface(Typeface.NORMAL));
        button.setLineSpacing(dp(1), 1f);
        button.setPadding(0, dp(4), 0, dp(4));
        button.setButtonTintList(ColorStateList.valueOf(accent));
        group.addView(button);
        return button;
    }

    private ClassLayer selectedLayer() {
        return switch (selectedLayerIndex()) {
            case 0 -> ClassLayer.OFF;
            case 2 -> ClassLayer.LAYER_2;
            default -> ClassLayer.LAYER_1;
        };
    }

    private int selectedLayerIndex() {
        return selectedIndex(layerRadios, 1);
    }

    private StringLayer selectedStrings() {
        return switch (selectedStringsIndex()) {
            case 0 -> StringLayer.OFF;
            case 1 -> StringLayer.LIGHT;
            case 3 -> StringLayer.INSANE;
            default -> StringLayer.STRONG;
        };
    }

    private int selectedStringsIndex() {
        return selectedIndex(stringRadios, 2);
    }

    private MathLayer selectedMath() {
        return switch (selectedMathIndex()) {
            case 0 -> MathLayer.OFF;
            case 1 -> MathLayer.LIGHT;
            case 3 -> MathLayer.INSANE;
            default -> MathLayer.STRONG;
        };
    }

    private int selectedMathIndex() {
        return selectedIndex(mathRadios, 2);
    }

    private String selectedMathPin() {
        return mathPinBox != null && mathPinBox.isChecked() && mathPinCode != null
                ? mathPinCode.getText().toString().trim() : "";
    }

    private JunkLayer selectedJunk() {
        return switch (selectedJunkIndex()) {
            case 0 -> JunkLayer.OFF;
            case 1 -> JunkLayer.LIGHT;
            case 3 -> JunkLayer.INSANE;
            default -> JunkLayer.STRONG;
        };
    }

    private int selectedJunkIndex() {
        return selectedIndex(junkRadios, 2);
    }

    private MemberLayer selectedMethods() {
        return switch (selectedMethodsIndex()) {
            case 1 -> MemberLayer.SAFE;
            case 2 -> MemberLayer.FULL;
            default -> MemberLayer.OFF;
        };
    }

    private int selectedMethodsIndex() {
        return selectedIndex(methodRadios, 0);
    }

    private MemberLayer selectedFields() {
        return switch (selectedFieldsIndex()) {
            case 1 -> MemberLayer.SAFE;
            case 2 -> MemberLayer.FULL;
            default -> MemberLayer.OFF;
        };
    }

    private int selectedFieldsIndex() {
        return selectedIndex(fieldRadios, 0);
    }

    private EnumLayer selectedEnums() {
        return switch (selectedEnumsIndex()) {
            case 1 -> EnumLayer.SAFE;
            case 2 -> EnumLayer.FULL;
            default -> EnumLayer.OFF;
        };
    }

    private int selectedEnumsIndex() {
        return selectedIndex(enumRadios, 0);
    }

    private KeyMode selectedKeyMode() {
        int index = selectedIndex(keyRadios, KeyMode.SEPARATE.ordinal());
        KeyMode[] modes = KeyMode.values();
        return index >= 0 && index < modes.length ? modes[index] : KeyMode.SEPARATE;
    }

    private int selectedKeyIndex() {
        return selectedIndex(keyRadios, KeyMode.SEPARATE.ordinal());
    }

    private int selectedIndex(List<RadioButton> radios, int fallback) {
        for (int i = 0; i < radios.size(); i++) {
            if (radios.get(i).isChecked()) {
                return i;
            }
        }
        return fallback;
    }

    private int groupSize() {
        try {
            int value = Integer.parseInt(stringGroup.getText().toString().trim());
            return Math.max(1, Math.min(256, value));
        } catch (NumberFormatException e) {
            return 8;
        }
    }

    private CheckBox check(String label) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(textColor);
        box.setTextSize(14f * fontScale);
        box.setTypeface(typeface(Typeface.NORMAL));
        box.setButtonTintList(ColorStateList.valueOf(accent));
        return box;
    }

    private Button button(String label, boolean primary) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(15f * fontScale);
        view.setTypeface(typeface(Typeface.NORMAL));
        view.setStateListAnimator(null);
        view.setTextColor(primary ? accentInk : textColor);
        view.setBackground(rounded(primary ? accent : fieldBg, 14, primary ? 0 : stroke));
        view.setPadding(dp(18), dp(12), dp(18), dp(12));
        view.setMinHeight(dp(48));
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private LinearLayout.LayoutParams spaced(int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = topMargin;
        return params;
    }

    private LinearLayout.LayoutParams weighted(int rightMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.rightMargin = rightMargin;
        return params;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }
}
