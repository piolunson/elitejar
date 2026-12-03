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
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.FileNames;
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
    private TextView folderPath;
    private TextView status;
    private TextView log;
    private LinearLayout resultCard;
    private TextView resultMessage;
    private LinearLayout advancedPanel;
    private TextView advancedToggle;
    private ProgressBar progress;
    private SharedPreferences prefs;
    private String savedJarName;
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

        prefs = getSharedPreferences("elitejar", MODE_PRIVATE);
        LinearLayout root = buildUi();
        root.setBackgroundColor(BG);
        setContentView(root);
        restorePrefs();
        setBusy(false);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private LinearLayout buildUi() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(BG);
        int padding = dp(18);
        content.setPadding(padding, dp(26), padding, dp(24));

        content.addView(header());

        TextView tagline = text("Class obfuscator for Fabric mods", 13f, MUTED);
        tagline.setPadding(0, dp(2), 0, dp(4));
        content.addView(tagline);

        content.addView(inputCard(), spaced(dp(16)));
        content.addView(outputCard(), spaced(dp(14)));
        content.addView(optionsCard(), spaced(dp(14)));
        content.addView(resultCard(), spaced(dp(14)));
        content.addView(logCard(), spaced(dp(16)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(bottomBar());
        return root;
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

        folderPath = text("", 11f, MUTED);
        folderPath.setPadding(dp(2), dp(2), 0, 0);
        folderPath.setVisibility(View.GONE);
        card.addView(folderPath);
        return card;
    }

    private LinearLayout optionsCard() {
        LinearLayout card = card();
        card.addView(section("3 · CLASS ENCRYPTION"));

        RadioGroup layers = new RadioGroup(this);
        layers.setOrientation(RadioGroup.VERTICAL);
        layerRadios.add(radio(layers, "Off - keep the original packages\n"
                + "only the class names change"));
        layerRadios.add(radio(layers, "Layer 1 - quick\n"
                + "short names + SHA-256 package paths"));
        layerRadios.add(radio(layers, "Layer 2 - strongest\n"
                + "class name = SHA-256 of its bytes"));
        layerRadios.get(1).setChecked(true);
        card.addView(layers, spaced(dp(2)));

        advancedToggle = text("▸ Advanced options", 13f, ACCENT);
        advancedToggle.setPadding(0, dp(14), 0, dp(4));
        advancedToggle.setClickable(true);
        advancedToggle.setOnClickListener(v -> toggleAdvanced());
        card.addView(advancedToggle);

        advancedPanel = new LinearLayout(this);
        advancedPanel.setOrientation(LinearLayout.VERTICAL);
        advancedPanel.setVisibility(View.GONE);

        LinearLayout seedRow = new LinearLayout(this);
        seedRow.setOrientation(LinearLayout.HORIZONTAL);
        seedRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView seedLabel = text("Seed", 14f, TEXT);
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

        card.addView(advancedPanel);
        return card;
    }

    private void toggleAdvanced() {
        boolean show = advancedPanel.getVisibility() != View.VISIBLE;
        advancedPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        advancedToggle.setText(show ? "▾ Advanced options" : "▸ Advanced options");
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

    private LinearLayout resultCard() {
        resultCard = card();
        resultCard.setVisibility(View.GONE);
        resultCard.addView(section("RESULT"));

        resultMessage = text("", 13f, TEXT);
        resultMessage.setTextIsSelectable(true);
        resultCard.addView(resultMessage, spaced(dp(6)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        Button share = button("Share jar", false);
        share.setTextSize(13f);
        share.setOnClickListener(v -> shareJar());
        actions.addView(share, weighted(dp(8)));

        Button copy = button("Copy mapping", false);
        copy.setTextSize(13f);
        copy.setOnClickListener(v -> copyMapping());
        actions.addView(copy, weighted(0));

        resultCard.addView(actions, spaced(dp(10)));
        return resultCard;
    }

    private LinearLayout.LayoutParams weighted(int rightMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.rightMargin = rightMargin;
        return params;
    }

    private LinearLayout bottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(SURFACE);
        bar.setPadding(dp(18), dp(10), dp(18), dp(14));

        status = text("Pick a mod jar to start", 12f, MUTED);
        bar.addView(status, spaced(dp(2)));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        progress.getIndeterminateDrawable().setColorFilter(ACCENT, PorterDuff.Mode.SRC_IN);
        bar.addView(progress, spaced(dp(6)));

        obfuscate = button("OBFUSCATE", true);
        obfuscate.setEnabled(false);
        obfuscate.setOnClickListener(v -> runObfuscation());
        bar.addView(obfuscate, spaced(dp(6)));
        return bar;
    }

    private void restorePrefs() {
        seed.setText(prefs.getString("seed", "0"));
        fileName.setText(prefs.getString("fileName", "mod-obf.jar"));
        int layer = prefs.getInt("layer", 1);
        if (layer >= 0 && layer < layerRadios.size()) {
            layerRadios.get(layer).setChecked(true);
        }

        String tree = prefs.getString("outputTree", null);
        if (tree != null) {
            Uri uri = Uri.parse(tree);
            for (android.content.UriPermission permission
                    : getContentResolver().getPersistedUriPermissions()) {
                if (permission.isWritePermission() && permission.getUri().equals(uri)) {
                    outputTree = uri;
                    folderValue.setText(treeLabel(uri));
                    folderValue.setTextColor(TEXT);
                    showFolderPath(uri);
                    break;
                }
            }
        }
    }

    private void savePrefs() {
        prefs.edit()
                .putString("seed", seed.getText().toString())
                .putString("fileName", fileName.getText().toString())
                .putInt("layer", selectedLayerIndex())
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
        showFolderPath(uri);
        prefs.edit().putString("outputTree", uri.toString()).apply();
        appendLog("output folder: " + label + " (" + treePath(uri) + ")");
    }

    private void handleInput(Uri uri) {
        String name = displayName(uri);
        hideResult();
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

        savePrefs();
        hideResult();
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

        status.setText("Saving…");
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
        obfuscate.setText(value ? "WORKING…" : "OBFUSCATE");
        obfuscate.setTextColor(ready ? ACCENT_INK : MUTED);
        obfuscate.setBackground(rounded(ready ? ACCENT : DISABLED, 16, 0));
        if (progress != null) {
            progress.setVisibility(value ? View.VISIBLE : View.GONE);
        }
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
        button.setLineSpacing(dp(1), 1f);
        button.setPadding(0, dp(4), 0, dp(4));
        button.setButtonTintList(ColorStateList.valueOf(ACCENT));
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
        for (int i = 0; i < layerRadios.size(); i++) {
            if (layerRadios.get(i).isChecked()) {
                return i;
            }
        }
        return 1;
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
