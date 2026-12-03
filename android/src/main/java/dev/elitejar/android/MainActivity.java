package dev.elitejar.android;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.ModProfile;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;

public final class MainActivity extends Activity {

    private static final int BG = 0xFF0B0D12;
    private static final int SURFACE = 0xFF141A24;
    private static final int FIELD = 0xFF1B2331;
    private static final int STROKE = 0xFF273143;
    private static final int ACCENT = 0xFF2DD4BF;
    private static final int ACCENT_INK = 0xFF062420;
    private static final int TEXT = 0xFFE9EDF5;
    private static final int MUTED = 0xFF8B95A9;
    private static final int DISABLED = 0xFF232B39;

    private static final int REQUEST_INPUT = 1;
    private static final int REQUEST_OUTPUT_DIR = 2;
    private static final int REQUEST_SAVE_JAR = 3;
    private static final int REQUEST_SAVE_MAPPING = 4;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private TextView inputTitle;
    private TextView inputHint;
    private TextView folderValue;
    private TextView status;
    private TextView log;
    private EditText fileName;
    private EditText seed;
    private EditText keep;
    private EditText rename;
    private CheckBox autodetect;
    private final List<RadioButton> layerRadios = new ArrayList<>();
    private CheckBox dryRun;
    private Button obfuscate;

    private File inputJar;
    private Uri outputTree;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setBackgroundColor(BG);

        ScrollView root = buildUi();
        root.setBackgroundColor(BG);
        setContentView(root);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private ScrollView buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int padding = dp(18);
        root.setPadding(padding, dp(26), padding, dp(32));

        root.addView(header());

        TextView tagline = text("Class obfuscator for Fabric mods", 13f, MUTED);
        tagline.setPadding(0, dp(2), 0, dp(4));
        root.addView(tagline);

        root.addView(inputCard(), spaced(dp(16)));
        root.addView(outputCard(), spaced(dp(14)));
        root.addView(optionsCard(), spaced(dp(14)));

        obfuscate = button("OBFUSCATE", true);
        obfuscate.setOnClickListener(v -> runObfuscation());
        root.addView(obfuscate, spaced(dp(18)));

        status = text("Pick a mod jar to start", 13f, MUTED);
        status.setPadding(0, dp(10), 0, 0);
        root.addView(status);

        root.addView(logCard(), spaced(dp(16)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private LinearLayout header() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = text("εlitεjαr", 30f, TEXT);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        row.addView(title);

        TextView version = text(BuildConfig.VERSION_NAME, 12f, MUTED);
        version.setPadding(dp(10), dp(10), 0, 0);
        row.addView(version);

        return row;
    }

    private LinearLayout inputCard() {
        LinearLayout card = card();
        card.addView(section("1 · INPUT"));

        LinearLayout picker = new LinearLayout(this);
        picker.setOrientation(LinearLayout.VERTICAL);
        picker.setBackground(rounded(FIELD, 14, STROKE));
        int p = dp(14);
        picker.setPadding(p, p, p, p);
        picker.setClickable(true);
        picker.setFocusable(true);
        picker.setOnClickListener(v -> pickInput());

        inputTitle = text("Choose mod jar", 16f, TEXT);
        inputTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        picker.addView(inputTitle);

        inputHint = text("Opens your file browser · .jar files", 12f, MUTED);
        inputHint.setPadding(0, dp(4), 0, 0);
        picker.addView(inputHint);

        card.addView(picker, spaced(dp(10)));
        return card;
    }

    private LinearLayout outputCard() {
        LinearLayout card = card();
        card.addView(section("2 · OUTPUT"));

        card.addView(fieldLabel("File name"));
        fileName = input("mod-obf.jar", InputType.TYPE_CLASS_TEXT, 0);
        card.addView(fileName, spaced(dp(6)));

        card.addView(fieldLabel("Folder"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        folderValue = text("Ask on save (file picker)", 13f, MUTED);
        folderValue.setPadding(0, 0, dp(10), 0);
        row.addView(folderValue, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button change = button("Change", false);
        change.setTextSize(13f);
        change.setMinWidth(dp(96));
        change.setMinimumHeight(dp(40));
        change.setMinHeight(dp(40));
        change.setOnClickListener(v -> pickOutputFolder());
        row.addView(change);

        card.addView(row, spaced(dp(6)));
        return card;
    }

    private LinearLayout optionsCard() {
        LinearLayout card = card();
        card.addView(section("3 · OPTIONS"));

        LinearLayout seedRow = new LinearLayout(this);
        seedRow.setOrientation(LinearLayout.HORIZONTAL);
        seedRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView seedLabel = text("Seed", 14f, TEXT);
        seedRow.addView(seedLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        seed = input("0", InputType.TYPE_CLASS_NUMBER, 0);
        seedRow.addView(seed, new LinearLayout.LayoutParams(dp(120),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(seedRow, spaced(dp(6)));

        autodetect = check("Autodetect keep rules from mod metadata");
        autodetect.setChecked(true);
        card.addView(autodetect, spaced(dp(10)));

        card.addView(fieldLabel("Class encryption layer"));
        RadioGroup layers = new RadioGroup(this);
        layers.setOrientation(RadioGroup.VERTICAL);
        layerRadios.add(radio(layers, "Off - keep the original packages"));
        layerRadios.add(radio(layers, "Layer 1 - SHA-256 package paths"));
        layerRadios.add(radio(layers, "Layer 2 - SHA-256 of each class file (real hash names)"));
        layerRadios.get(1).setChecked(true);
        card.addView(layers, spaced(dp(4)));

        dryRun = check("Dry run (write nothing)");
        card.addView(dryRun, spaced(dp(4)));

        card.addView(fieldLabel("Keep - one glob or class name per line"));
        keep = input("com.example.api.*", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 3);
        card.addView(keep, spaced(dp(6)));

        card.addView(fieldLabel("Rename - one glob per line"));
        rename = input("com.example.internal.*", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 2);
        card.addView(rename, spaced(dp(6)));

        return card;
    }

    private LinearLayout logCard() {
        LinearLayout card = card();
        card.addView(section("LOG"));

        log = text("", 11f, MUTED);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        card.addView(log, spaced(dp(8)));
        return card;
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
        folderValue.setTextColor(TEXT);
        appendLog("output folder: " + label);
    }

    private void handleInput(Uri uri) {
        String name = displayName(uri);
        inputTitle.setText(name);
        inputHint.setText("Reading jar…");
        fileName.setText(suggestName(name));
        setBusy(true);
        status.setText("Reading jar…");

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
            text.append(" · ").append(label);
        }
        if (!profile.version().isBlank()) {
            text.append(' ').append(profile.version());
        }
        text.append('\n').append(profile.classCount()).append(" classes");
        if (!profile.kept().isEmpty()) {
            text.append(" · ").append(profile.kept().size()).append(" kept automatically");
        }
        if (profile.entrypointCount() > 0) {
            text.append(" · ").append(profile.entrypointCount()).append(" entrypoints");
        }
        if (profile.mixinCount() > 0) {
            text.append(" · ").append(profile.mixinCount()).append(" mixin configs");
        }
        if (!profile.accessWidener().isBlank()) {
            text.append(" · access widener");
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

        setBusy(true);
        status.setText("Working…");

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

        String mappingName = mappingName(jarName);
        status.setText("Saving…");
        worker.execute(() -> {
            try {
                Uri jarUri = createDocument("application/java-archive", jarName);
                copy(new File(getCacheDir(), "out.jar"), jarUri);

                Uri mappingUri = createDocument("text/plain", mappingName);
                copy(new File(getCacheDir(), "out.mapping.txt"), mappingUri);

                ui.post(() -> {
                    String folder = folderValue.getText().toString();
                    appendLog("saved " + jarName + " + " + mappingName + " to " + folder);
                    status.setText("Saved to " + folder);
                    Toast.makeText(this, "Saved " + jarName, Toast.LENGTH_SHORT).show();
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

    private Uri createDocument(String mime, String name) throws IOException {
        Uri treeDocument = DocumentsContract.buildDocumentUriUsingTree(outputTree,
                DocumentsContract.getTreeDocumentId(outputTree));
        try {
            Uri created = DocumentsContract.createDocument(
                    getContentResolver(), treeDocument, mime, name);
            if (created == null) {
                throw new IOException("cannot create " + name);
            }
            return created;
        } catch (IllegalArgumentException first) {
            String alternative = alternativeName(name);
            Uri created = DocumentsContract.createDocument(
                    getContentResolver(), treeDocument, mime, alternative);
            if (created == null) {
                throw new IOException("cannot create " + alternative);
            }
            return created;
        }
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
                ui.post(() -> {
                    appendLog("saved: " + displayName(uri));
                    Toast.makeText(this, jar ? "Jar saved" : "Mapping saved", Toast.LENGTH_SHORT).show();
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

    private String alternativeName(String name) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        return base + " (2)" + extension;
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
        obfuscate.setText(value ? "WORKING…" : "OBFUSCATE");
        obfuscate.setTextColor(ready ? ACCENT_INK : MUTED);
        obfuscate.setBackground(rounded(ready ? ACCENT : DISABLED, 16, 0));
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackground(rounded(SURFACE, 18, STROKE));
        int p = dp(16);
        layout.setPadding(p, p, p, p);
        return layout;
    }

    private TextView section(String text) {
        TextView view = text(text, 11f, MUTED);
        view.setLetterSpacing(0.14f);
        view.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        view.setPadding(0, 0, 0, dp(10));
        return view;
    }

    private TextView fieldLabel(String text) {
        TextView view = text(text, 12f, MUTED);
        view.setPadding(0, dp(12), 0, dp(6));
        return view;
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private EditText input(String hint, int inputType, int minLines) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setHintTextColor(MUTED);
        view.setTextColor(TEXT);
        view.setTextSize(15f);
        view.setInputType(inputType);
        view.setBackground(rounded(FIELD, 12, STROKE));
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
        button.setTextColor(TEXT);
        button.setTextSize(14f);
        button.setButtonTintList(ColorStateList.valueOf(ACCENT));
        group.addView(button);
        return button;
    }

    private ClassLayer selectedLayer() {
        for (int i = 0; i < layerRadios.size(); i++) {
            if (layerRadios.get(i).isChecked()) {
                return switch (i) {
                    case 0 -> ClassLayer.OFF;
                    case 2 -> ClassLayer.LAYER_2;
                    default -> ClassLayer.LAYER_1;
                };
            }
        }
        return ClassLayer.LAYER_1;
    }

    private CheckBox check(String label) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(TEXT);
        box.setTextSize(14f);
        box.setButtonTintList(ColorStateList.valueOf(ACCENT));
        return box;
    }

    private Button button(String label, boolean primary) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(15f);
        view.setStateListAnimator(null);
        view.setTextColor(primary ? ACCENT_INK : TEXT);
        view.setBackground(rounded(primary ? ACCENT : FIELD, 14, primary ? 0 : STROKE));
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

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }
}
