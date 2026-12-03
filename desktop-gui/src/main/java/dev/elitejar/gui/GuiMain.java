package dev.elitejar.gui;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.ModProfile;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.prefs.Preferences;

/**
 * Desktop window: drop a jar, pick how strong the renaming should be, run it and
 * take the files. Advanced settings stay collapsed until they are needed.
 */
public final class GuiMain {

    private GuiMain() {
    }

    public static void launch() {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("No graphical environment available. Use the CLI:");
            System.err.println("  java -jar elitejar.jar -file mod.jar");
            System.exit(2);
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // keep the default look and feel
        }
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }

    private static final class MainFrame extends JFrame {

        private static final Color MUTED = new Color(0x6B7280);
        private static final Color CARD = new Color(0xF6F8FB);

        private final JLabel dropTitle = new JLabel("Drop a mod jar here");
        private final JLabel dropHint = new JLabel("or click to choose a file");
        private final JLabel modName = new JLabel("No jar selected");
        private final JLabel modDetails = new JLabel(" ");
        private final JLabel outputLabel = new JLabel(" ");
        private final JTextField seedField = new JTextField("0", 8);
        private final JCheckBox autodetectBox =
                new JCheckBox("Autodetect keep rules from mod metadata", true);
        private final JCheckBox dryRunBox = new JCheckBox("Dry run (write nothing)");
        private final JTextArea keepArea = new JTextArea(4, 40);
        private final JTextArea renameArea = new JTextArea(2, 40);
        private final JTextArea logArea = new JTextArea(9, 70);
        private final JRadioButton layerOff =
                new JRadioButton("<html><b>Off</b> - keep the original packages, "
                        + "<span style='color:#6B7280'>only class names change</span></html>");
        private final JRadioButton layer1 = new JRadioButton(
                "<html><b>Layer 1 - quick</b> - "
                        + "<span style='color:#6B7280'>short names + SHA-256 package paths</span></html>",
                true);
        private final JRadioButton layer2 = new JRadioButton(
                "<html><b>Layer 2 - strongest</b> - "
                        + "<span style='color:#6B7280'>class name = SHA-256 of its bytes</span></html>");
        private final JButton runButton = new JButton("Obfuscate");
        private final JButton advancedToggle = new JButton("\u25B8 Advanced");
        private final JButton logToggle = new JButton("\u25B8 Log");
        private final JPanel advancedPanel = new JPanel();
        private final JPanel logPanel = new JPanel();
        private final JProgressBar progress = new JProgressBar();
        private final JLabel status = new JLabel("Pick a mod jar to start");
        private final JPanel resultPanel = new JPanel();
        private final JLabel resultLabel = new JLabel(" ");
        private final JButton openFolderButton = new JButton("Open folder");
        private final JButton copyMappingButton = new JButton("Copy mapping path");
        private final ExecutorService worker = Executors.newSingleThreadExecutor();

        private Path input;
        private Path output;
        private ObfuscationResult lastResult;
        private Preferences prefs;

        MainFrame() {
            super("\u03B5lit\u03B5j\u03B1r 0.0.7");
            try {
                prefs = Preferences.userRoot().node("dev/elitejar/gui");
            } catch (RuntimeException ignored) {
                prefs = null;
            }
            setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    worker.shutdownNow();
                }
            });
            setContentPane(buildContent());
            applyWindowIcon();
            restorePrefs();
            setMinimumSize(new Dimension(720, 560));
            setSize(840, 720);
            setLocationRelativeTo(null);
            setBusy(false);
        }

        private void applyWindowIcon() {
            try (java.io.InputStream stream = GuiMain.class.getResourceAsStream("icon.png")) {
                if (stream != null) {
                    setIconImage(javax.imageio.ImageIO.read(stream));
                }
            } catch (Exception ignored) {
                // the window still works without an icon
            }
        }

        // ------------------------------------------------------------- layout

        private JPanel buildContent() {
            JPanel content = new JPanel(new BorderLayout());
            content.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

            JPanel body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

            JLabel brand = new JLabel("\u03B5lit\u03B5j\u03B1r");
            brand.setFont(brand.getFont().deriveFont(Font.BOLD, 26f));
            addLeft(body, brand, 0);
            JLabel tagline = new JLabel("Class obfuscator for Fabric mods \u00B7 0.0.7");
            tagline.setForeground(MUTED);
            addLeft(body, tagline, 14);

            addLeft(body, dropZone(), 10);
            addLeft(body, summaryPanel(), 16);
            addLeft(body, encryptionPanel(), 14);
            addLeft(body, outputRow(), 14);
            addLeft(body, advancedSection(), 10);
            addLeft(body, logSection(), 10);
            addLeft(body, resultPanel(), 0);

            JScrollPane scroll = new JScrollPane(body);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            content.add(scroll, BorderLayout.CENTER);
            content.add(actionBar(), BorderLayout.SOUTH);

            installDropTarget(body);
            return content;
        }

        private JPanel dropZone() {
            JPanel card = new JPanel();
            card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
            card.setBackground(CARD);
            card.setOpaque(true);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xC7CDD6), 1, true),
                    BorderFactory.createEmptyBorder(18, 18, 18, 18)));
            dropTitle.setFont(dropTitle.getFont().deriveFont(Font.BOLD, 16f));
            dropTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
            dropHint.setForeground(MUTED);
            dropHint.setAlignmentX(Component.CENTER_ALIGNMENT);
            card.add(dropTitle);
            card.add(Box.createVerticalStrut(4));
            card.add(dropHint);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 98));
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            card.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    chooseInput();
                }
            });
            installDropTarget(card);
            return card;
        }

        private JPanel summaryPanel() {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            modName.setFont(modName.getFont().deriveFont(Font.BOLD, 15f));
            modDetails.setForeground(MUTED);
            panel.add(modName);
            panel.add(Box.createVerticalStrut(2));
            panel.add(modDetails);
            return panel;
        }

        private JPanel encryptionPanel() {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createTitledBorder("Class encryption"));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : List.of(layerOff, layer1, layer2)) {
                group.add(radio);
                panel.add(radio);
            }
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 108));
            return panel;
        }

        private JPanel outputRow() {
            JPanel row = new JPanel();
            row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
            outputLabel.setForeground(MUTED);
            row.add(outputLabel);
            row.add(Box.createHorizontalGlue());
            JButton change = new JButton("Change");
            change.addActionListener(this::chooseOutput);
            row.add(change);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
            return row;
        }

        private JPanel advancedSection() {
            JPanel section = new JPanel();
            section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
            advancedToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
            advancedToggle.setContentAreaFilled(false);
            advancedToggle.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            advancedToggle.setForeground(new Color(0x0F766E));
            advancedToggle.addActionListener(event ->
                    toggle(advancedPanel, advancedToggle, "Advanced"));
            section.add(advancedToggle);

            advancedPanel.setLayout(new BoxLayout(advancedPanel, BoxLayout.Y_AXIS));
            advancedPanel.setBorder(BorderFactory.createTitledBorder("Advanced"));
            advancedPanel.setVisible(false);

            JPanel seedRow = new JPanel();
            seedRow.setLayout(new BoxLayout(seedRow, BoxLayout.X_AXIS));
            seedRow.add(new JLabel("Seed "));
            seedRow.add(seedField);
            seedRow.add(Box.createHorizontalStrut(16));
            seedRow.add(autodetectBox);
            seedRow.add(Box.createHorizontalGlue());
            seedRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            advancedPanel.add(seedRow);
            advancedPanel.add(Box.createVerticalStrut(4));
            advancedPanel.add(dryRunBox);
            advancedPanel.add(Box.createVerticalStrut(6));
            advancedPanel.add(titled("Keep - globs or class names that must keep their names",
                    keepArea, 96));
            advancedPanel.add(titled("Rename - globs of classes to rename anyway",
                    renameArea, 62));

            section.add(advancedPanel);
            return section;
        }

        private JPanel logSection() {
            JPanel section = new JPanel();
            section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
            logToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
            logToggle.setContentAreaFilled(false);
            logToggle.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            logToggle.setForeground(MUTED);
            logToggle.addActionListener(event -> toggle(logPanel, logToggle, "Log"));
            section.add(logToggle);

            logPanel.setLayout(new BoxLayout(logPanel, BoxLayout.Y_AXIS));
            logPanel.setVisible(false);
            logArea.setEditable(false);
            logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            JScrollPane scroll = new JScrollPane(logArea);
            scroll.setPreferredSize(new Dimension(600, 150));
            logPanel.add(scroll);

            JPanel actions = new JPanel();
            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            JButton copyLog = new JButton("Copy log");
            copyLog.addActionListener(event -> {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(logArea.getText()), null);
            });
            actions.add(copyLog);
            actions.add(Box.createHorizontalGlue());
            logPanel.add(actions);

            section.add(logPanel);
            return section;
        }

        private JPanel resultPanel() {
            resultPanel.setLayout(new BoxLayout(resultPanel, BoxLayout.Y_AXIS));
            resultPanel.setBorder(BorderFactory.createTitledBorder("Result"));
            resultPanel.setVisible(false);
            resultPanel.add(resultLabel);
            resultPanel.add(Box.createVerticalStrut(8));

            JPanel actions = new JPanel();
            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            openFolderButton.addActionListener(event -> openFolder());
            copyMappingButton.addActionListener(event -> copyMappingPath());
            actions.add(openFolderButton);
            actions.add(Box.createHorizontalStrut(8));
            actions.add(copyMappingButton);
            actions.add(Box.createHorizontalGlue());
            resultPanel.add(actions);
            resultPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));
            return resultPanel;
        }

        private JPanel actionBar() {
            JPanel bar = new JPanel(new BorderLayout(14, 6));
            bar.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xE2E6EC)),
                    BorderFactory.createEmptyBorder(10, 20, 12, 20)));

            JPanel info = new JPanel();
            info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
            status.setFont(status.getFont().deriveFont(Font.BOLD, 13f));
            info.add(status);

            progress.setIndeterminate(true);
            progress.setVisible(false);
            progress.setPreferredSize(new Dimension(220, 6));
            JPanel progressRow = new JPanel();
            progressRow.setLayout(new BoxLayout(progressRow, BoxLayout.X_AXIS));
            progressRow.add(progress);
            progressRow.add(Box.createHorizontalGlue());
            progressRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10));
            info.add(Box.createVerticalStrut(4));
            info.add(progressRow);

            bar.add(info, BorderLayout.CENTER);
            runButton.setFont(runButton.getFont().deriveFont(Font.BOLD, 15f));
            runButton.setPreferredSize(new Dimension(170, 42));
            runButton.addActionListener(this::runObfuscation);
            bar.add(runButton, BorderLayout.EAST);
            return bar;
        }

        private JPanel titled(String title, JTextArea area, int height) {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createTitledBorder(title));
            area.setLineWrap(true);
            JScrollPane scroll = new JScrollPane(area);
            scroll.setPreferredSize(new Dimension(600, height));
            panel.add(scroll);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, height + 28));
            return panel;
        }

        private void addLeft(JPanel parent, Component child, int gap) {
            if (child instanceof javax.swing.JComponent component) {
                component.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            parent.add(child);
            if (gap > 0) {
                parent.add(Box.createVerticalStrut(gap));
            }
        }

        private void toggle(JPanel panel, JButton button, String name) {
            boolean show = !panel.isVisible();
            panel.setVisible(show);
            button.setText((show ? "\u25BE " : "\u25B8 ") + name);
            revalidate();
            repaint();
        }

        // -------------------------------------------------------------- input

        private void chooseInput() {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("JAR archives", "jar"));
            String last = prefs == null ? "" : prefs.get("dir", "");
            if (!last.isBlank()) {
                chooser.setCurrentDirectory(new File(last));
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                loadInput(chooser.getSelectedFile().toPath());
            }
        }

        private void loadInput(Path file) {
            if (file == null || !Files.isRegularFile(file)) {
                return;
            }
            input = file;
            output = null;
            lastResult = null;
            dropTitle.setText(file.getFileName().toString());
            Path parent = file.toAbsolutePath().getParent();
            dropHint.setText(parent == null ? "click to change" : parent + " \u00B7 click to change");
            modName.setText("Reading jar\u2026");
            modDetails.setText(" ");
            resultPanel.setVisible(false);
            updateOutputLabel();
            if (prefs != null) {
                prefs.put("dir", parent == null ? "" : parent.toString());
            }

            new SwingWorker<ModProfile.Profile, Void>() {
                @Override
                protected ModProfile.Profile doInBackground() throws Exception {
                    return ModProfile.scan(file);
                }

                @Override
                protected void done() {
                    try {
                        showProfile(get());
                    } catch (Exception e) {
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        modName.setText("Could not read this jar");
                        modDetails.setText(String.valueOf(cause.getMessage()));
                    }
                }
            }.execute();
        }

        private void showProfile(ModProfile.Profile profile) {
            String label = profile.modName().isBlank() ? profile.modId() : profile.modName();
            String version = profile.version().isBlank() ? "" : " " + profile.version();
            modName.setText(label.isBlank() ? "Plain jar" : label + version);

            StringBuilder details = new StringBuilder(profile.loader());
            details.append(" \u00B7 ").append(profile.classCount()).append(" classes");
            if (profile.entrypointCount() > 0) {
                details.append(" \u00B7 ").append(profile.entrypointCount()).append(" entrypoints");
            }
            if (profile.mixinCount() > 0) {
                details.append(" \u00B7 ").append(profile.mixinCount()).append(" mixins");
            }
            if (!profile.kept().isEmpty()) {
                details.append(" \u00B7 ").append(profile.kept().size()).append(" kept automatically");
            }
            if (!profile.isMod()) {
                details.append(" \u00B7 no loader metadata");
            }
            modDetails.setText(details.toString());
            profile.warnings().forEach(warning -> log("warning: " + warning));
        }

        private void chooseOutput(ActionEvent event) {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("JAR archives", "jar"));
            if (input != null) {
                chooser.setSelectedFile(suggestedOutput().toFile());
            }
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                output = chooser.getSelectedFile().toPath();
                updateOutputLabel();
            }
        }

        private Path suggestedOutput() {
            if (input == null) {
                return Path.of("mod-obf.jar");
            }
            String name = input.getFileName().toString();
            String base = name.toLowerCase().endsWith(".jar")
                    ? name.substring(0, name.length() - 4)
                    : name;
            Path parent = input.toAbsolutePath().getParent();
            return parent == null ? Path.of(base + "-obf.jar") : parent.resolve(base + "-obf.jar");
        }

        private void updateOutputLabel() {
            if (output != null) {
                outputLabel.setText("Output: " + output.getFileName() + "  ("
                        + output.toAbsolutePath().getParent() + ")");
            } else if (input != null) {
                outputLabel.setText("Output: " + suggestedOutput().getFileName()
                        + "  (next to the input)");
            } else {
                outputLabel.setText("Output: <name>-obf.jar  (next to the input)");
            }
        }

        // -------------------------------------------------------------- run

        private void runObfuscation(ActionEvent event) {
            if (input == null) {
                log("choose an input file first");
                return;
            }

            ObfuscatorOptions options = new ObfuscatorOptions();
            options.input = input;
            options.output = output;
            options.autodetect = autodetectBox.isSelected();
            options.layer = selectedLayer();
            options.dryRun = dryRunBox.isSelected();
            options.verbose = true;
            options.log = this::log;

            try {
                options.seed = Long.parseLong(seedField.getText().trim());
            } catch (NumberFormatException e) {
                log("seed must be a number");
                return;
            }

            keepArea.getText().lines().map(String::trim).filter(s -> !s.isEmpty())
                    .forEach(options.keepPatterns::add);
            renameArea.getText().lines().map(String::trim).filter(s -> !s.isEmpty())
                    .forEach(options.renamePatterns::add);

            savePrefs();
            resultPanel.setVisible(false);
            setBusy(true);
            log("--- obfuscating " + input.getFileName() + " \u00B7 " + options.layer.label() + " ---");

            new SwingWorker<ObfuscationResult, Void>() {
                @Override
                protected ObfuscationResult doInBackground() throws Exception {
                    return Obfuscator.run(options);
                }

                @Override
                protected void done() {
                    setBusy(false);
                    try {
                        showResult(get());
                    } catch (Exception e) {
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        log("error: " + cause.getMessage());
                        status.setText("Failed - see the log");
                        logToggle.doClick();
                    }
                }
            }.execute();
        }

        private ClassLayer selectedLayer() {
            if (layerOff.isSelected()) {
                return ClassLayer.OFF;
            }
            return layer2.isSelected() ? ClassLayer.LAYER_2 : ClassLayer.LAYER_1;
        }

        private void showResult(ObfuscationResult result) {
            lastResult = result;
            resultPanel.setVisible(true);
            if (!result.wroteFiles()) {
                status.setText("Dry run - nothing written");
                resultLabel.setText("Dry run: " + result.renamedCount() + " classes would be renamed");
                openFolderButton.setEnabled(false);
                copyMappingButton.setEnabled(false);
                return;
            }

            status.setText("Done - renamed " + result.renamedCount() + " of "
                    + result.classCount() + " classes");
            resultLabel.setText("<html>Saved <b>" + result.output().getFileName() + "</b><br>"
                    + "mapping: " + result.mappingFile().getFileName() + "</html>");
            openFolderButton.setEnabled(desktopCanOpen());
            copyMappingButton.setEnabled(true);
            log("written:  " + result.output());
            log("mapping:  " + result.mappingFile());
        }

        private void setBusy(boolean busy) {
            runButton.setEnabled(!busy && input != null);
            runButton.setText(busy ? "Working\u2026" : "Obfuscate");
            progress.setVisible(busy);
            if (busy) {
                status.setText("Working\u2026");
            }
        }

        // ---------------------------------------------------------- result actions

        private boolean desktopCanOpen() {
            return Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.OPEN);
        }

        private void openFolder() {
            Path target = lastResult != null && lastResult.wroteFiles()
                    ? lastResult.output()
                    : output != null ? output : suggestedOutput();
            Path folder = target.toAbsolutePath().getParent();
            if (folder == null || !Files.isDirectory(folder)) {
                log("no output folder yet");
                return;
            }
            try {
                Desktop.getDesktop().open(folder.toFile());
            } catch (Exception e) {
                log("could not open the folder: " + e.getMessage());
            }
        }

        private void copyMappingPath() {
            if (lastResult == null) {
                return;
            }
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(lastResult.mappingFile().toString()), null);
            log("mapping path copied: " + lastResult.mappingFile());
        }

        // -------------------------------------------------------------- helpers

        private void installDropTarget(Component component) {
            new DropTarget(component, DnDConstants.ACTION_COPY, new DropTargetAdapter() {
                @Override
                public void drop(DropTargetDropEvent event) {
                    try {
                        event.acceptDrop(DnDConstants.ACTION_COPY);
                        @SuppressWarnings("unchecked")
                        List<File> files = (List<File>) event.getTransferable()
                                .getTransferData(DataFlavor.javaFileListFlavor);
                        event.dropComplete(true);
                        if (!files.isEmpty()) {
                            Path dropped = files.get(0).toPath();
                            SwingUtilities.invokeLater(() -> loadInput(dropped));
                        }
                    } catch (Exception e) {
                        event.dropComplete(false);
                        log("drop failed: " + e.getMessage());
                    }
                }
            });
        }

        private void restorePrefs() {
            if (prefs == null) {
                return;
            }
            seedField.setText(prefs.get("seed", "0"));
            int layer = prefs.getInt("layer", 1);
            if (layer == 0) {
                layerOff.setSelected(true);
            } else if (layer == 2) {
                layer2.setSelected(true);
            } else {
                layer1.setSelected(true);
            }
        }

        private void savePrefs() {
            if (prefs == null) {
                return;
            }
            prefs.put("seed", seedField.getText().trim());
            prefs.putInt("layer", selectedLayer().id());
        }

        private void log(String message) {
            SwingUtilities.invokeLater(() -> {
                if (!logPanel.isVisible()) {
                    logPanel.setVisible(true);
                    logToggle.setText("\u25BE Log");
                    revalidate();
                }
                logArea.append(message + "\n");
                logArea.setCaretPosition(logArea.getDocument().getLength());
            });
        }
    }
}
