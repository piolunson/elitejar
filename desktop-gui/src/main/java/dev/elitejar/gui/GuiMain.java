package dev.elitejar.gui;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class GuiMain {

    private GuiMain() {
    }

    public static void launch() {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("No graphical environment available. Use the CLI:");
            System.err.println("  java -jar elitejar.jar -file mod.jar");
            System.exit(2);
        }
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }

    private static final class MainFrame extends JFrame {

        private final JTextField inputField = new JTextField(34);
        private final JTextField outputField = new JTextField(34);
        private final JTextField seedField = new JTextField("0", 6);
        private final JCheckBox autodetectBox = new JCheckBox("Autodetect keep rules from mod metadata", true);
        private final JCheckBox dryRunBox = new JCheckBox("Dry run (write nothing)", false);
        private final JRadioButton layerOff = new JRadioButton("Off - keep the original packages");
        private final JRadioButton layer1 = new JRadioButton(
                "Layer 1 - SHA-256 package paths", true);
        private final JRadioButton layer2 = new JRadioButton(
                "Layer 2 - SHA-256 of each class file (real hash names)");
        private final JTextArea keepArea = new JTextArea(6, 34);
        private final JTextArea renameArea = new JTextArea(3, 34);
        private final JTextArea logArea = new JTextArea(12, 70);
        private final JButton runButton = new JButton("Obfuscate");

        MainFrame() {
            super("εlitεjαr 0.0.4");
            setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            setContentPane(buildContent());
            pack();
            setMinimumSize(getPreferredSize());
            setLocationRelativeTo(null);
        }

        private JPanel buildContent() {
            JPanel root = new JPanel();
            root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
            root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            root.add(row("Input:  ", inputField, button("Browse", this::chooseInput)));
            root.add(row("Output: ", outputField, button("Save as", this::chooseOutput)));
            root.add(row("Seed:   ", seedField, Box.createHorizontalGlue()));

            JPanel checks = new JPanel();
            checks.setLayout(new BoxLayout(checks, BoxLayout.X_AXIS));
            checks.add(autodetectBox);
            checks.add(Box.createHorizontalStrut(12));
            checks.add(dryRunBox);
            checks.add(Box.createHorizontalGlue());
            checks.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
            root.add(checks);
            root.add(layerPanel());

            root.add(titled("Keep - globs or class names that must keep their names", keepArea, 120));
            root.add(titled("Rename - globs of classes to rename anyway", renameArea, 70));

            JPanel actions = new JPanel();
            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            actions.add(runButton);
            actions.add(Box.createHorizontalGlue());
            actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            root.add(actions);

            logArea.setEditable(false);
            logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            root.add(titled("Log", logArea, 240));

            runButton.addActionListener(this::runObfuscation);
            return root;
        }

        private JPanel layerPanel() {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createTitledBorder("Class encryption"));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : List.of(layerOff, layer1, layer2)) {
                group.add(radio);
                panel.add(radio);
            }
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
            return panel;
        }

        private JPanel row(String label, javax.swing.JComponent field, java.awt.Component tail) {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
            panel.add(new JLabel(label));
            panel.add(field);
            panel.add(tail);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            return panel;
        }

        private JPanel titled(String title, JTextArea area, int height) {
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createTitledBorder(title));
            panel.add(new JScrollPane(area));
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
            return panel;
        }

        private JButton button(String text, Consumer<ActionEvent> action) {
            JButton button = new JButton(text);
            button.addActionListener(action::accept);
            return button;
        }

        private void chooseInput(ActionEvent event) {
            Path selected = chooseFile(true);
            if (selected == null) {
                return;
            }
            inputField.setText(selected.toString());
            if (outputField.getText().isBlank()) {
                String fileName = selected.getFileName().toString();
                String base = fileName.endsWith(".jar")
                        ? fileName.substring(0, fileName.length() - 4)
                        : fileName;
                outputField.setText(selected.resolveSibling(base + "-obf.jar").toString());
            }
            detectKeeps(selected);
        }

        private void chooseOutput(ActionEvent event) {
            Path selected = chooseFile(false);
            if (selected != null) {
                outputField.setText(selected.toString());
            }
        }

        private Path chooseFile(boolean open) {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("JAR archives", "jar"));
            int result = open
                    ? chooser.showOpenDialog(this)
                    : chooser.showSaveDialog(this);
            return result == JFileChooser.APPROVE_OPTION
                    ? chooser.getSelectedFile().toPath()
                    : null;
        }

        private void detectKeeps(Path jar) {
            new Thread(() -> {
                try {
                    Map<String, String> keeps = Obfuscator.detectKeeps(jar);
                    log("detected " + keeps.size() + " classes to keep:");
                    keeps.forEach((name, reason) -> log("  " + name.replace('/', '.') + "  (" + reason + ")"));
                    if (keepArea.getText().isBlank()) {
                        StringBuilder text = new StringBuilder();
                        keeps.keySet().forEach(name -> text.append(name.replace('/', '.')).append('\n'));
                        SwingUtilities.invokeLater(() -> keepArea.setText(text.toString()));
                    }
                } catch (Exception e) {
                    log("could not detect keep rules: " + e.getMessage());
                }
            }, "detect-keeps").start();
        }

        private void runObfuscation(ActionEvent event) {
            String input = inputField.getText().trim();
            if (input.isEmpty()) {
                log("choose an input file first");
                return;
            }

            ObfuscatorOptions options = new ObfuscatorOptions();
            options.input = Path.of(input);
            options.output = outputField.getText().isBlank() ? null : Path.of(outputField.getText().trim());
            options.autodetect = autodetectBox.isSelected();
            options.layer = layerOff.isSelected() ? ClassLayer.OFF
                    : layer2.isSelected() ? ClassLayer.LAYER_2 : ClassLayer.LAYER_1;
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

            runButton.setEnabled(false);
            new Thread(() -> {
                try {
                    ObfuscationResult result = Obfuscator.run(options);
                    result.warnings().forEach(warning -> log("warning: " + warning));
                    log("done - classes: " + result.classCount()
                            + ", renamed: " + result.renamedCount());
                    if (result.wroteFiles()) {
                        log("output:  " + result.output());
                        log("mapping: " + result.mappingFile());
                    } else {
                        log("dry run: nothing written");
                    }
                } catch (Exception e) {
                    log("error: " + e.getMessage());
                } finally {
                    SwingUtilities.invokeLater(() -> runButton.setEnabled(true));
                }
            }, "obfuscate").start();
        }

        private void log(String message) {
            SwingUtilities.invokeLater(() -> {
                logArea.append(message + "\n");
                logArea.setCaretPosition(logArea.getDocument().getLength());
            });
        }
    }
}
