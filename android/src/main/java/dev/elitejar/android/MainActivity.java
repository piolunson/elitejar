package dev.elitejar.android;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;

public final class MainActivity extends Activity {

    private static final int REQUEST_INPUT = 1;
    private static final int REQUEST_SAVE_JAR = 2;
    private static final int REQUEST_SAVE_MAPPING = 3;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private TextView status;
    private TextView log;
    private EditText seed;
    private EditText keep;
    private EditText rename;
    private CheckBox autodetect;
    private CheckBox dryRun;
    private Button obfuscateButton;

    private File inputJar;
    private File lastOutput;
    private File lastMapping;
    private String suggestion = "mod-obf.jar";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private ScrollView buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);

        TextView title = new TextView(this);
        title.setText("εlitεjαr 0.0.1");
        title.setTextSize(22f);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Class-renaming obfuscator for Fabric mods");
        root.addView(subtitle);

        Button pick = new Button(this);
        pick.setText("Pick mod jar");
        pick.setOnClickListener(v -> pickInput());
        root.addView(pick, fullWidth());

        status = new TextView(this);
        status.setText("No input selected");
        root.addView(status);

        log = new TextView(this);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(11f);
        root.addView(log, fullWidth());

        root.addView(label("Seed"));
        seed = field("0", InputType.TYPE_CLASS_NUMBER);
        root.addView(seed, fullWidth());

        autodetect = new CheckBox(this);
        autodetect.setText("Autodetect keep rules from mod metadata");
        autodetect.setChecked(true);
        root.addView(autodetect);

        dryRun = new CheckBox(this);
        dryRun.setText("Dry run (write nothing)");
        root.addView(dryRun);

        root.addView(label("Keep - one glob or class name per line"));
        keep = field("com.example.api.*", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        keep.setMinLines(4);
        root.addView(keep, fullWidth());

        root.addView(label("Rename - one glob per line"));
        rename = field("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        rename.setMinLines(2);
        root.addView(rename, fullWidth());

        obfuscateButton = new Button(this);
        obfuscateButton.setText("Obfuscate");
        obfuscateButton.setEnabled(false);
        obfuscateButton.setOnClickListener(v -> runObfuscation());
        root.addView(obfuscateButton, fullWidth());

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        return scroll;
    }

    private void pickInput() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_INPUT);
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
        } else if (requestCode == REQUEST_SAVE_JAR) {
            saveTo(uri, lastOutput, true);
        } else if (requestCode == REQUEST_SAVE_MAPPING) {
            saveTo(uri, lastMapping, false);
        }
    }

    private void handleInput(Uri uri) {
        String name = displayName(uri);
        suggestion = name.endsWith(".jar")
                ? name.substring(0, name.length() - 4) + "-obf.jar"
                : "mod-obf.jar";

        worker.execute(() -> {
            try {
                File target = new File(getCacheDir(), "input.jar");
                copy(uri, target);
                inputJar = target;

                Map<String, String> keeps = Obfuscator.detectKeeps(target.toPath());
                StringBuilder text = new StringBuilder();
                for (String internalName : keeps.keySet()) {
                    text.append(internalName.replace('/', '.')).append('\n');
                }

                ui.post(() -> {
                    status.setText("Input: " + name + " (" + keeps.size() + " classes kept)");
                    keep.setText(text.toString());
                    obfuscateButton.setEnabled(true);
                    appendLog("loaded " + name + ", keep rules: " + keeps.size());
                });
            } catch (Exception e) {
                ui.post(() -> {
                    status.setText("Failed to read input");
                    appendLog("error: " + e.getMessage());
                });
            }
        });
    }

    private void runObfuscation() {
        if (inputJar == null) {
            return;
        }

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = inputJar.toPath();
        options.output = new File(getCacheDir(), "out.jar").toPath();
        options.mappingFile = new File(getCacheDir(), "out.mapping.txt").toPath();
        options.autodetect = autodetect.isChecked();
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

        obfuscateButton.setEnabled(false);
        status.setText("Working...");

        worker.execute(() -> {
            try {
                ObfuscationResult result = Obfuscator.run(options);
                for (String warning : result.warnings()) {
                    appendLog("warning: " + warning);
                }
                appendLog("classes: " + result.classCount() + ", renamed: " + result.renamedCount());

                lastOutput = result.output().toFile();
                lastMapping = result.mappingFile().toFile();

                ui.post(() -> status.setText("Done - renamed " + result.renamedCount() + " classes"));

                if (result.wroteFiles()) {
                    ui.post(this::askSaveJar);
                } else {
                    ui.post(() -> {
                        appendLog("dry run: nothing written");
                        obfuscateButton.setEnabled(true);
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    status.setText("Failed");
                    appendLog("error: " + e.getMessage());
                    obfuscateButton.setEnabled(true);
                });
            }
        });
    }

    private void askSaveJar() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/java-archive");
        intent.putExtra(Intent.EXTRA_TITLE, suggestion);
        startActivityForResult(intent, REQUEST_SAVE_JAR);
    }

    private void askSaveMapping() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, suggestion + ".mapping.txt");
        startActivityForResult(intent, REQUEST_SAVE_MAPPING);
    }

    private void saveTo(Uri uri, File source, boolean jar) {
        if (source == null) {
            return;
        }
        worker.execute(() -> {
            try {
                copy(source, uri);
                ui.post(() -> {
                    appendLog("saved: " + displayName(uri));
                    Toast.makeText(this, jar ? "Jar saved" : "Mapping saved", Toast.LENGTH_SHORT).show();
                    if (jar) {
                        askSaveMapping();
                    } else {
                        obfuscateButton.setEnabled(true);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    appendLog("save failed: " + e.getMessage());
                    obfuscateButton.setEnabled(true);
                });
            }
        });
    }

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

    private void appendLog(String message) {
        ui.post(() -> log.append(message + "\n"));
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, dp(10), 0, 0);
        return view;
    }

    private EditText field(String hint, int inputType) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setInputType(inputType);
        return view;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
