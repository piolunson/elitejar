package dev.elitejar.gui;

import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

public final class GuiMain {

    private GuiMain() {
    }

    public static void launch() {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Brak środowiska graficznego. Użyj CLI:");
            System.err.println("  java -jar elitejar.jar -file mod.jar");
            System.exit(2);
        }
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }

    private static final class MainFrame extends JFrame {

        private final JTextField inputField = new JTextField(34);
        private final JTextField outputField = new JTextField(34);
        private final JTextField seedField = new JTextField("0", 6);
        private final JCheckBox autodetectBox = new JCheckBox("Autodetekcja keep z metadanych", true);
        private final JCheckBox dryRunBox = new JCheckBox("Dry-run (nie zapisuj)", false);
        private final JTextArea keepArea = new JTextArea(6, 34);
        private final JTextArea renameArea = new JTextArea(3, 34);
        private final JTextArea logArea = new JTextArea(12, 70);
        private final JButton runButton = new JButton("Obfuskuj");

        MainFrame() {
            super("εlitεjαr 0.0.0");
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

            root.add(row("Wejście: ", inputField, button("Przeglądaj", this::chooseInput)));
            root.add(row("Wyjście: ", outputField, button("Zapisz jako", this::chooseOutput)));
            root.add(row("Seed: ", seedField, Box.createHorizontalGlue()));

            JPanel checks = new JPanel();
            checks.setLayout(new BoxLayout(checks, BoxLayout.X_AXIS));
            checks.add(autodetectBox);
            checks.add(Box.createHorizontalStrut(12));
            checks.add(dryRunBox);
            checks.add(Box.createHorizontalGlue());
            checks.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
            root.add(checks);

            root.add(titled("Keep — globy lub nazwy klas do zachowania", keepArea, 120));
            root.add(titled("Rename — globy klas do wymuszonego rename", renameArea, 70));

            JPanel actions = new JPanel();
            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            actions.add(runButton);
            actions.add(Box.createHorizontalGlue());
            actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            root.add(actions);

            logArea.setEditable(false);
            logArea.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
            root.add(titled("Log", logArea, 240));

            runButton.addActionListener(this::runObfuscation);
            return root;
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
            chooser.setFileFilter(new FileNameExtensionFilter("Pliki JAR", "jar"));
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
                    log("wykryto " + keeps.size() + " klas do zachowania:");
                    keeps.forEach((name, reason) -> log("  " + name.replace('/', '.') + "  (" + reason + ")"));
                    if (keepArea.getText().isBlank()) {
                        StringBuilder text = new StringBuilder();
                        keeps.keySet().forEach(name -> text.append(name.replace('/', '.')).append('\n'));
                        SwingUtilities.invokeLater(() -> keepArea.setText(text.toString()));
                    }
                } catch (Exception e) {
                    log("nie udało się wykryć keep: " + e.getMessage());
                }
            }, "detect-keeps").start();
        }

        private void runObfuscation(ActionEvent event) {
            String input = inputField.getText().trim();
            if (input.isEmpty()) {
                log("podaj plik wejściowy");
                return;
            }

            ObfuscatorOptions options = new ObfuscatorOptions();
            options.input = Path.of(input);
            options.output = outputField.getText().isBlank() ? null : Path.of(outputField.getText().trim());
            options.autodetect = autodetectBox.isSelected();
            options.dryRun = dryRunBox.isSelected();
            options.verbose = true;
            options.log = this::log;

            try {
                options.seed = Long.parseLong(seedField.getText().trim());
            } catch (NumberFormatException e) {
                log("seed musi być liczbą");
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
                    result.warnings().forEach(warning -> log("uwaga: " + warning));
                    log("gotowe — klas: " + result.classCount()
                            + ", przemianowanych: " + result.renamedCount());
                    if (result.wroteFiles()) {
                        log("wyjście: " + result.output());
                        log("mapping: " + result.mappingFile());
                    } else {
                        log("dry-run: nic nie zapisano");
                    }
                } catch (Exception e) {
                    log("błąd: " + e.getMessage());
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
