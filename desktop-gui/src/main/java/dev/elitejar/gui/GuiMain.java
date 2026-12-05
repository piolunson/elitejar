package dev.elitejar.gui;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.EnumLayer;
import dev.elitejar.core.HelpText;
import dev.elitejar.core.JunkLayer;
import dev.elitejar.core.KeyMode;
import dev.elitejar.core.MathLayer;
import dev.elitejar.core.MemberLayer;
import dev.elitejar.core.ModProfile;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;
import dev.elitejar.core.StringLayer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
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
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/**
 * Desktop window with four tabs: the run itself, the full log, themes (colours and fonts) and
 * a trilingual help page.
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

        private static final String CARD = "elitejar.card";
        private static final String MUTED = "elitejar.muted";
        private static final String ACCENT = "elitejar.accent";
        private static final String FONT = "elitejar.font";

        // theme
        private Color background = new Color(0xFFFFFF);
        private Color surface = new Color(0xF6F8FB);
        private Color textColor = new Color(0x111827);
        private Color mutedColor = new Color(0x6B7280);
        private Color accentColor = new Color(0x0F766E);
        private String fontFamily = Font.SANS_SERIF;
        private int fontSize = 13;

        // shell
        private final JTabbedPane tabs = new JTabbedPane();
        private final JButton runButton = new JButton("Obfuscate");
        private final JProgressBar progress = new JProgressBar();
        private final JLabel status = new JLabel("Pick a mod jar to start");

        // main tab
        private final JLabel dropTitle = new JLabel("Drop a mod jar here");
        private final JLabel dropHint = new JLabel("or click to choose a file");
        private final JLabel modName = new JLabel("No jar selected");
        private final JLabel modDetails = new JLabel(" ");
        private final JLabel outputLabel = new JLabel(" ");
        private final JTextField seedField = new JTextField("0", 8);
        private final JTextField yarnField = new JTextField(24);
        private final JCheckBox autodetectBox =
                new JCheckBox("Autodetect keep rules from mod metadata", true);
        private final JCheckBox dryRunBox = new JCheckBox("Dry run (write nothing)");
        private final JTextArea keepArea = new JTextArea(4, 40);
        private final JTextArea renameArea = new JTextArea(2, 40);
        private final JRadioButton layerOff = new JRadioButton(
                "<html><b>Off</b> - original packages, only class names change</html>");
        private final JRadioButton layer1 = new JRadioButton(
                "<html><b>Layer 1 - quick</b> - short names + SHA-256 package paths</html>", true);
        private final JRadioButton layer2 = new JRadioButton(
                "<html><b>Layer 2 - strongest</b> - the class name is the SHA-256 of its bytes"
                        + "</html>");
        private final JRadioButton stringOff = new JRadioButton(
                "<html><b>Off</b> - leave every string readable</html>");
        private final JRadioButton stringLight = new JRadioButton(
                "<html><b>Light</b> - one key per payload, Base64</html>");
        private final JRadioButton stringStrong = new JRadioButton(
                "<html><b>Strong</b> - the key follows the character index</html>", true);
        private final JRadioButton stringInsane = new JRadioButton(
                "<html><b>Insane</b> - two key stages and a reversed payload</html>");
        private final JRadioButton mathOff = new JRadioButton(
                "<html><b>Off</b> - leave every number readable</html>");
        private final JRadioButton mathLight = new JRadioButton(
                "<html><b>Light</b> - two-operand expressions such as <b>a ^ b</b></html>");
        private final JRadioButton mathStrong = new JRadioButton(
                "<html><b>Strong</b> - three-operand expressions such as <b>a * b + c</b>"
                        + "</html>", true);
        private final JRadioButton mathInsane = new JRadioButton(
                "<html><b>Insane</b> - nested four-operand expressions</html>");
        private final JCheckBox mathPinBox = new JCheckBox("PIN code", false);
        private final JTextField mathPinField = new JTextField(14);
        private final JRadioButton junkOff = new JRadioButton(
                "<html><b>Off</b> - no junk code</html>");
        private final JRadioButton junkLight = new JRadioButton(
                "<html><b>Light</b> - one junk block per method</html>");
        private final JRadioButton junkStrong = new JRadioButton(
                "<html><b>Strong</b> - two junk blocks per method</html>", true);
        private final JRadioButton junkInsane = new JRadioButton(
                "<html><b>Insane</b> - four junk blocks per method</html>");
        private final JRadioButton methodOff = new JRadioButton(
                "<html><b>Off</b> - method names stay readable</html>", true);
        private final JRadioButton methodSafe = new JRadioButton(
                "<html><b>Safe</b> - private methods only</html>");
        private final JRadioButton methodFull = new JRadioButton(
                "<html><b>Full</b> - every method whose hierarchy is known</html>");
        private final JRadioButton fieldOff = new JRadioButton(
                "<html><b>Off</b> - field names stay readable</html>", true);
        private final JRadioButton fieldSafe = new JRadioButton(
                "<html><b>Safe</b> - private fields only</html>");
        private final JRadioButton fieldFull = new JRadioButton(
                "<html><b>Full</b> - every field of a renamed class</html>");
        private final JRadioButton enumOff = new JRadioButton(
                "<html><b>Off</b> - enum constant names stay readable</html>", true);
        private final JRadioButton enumSafe = new JRadioButton(
                "<html><b>Safe</b> - constants of renamed enums only</html>");
        private final JRadioButton enumFull = new JRadioButton(
                "<html><b>Full</b> - constants of every enum in the jar</html>");
        private final JTextArea keepMembersArea = new JTextArea(2, 40);
        private final JComboBox<KeyMode> keyModeBox = new JComboBox<>(KeyMode.values());
        private final JSpinner groupSpinner =
                new JSpinner(new SpinnerNumberModel(8, 1, 256, 1));
        private final JButton advancedToggle = new JButton("\u25B8 Advanced");
        private final JPanel advancedPanel = new JPanel();
        private final JPanel resultPanel = new JPanel();
        private final JLabel resultLabel = new JLabel(" ");
        private final JButton openFolderButton = new JButton("Open folder");
        private final JButton copyMappingButton = new JButton("Copy mapping path");

        // logs tab
        private final JTextArea logArea = new JTextArea(18, 90);
        private final JCheckBox autoScroll = new JCheckBox("Scroll with new lines", true);

        // themes tab
        private final JButton backgroundSwatch = new JButton("Background");
        private final JButton surfaceSwatch = new JButton("Cards");
        private final JButton textSwatch = new JButton("Text");
        private final JButton accentSwatch = new JButton("Accent");
        private final JComboBox<String> fontChooser = new JComboBox<>();
        private final JSpinner fontSizer = new JSpinner(new SpinnerNumberModel(13, 9, 28, 1));

        // help tab
        private final JComboBox<String> helpLanguage = new JComboBox<>();
        private final JEditorPane helpPane = new JEditorPane("text/html", "");

        private final ExecutorService worker = Executors.newSingleThreadExecutor();

        private Path input;
        private Path output;
        private ObfuscationResult lastResult;
        private Preferences prefs;

        MainFrame() {
            super("\u03B5lit\u03B5j\u03B1r 0.3.3");
            loadPrefs();
            setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    worker.shutdownNow();
                }
            });
            setContentPane(buildContent());
            applyWindowIcon();
            applyTheme();
            restoreRunPrefs();
            setMinimumSize(new Dimension(760, 600));
            setSize(900, 780);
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
            tags();
            tabs.addTab("Main", mainTab());
            tabs.addTab("Logs", logsTab());
            tabs.addTab("Themes", themesTab());
            tabs.addTab("Help", helpTab());
            tabs.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));
            content.add(tabs, BorderLayout.CENTER);
            content.add(actionBar(), BorderLayout.SOUTH);
            installDropTarget(content);
            return content;
        }

        private void tags() {
            dropTitle.putClientProperty(FONT, "title");
            modName.putClientProperty(FONT, "title");
            status.putClientProperty(FONT, "title");
            dropHint.putClientProperty(MUTED, Boolean.TRUE);
            modDetails.putClientProperty(MUTED, Boolean.TRUE);
            outputLabel.putClientProperty(MUTED, Boolean.TRUE);
            advancedToggle.putClientProperty(ACCENT, Boolean.TRUE);
            advancedToggle.putClientProperty(FONT, "small");
            autoScroll.putClientProperty(MUTED, Boolean.TRUE);
            helpLanguage.putClientProperty(FONT, "small");
            helpPane.putClientProperty(FONT, "html");
        }

        private JPanel mainTab() {
            JPanel body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setBorder(BorderFactory.createEmptyBorder(16, 18, 18, 18));

            JLabel brand = new JLabel("\u03B5lit\u03B5j\u03B1r");
            brand.setFont(brand.getFont().deriveFont(Font.BOLD, 26f));
            brand.putClientProperty(FONT, "brand");
            addLeft(body, brand, 0);

            JLabel tagline = new JLabel("Class + member + string + math + junk obfuscator for Fabric "
                    + "mods \u00B7 0.3.3");
            tagline.putClientProperty(MUTED, Boolean.TRUE);
            addLeft(body, tagline, 12);

            addLeft(body, dropZone(), 12);
            addLeft(body, summaryPanel(), 14);
            addLeft(body, classPanel(), 12);
            addLeft(body, stringPanel(), 10);
            addLeft(body, mathPanel(), 10);
            addLeft(body, junkPanel(), 10);
            addLeft(body, methodPanel(), 10);
            addLeft(body, fieldPanel(), 10);
            addLeft(body, enumPanel(), 10);
            addLeft(body, outputRow(), 12);
            addLeft(body, advancedSection(), 8);
            addLeft(body, resultPanel(), 8);

            JScrollPane scroll = new JScrollPane(body);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            installDropTarget(body);
            return wrapTab(scroll);
        }

        private JPanel wrapTab(JComponent component) {
            JPanel panel = new JPanel(new BorderLayout());
            panel.setBorder(BorderFactory.createEmptyBorder());
            panel.add(component, BorderLayout.CENTER);
            return panel;
        }

        private JPanel logsTab() {
            JPanel panel = new JPanel(new BorderLayout(0, 8));
            panel.setBorder(BorderFactory.createEmptyBorder(14, 16, 16, 16));

            JPanel actions = new JPanel();
            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            JButton copy = new JButton("Copy log");
            copy.addActionListener(event -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(logArea.getText()), null));
            JButton clear = new JButton("Clear");
            clear.addActionListener(event -> logArea.setText(""));
            actions.add(copy);
            actions.add(Box.createHorizontalStrut(8));
            actions.add(clear);
            actions.add(Box.createHorizontalStrut(16));
            actions.add(autoScroll);
            actions.add(Box.createHorizontalGlue());
            panel.add(actions, BorderLayout.NORTH);

            logArea.setEditable(false);
            logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            logArea.putClientProperty(FONT, "mono");
            JScrollPane scroll = new JScrollPane(logArea);
            scroll.setBorder(BorderFactory.createLineBorder(mutedColor));
            panel.add(scroll, BorderLayout.CENTER);
            return panel;
        }

        private JPanel themesTab() {
            JPanel body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setBorder(BorderFactory.createEmptyBorder(16, 18, 18, 18));

            JLabel title = new JLabel("Colours");
            title.putClientProperty(FONT, "title");
            addLeft(body, title, 0);

            JLabel hint = new JLabel("Every change applies immediately and is remembered.");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            addLeft(body, hint, 10);

            JPanel presets = new JPanel();
            presets.setLayout(new BoxLayout(presets, BoxLayout.X_AXIS));
            JButton light = new JButton("Light");
            light.addActionListener(event -> preset(new Color(0xFFFFFF), new Color(0xF6F8FB),
                    new Color(0x111827), new Color(0x0F766E)));
            JButton dark = new JButton("Dark");
            dark.addActionListener(event -> preset(new Color(0x0B0D12), new Color(0x141A24),
                    new Color(0xE9EDF5), new Color(0x2DD4BF)));
            JButton slate = new JButton("Slate");
            slate.addActionListener(event -> preset(new Color(0x1E293B), new Color(0x273449),
                    new Color(0xF1F5F9), new Color(0x60A5FA)));
            presets.add(light);
            presets.add(Box.createHorizontalStrut(8));
            presets.add(dark);
            presets.add(Box.createHorizontalStrut(8));
            presets.add(slate);
            presets.add(Box.createHorizontalGlue());
            addLeft(body, presets, 14);

            addLeft(body, colorRow("Background", backgroundSwatch, "Background colour",
                    value -> background = value), 14);
            addLeft(body, colorRow("Cards", surfaceSwatch, "Card colour",
                    value -> surface = value), 8);
            addLeft(body, colorRow("Text", textSwatch, "Text colour",
                    value -> textColor = value), 8);
            addLeft(body, colorRow("Accent", accentSwatch, "Accent colour",
                    value -> accentColor = value), 8);

            JLabel fontTitle = new JLabel("Font");
            fontTitle.putClientProperty(FONT, "title");
            addLeft(body, fontTitle, 22);

            JPanel fontRow = new JPanel();
            fontRow.setLayout(new BoxLayout(fontRow, BoxLayout.X_AXIS));
            fontRow.add(new JLabel("Family "));
            populateFonts();
            fontChooser.setMaximumSize(new Dimension(280, 28));
            fontChooser.addActionListener(event -> {
                Object selected = fontChooser.getSelectedItem();
                if (selected != null) {
                    fontFamily = selected.toString();
                    applyTheme();
                    savePrefs();
                }
            });
            fontRow.add(fontChooser);
            fontRow.add(Box.createHorizontalStrut(18));
            fontRow.add(new JLabel("Size "));
            fontSizer.addChangeListener(event -> {
                fontSize = (Integer) fontSizer.getValue();
                applyTheme();
                savePrefs();
            });
            fontRow.add(fontSizer);
            fontRow.add(Box.createHorizontalGlue());
            fontRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            addLeft(body, fontRow, 10);

            JPanel resetRow = new JPanel();
            resetRow.setLayout(new BoxLayout(resetRow, BoxLayout.X_AXIS));
            JButton reset = new JButton("Reset");
            reset.addActionListener(event -> preset(new Color(0xFFFFFF), new Color(0xF6F8FB),
                    new Color(0x111827), new Color(0x0F766E)));
            resetRow.add(reset);
            resetRow.add(Box.createHorizontalGlue());
            addLeft(body, resetRow, 20);

            JScrollPane scroll = new JScrollPane(body);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            return wrapTab(scroll);
        }

        private void populateFonts() {
            String[] available =
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
            List<String> families = new ArrayList<>();
            if (available.length == 0) {
                families.addAll(Arrays.asList(Font.SANS_SERIF, Font.SERIF, Font.MONOSPACED,
                        Font.DIALOG));
            } else {
                families.addAll(Arrays.asList(available));
            }
            if (!families.contains(fontFamily)) {
                families.add(0, fontFamily);
            }
            for (String family : families) {
                fontChooser.addItem(family);
            }
            fontChooser.setSelectedItem(fontFamily);
        }

        private JPanel colorRow(String label, JButton swatch, String title,
                                Consumer<Color> setter) {
            JPanel row = new JPanel();
            row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
            JLabel name = new JLabel(label);
            name.setPreferredSize(new Dimension(130, 26));
            name.setMaximumSize(new Dimension(130, 26));
            row.add(name);

            swatch.setPreferredSize(new Dimension(150, 30));
            swatch.setMaximumSize(new Dimension(150, 30));
            swatch.setOpaque(true);
            swatch.setContentAreaFilled(true);
            swatch.setFocusPainted(false);
            swatch.addActionListener(event -> {
                Color picked = JColorChooser.showDialog(this, title, swatch.getBackground());
                if (picked != null) {
                    setter.accept(picked);
                    applyTheme();
                    savePrefs();
                }
            });
            row.add(swatch);
            row.add(Box.createHorizontalGlue());
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            return row;
        }

        private JPanel helpTab() {
            JPanel panel = new JPanel(new BorderLayout(0, 10));
            panel.setBorder(BorderFactory.createEmptyBorder(14, 16, 16, 16));

            JPanel languageRow = new JPanel();
            languageRow.setLayout(new BoxLayout(languageRow, BoxLayout.X_AXIS));
            languageRow.add(new JLabel("Language "));
            for (String language : HelpText.LANGUAGES) {
                helpLanguage.addItem(language);
            }
            helpLanguage.addActionListener(event -> {
                helpPane.setText(HelpText.html(
                        HelpText.languageId(helpLanguage.getSelectedIndex())));
                helpPane.setCaretPosition(0);
            });
            languageRow.add(helpLanguage);
            languageRow.add(Box.createHorizontalGlue());
            panel.add(languageRow, BorderLayout.NORTH);

            helpPane.setEditable(false);
            helpPane.setContentType("text/html");
            helpPane.setText(HelpText.html("en"));
            helpPane.setCaretPosition(0);
            JScrollPane scroll = new JScrollPane(helpPane);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            panel.add(scroll, BorderLayout.CENTER);
            return panel;
        }

        private JPanel dropZone() {
            JPanel card = cardPanel();
            card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
            card.setBackground(surface);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xC7CDD6), 1, true),
                    BorderFactory.createEmptyBorder(18, 18, 18, 18)));
            dropTitle.setFont(dropTitle.getFont().deriveFont(Font.BOLD, 16f));
            dropTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
            dropHint.setAlignmentX(Component.CENTER_ALIGNMENT);
            card.add(dropTitle);
            card.add(Box.createVerticalStrut(4));
            card.add(dropHint);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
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
            panel.add(modName);
            panel.add(Box.createVerticalStrut(2));
            panel.add(modDetails);
            return panel;
        }

        private JPanel classPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder("Stages 1-3 \u00B7 class encryption")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(layerOff, layer1, layer2)) {
                group.add(radio);
                panel.add(radio);
            }
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 116));
            return panel;
        }

        private JPanel stringPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 4 \u00B7 string encryption")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(stringOff, stringLight, stringStrong,
                    stringInsane)) {
                group.add(radio);
                panel.add(radio);
            }

            JPanel keyRow = new JPanel();
            keyRow.setLayout(new BoxLayout(keyRow, BoxLayout.X_AXIS));
            keyRow.add(new JLabel("Key mode "));
            keyModeBox.setMaximumSize(new Dimension(340, 28));
            keyRow.add(keyModeBox);
            keyRow.add(Box.createHorizontalGlue());
            keyRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            panel.add(Box.createVerticalStrut(4));
            panel.add(keyRow);

            JPanel groupRow = new JPanel();
            groupRow.setLayout(new BoxLayout(groupRow, BoxLayout.X_AXIS));
            groupRow.add(new JLabel("Files per decryptor "));
            groupRow.add(groupSpinner);
            groupRow.add(Box.createHorizontalStrut(14));
            JLabel hint = new JLabel("every group gets its own decryptor in its own hashed package");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            groupRow.add(hint);
            groupRow.add(Box.createHorizontalGlue());
            groupRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            panel.add(groupRow);

            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 210));
            return panel;
        }

        private JPanel mathPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 5 \u00B7 math encryption")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(mathOff, mathLight, mathStrong, mathInsane)) {
                group.add(radio);
                panel.add(radio);
            }
            JLabel hint = new JLabel("int and long constants become an equivalent arithmetic "
                    + "expression; float and double stay as they are");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            panel.add(hint);

            JPanel pinRow = new JPanel();
            pinRow.setLayout(new BoxLayout(pinRow, BoxLayout.X_AXIS));
            pinRow.add(mathPinBox);
            pinRow.add(Box.createHorizontalStrut(6));
            mathPinField.setToolTipText("code used to derive math operands");
            mathPinField.setEnabled(false);
            pinRow.add(mathPinField);
            pinRow.add(Box.createHorizontalStrut(10));
            JLabel pinHint = new JLabel("optional: operands = code + number/file/project size");
            pinHint.putClientProperty(MUTED, Boolean.TRUE);
            pinRow.add(pinHint);
            pinRow.add(Box.createHorizontalGlue());
            pinRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            mathPinBox.addActionListener(event ->
                    mathPinField.setEnabled(mathPinBox.isSelected()));
            panel.add(Box.createVerticalStrut(4));
            panel.add(pinRow);

            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 214));
            return panel;
        }

        private JPanel junkPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 6 \u00B7 junk code")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(junkOff, junkLight, junkStrong, junkInsane)) {
                group.add(radio);
                panel.add(radio);
            }
            JLabel hint = new JLabel("dead arithmetic at the start of every method; it never "
                    + "branches, allocates or touches a local");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            panel.add(hint);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 172));
            return panel;
        }

        private JPanel methodPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 7 \u00B7 method names")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(methodOff, methodSafe, methodFull)) {
                group.add(radio);
                panel.add(radio);
            }
            JLabel hint = new JLabel("safe renames private methods; full also renames methods whose "
                    + "whole hierarchy is in the jar");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            panel.add(hint);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 158));
            return panel;
        }

        private JPanel fieldPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 8 \u00B7 field names")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(fieldOff, fieldSafe, fieldFull)) {
                group.add(radio);
                panel.add(radio);
            }
            JLabel hint = new JLabel("enum constants, serialVersionUID and access widener fields "
                    + "keep their names");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            panel.add(hint);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 158));
            return panel;
        }

        private JPanel enumPanel() {
            JPanel panel = cardPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xE2E6EC)),
                    BorderFactory.createTitledBorder(
                            "Stage 9 \u00B7 enum constants")));
            ButtonGroup group = new ButtonGroup();
            for (JRadioButton radio : Arrays.asList(enumOff, enumSafe, enumFull)) {
                group.add(radio);
                panel.add(radio);
            }
            JLabel hint = new JLabel("constant fields get opaque names; name(), valueOf() and "
                    + "ordinal() keep working");
            hint.putClientProperty(MUTED, Boolean.TRUE);
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            panel.add(hint);
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 158));
            return panel;
        }

        private JPanel outputRow() {
            JPanel row = new JPanel();
            row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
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
            advancedToggle.addActionListener(event -> {
                boolean show = !advancedPanel.isVisible();
                advancedPanel.setVisible(show);
                advancedToggle.setText((show ? "\u25BE " : "\u25B8 ") + "Advanced");
                revalidate();
                repaint();
            });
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

            JPanel yarnRow = new JPanel();
            yarnRow.setLayout(new BoxLayout(yarnRow, BoxLayout.X_AXIS));
            yarnRow.add(new JLabel("Yarn mappings "));
            yarnField.setToolTipText("Optional: a Yarn -v2 jar or a mappings.tiny file. "
                    + "Minecraft classes and members the mappings know keep their names.");
            yarnRow.add(yarnField);
            yarnRow.add(Box.createHorizontalStrut(8));
            JButton yarnBrowse = new JButton("Browse\u2026");
            yarnBrowse.addActionListener(event -> chooseYarn());
            yarnRow.add(yarnBrowse);
            yarnRow.add(Box.createHorizontalGlue());
            yarnRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            advancedPanel.add(yarnRow);
            advancedPanel.add(Box.createVerticalStrut(6));

            advancedPanel.add(titled("Keep - globs or class names that must keep their names",
                    keepArea, 96));
            advancedPanel.add(titled("Rename - globs of classes to rename anyway",
                    renameArea, 62));
            advancedPanel.add(titled("Keep members - owner#name, one per line",
                    keepMembersArea, 62));

            section.add(advancedPanel);
            return section;
        }

        private JPanel resultPanel() {
            resultPanel.setLayout(new BoxLayout(resultPanel, BoxLayout.Y_AXIS));
            resultPanel.setBorder(BorderFactory.createTitledBorder("Result"));
            resultPanel.putClientProperty(CARD, Boolean.TRUE);
            resultPanel.setBackground(surface);
            resultPanel.setVisible(false);
            resultLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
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
            resultPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 118));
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
            runButton.putClientProperty(FONT, "button");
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

        private JPanel cardPanel() {
            JPanel panel = new JPanel();
            panel.putClientProperty(CARD, Boolean.TRUE);
            panel.setBackground(surface);
            panel.setOpaque(true);
            return panel;
        }

        private void addLeft(JPanel parent, Component child, int gap) {
            if (child instanceof JComponent) {
                JComponent component = (JComponent) child;
                component.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            parent.add(child);
            if (gap > 0) {
                parent.add(Box.createVerticalStrut(gap));
            }
        }

        // ------------------------------------------------------------- theme

        private void preset(Color bg, Color card, Color text, Color accent) {
            background = bg;
            surface = card;
            textColor = text;
            accentColor = accent;
            mutedColor = blend(text, bg, 0.45);
            applyTheme();
            savePrefs();
        }

        private static Color blend(Color first, Color second, double ratio) {
            double inverse = 1 - ratio;
            return new Color(
                    (int) Math.round(first.getRed() * ratio + second.getRed() * inverse),
                    (int) Math.round(first.getGreen() * ratio + second.getGreen() * inverse),
                    (int) Math.round(first.getBlue() * ratio + second.getBlue() * inverse));
        }

        private static Color contrast(Color color) {
            double luminance = (0.299 * color.getRed() + 0.587 * color.getGreen()
                    + 0.114 * color.getBlue()) / 255.0;
            return luminance > 0.55 ? Color.BLACK : Color.WHITE;
        }

        private void applyTheme() {
            getContentPane().setBackground(background);
            tabs.setBackground(background);
            tabs.setForeground(textColor);
            paint(getContentPane());
            restyle(getContentPane());
            paintSwatches();
            getContentPane().revalidate();
            getContentPane().repaint();
        }

        private void paintSwatches() {
            for (JButton swatch : Arrays.asList(backgroundSwatch, surfaceSwatch, textSwatch,
                    accentSwatch)) {
                swatch.setOpaque(true);
                swatch.setContentAreaFilled(true);
                swatch.setForeground(contrast(swatch.getBackground()));
            }
            backgroundSwatch.setBackground(background);
            surfaceSwatch.setBackground(surface);
            textSwatch.setBackground(textColor);
            accentSwatch.setBackground(accentColor);
            runButton.setBackground(accentColor);
            runButton.setForeground(contrast(accentColor));
        }

        private void paint(Component component) {
            if (component instanceof JComponent) {
                JComponent jc = (JComponent) component;
                boolean card = Boolean.TRUE.equals(jc.getClientProperty(CARD));
                if (component instanceof JPanel) {
                    JPanel panel = (JPanel) component;
                    panel.setBackground(card ? surface : background);
                    panel.setOpaque(true);
                }
                if (component instanceof JScrollPane) {
                    JScrollPane scroll = (JScrollPane) component;
                    scroll.setBackground(card ? surface : background);
                    scroll.getViewport().setBackground(card ? surface : background);
                }
                if (component instanceof JTextArea) {
                    JTextArea area = (JTextArea) component;
                    area.setBackground(card ? surface : background);
                    area.setForeground(textColor);
                    area.setCaretColor(textColor);
                }
                if (component instanceof JTextField) {
                    JTextField field = (JTextField) component;
                    field.setBackground(card ? surface : background);
                    field.setForeground(textColor);
                    field.setCaretColor(textColor);
                }
                if (component instanceof JEditorPane) {
                    JEditorPane pane = (JEditorPane) component;
                    pane.setBackground(background);
                    pane.setForeground(textColor);
                }
                if (component instanceof JLabel) {
                    JLabel label = (JLabel) component;
                    label.setForeground(Boolean.TRUE.equals(label.getClientProperty(MUTED))
                            ? mutedColor : textColor);
                }
                if (component instanceof JRadioButton || component instanceof JCheckBox
                        || component instanceof JComboBox<?> || component instanceof JSpinner) {
                    jc.setForeground(textColor);
                    jc.setBackground(card ? surface : background);
                } else if (component instanceof JButton) {
                    JButton button = (JButton) component;
                    boolean accent = Boolean.TRUE.equals(button.getClientProperty(ACCENT));
                    button.setForeground(accent ? accentColor : textColor);
                }
                if (component instanceof JTabbedPane) {
                    JTabbedPane pane = (JTabbedPane) component;
                    pane.setBackground(background);
                    pane.setForeground(textColor);
                }
            }
            if (component instanceof Container) {
                Container container = (Container) component;
                for (Component child : container.getComponents()) {
                    paint(child);
                }
            }
        }

        private void restyle(Component component) {
            if (component instanceof JComponent) {
                JComponent jc = (JComponent) component;
                String role = (String) jc.getClientProperty(FONT);
                Font current = jc.getFont();
                if (current != null && !"html".equals(role)) {
                    int style = current.getStyle();
                    int size = fontSize;
                    if ("brand".equals(role)) {
                        size = fontSize + 13;
                    } else if ("title".equals(role)) {
                        size = fontSize + 3;
                    } else if ("small".equals(role)) {
                        size = Math.max(9, fontSize - 1);
                    } else if ("button".equals(role)) {
                        size = fontSize + 2;
                    }
                    if ("mono".equals(role)) {
                        jc.setFont(new Font(Font.MONOSPACED, style, Math.max(9, fontSize - 1)));
                    } else {
                        jc.setFont(new Font(fontFamily, style, size));
                    }
                }
            }
            if (component instanceof Container) {
                Container container = (Container) component;
                for (Component child : container.getComponents()) {
                    restyle(child);
                }
            }
        }

        // -------------------------------------------------------------- input

        private void chooseInput() {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("JAR archives", "jar"));
            String last = prefs == null ? "" : prefs.get("dir", "");
            if (!last.trim().isEmpty()) {
                chooser.setCurrentDirectory(new File(last));
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                loadInput(chooser.getSelectedFile().toPath());
            }
        }

        private void chooseYarn() {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter(
                    "Yarn mappings (.jar, .tiny)", "jar", "tiny"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                yarnField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        }

        private void loadInput(Path file) {
            if (file == null || !Files.isRegularFile(file)) {
                return;
            }
            input = file;
            output = null;
            lastResult = null;
            tabs.setSelectedIndex(0);
            dropTitle.setText(file.getFileName().toString());
            Path parent = file.toAbsolutePath().getParent();
            dropHint.setText(parent == null ? "click to change" : parent + " \u00B7 click to change");
            modName.setText("Reading jar\u2026");
            modDetails.setText(" ");
            resultPanel.setVisible(false);
            updateOutputLabel();
            setBusy(false);
            status.setText("Ready - press Obfuscate");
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
            String label = blank(profile.modName()) ? profile.modId() : profile.modName();
            String version = blank(profile.version()) ? "" : " " + profile.version();
            modName.setText(blank(label) ? "Plain jar" : label + version);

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
                return Paths.get("mod-obf.jar");
            }
            String name = input.getFileName().toString();
            String base = name.toLowerCase().endsWith(".jar")
                    ? name.substring(0, name.length() - 4)
                    : name;
            Path parent = input.toAbsolutePath().getParent();
            return parent == null ? Paths.get(base + "-obf.jar")
                    : parent.resolve(base + "-obf.jar");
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

        // ---------------------------------------------------------------- run

        private static boolean blank(String value) {
            return value == null || value.trim().isEmpty();
        }

        /** Non-empty, trimmed lines of a text area. */
        private static List<String> textLines(String text) {
            List<String> lines = new ArrayList<>();
            for (String raw : text.split("\\R")) {
                String value = raw.trim();
                if (!value.isEmpty()) {
                    lines.add(value);
                }
            }
            return lines;
        }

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
            options.strings = selectedStrings();
            Object keyItem = keyModeBox.getSelectedItem();
            options.stringKey = keyItem instanceof KeyMode ? (KeyMode) keyItem : KeyMode.SEPARATE;
            options.stringGroupSize = (Integer) groupSpinner.getValue();
            options.math = selectedMath();
            options.mathPin = selectedMathPin();
            options.junk = selectedJunk();
            options.methods = selectedMethods();
            options.fields = selectedFields();
            options.enums = selectedEnums();
            options.dryRun = dryRunBox.isSelected();
            options.verbose = true;
            options.log = this::log;

            try {
                options.seed = Long.parseLong(seedField.getText().trim());
            } catch (NumberFormatException e) {
                log("seed must be a number");
                return;
            }

            options.keepPatterns.addAll(textLines(keepArea.getText()));
            options.renamePatterns.addAll(textLines(renameArea.getText()));
            options.keepMemberPatterns.addAll(textLines(keepMembersArea.getText()));
            String yarnPath = yarnField.getText().trim();
            options.yarn = yarnPath.isEmpty() ? null : Paths.get(yarnPath);

            savePrefs();
            resultPanel.setVisible(false);
            setBusy(true);
            log("--- obfuscating " + input.getFileName() + " \u00B7 " + options.layer.label()
                    + " \u00B7 strings: " + options.strings.label()
                    + " \u00B7 key: " + options.stringKey.label()
                    + " \u00B7 math: " + options.math.label()
                    + (options.mathPin.isEmpty() ? "" : " + PIN")
                    + " \u00B7 junk: " + options.junk.label()
                    + " \u00B7 methods: " + options.methods.label()
                    + " \u00B7 fields: " + options.fields.label()
                    + " \u00B7 enums: " + options.enums.label() + " ---");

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
                        status.setText("Failed - see the Logs tab");
                        tabs.setSelectedIndex(1);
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

        private StringLayer selectedStrings() {
            if (stringOff.isSelected()) {
                return StringLayer.OFF;
            }
            if (stringLight.isSelected()) {
                return StringLayer.LIGHT;
            }
            if (stringInsane.isSelected()) {
                return StringLayer.INSANE;
            }
            return StringLayer.STRONG;
        }

        private MathLayer selectedMath() {
            if (mathOff.isSelected()) {
                return MathLayer.OFF;
            }
            if (mathLight.isSelected()) {
                return MathLayer.LIGHT;
            }
            if (mathInsane.isSelected()) {
                return MathLayer.INSANE;
            }
            return MathLayer.STRONG;
        }

        private String selectedMathPin() {
            return mathPinBox.isSelected() ? mathPinField.getText().trim() : "";
        }

        private JunkLayer selectedJunk() {
            if (junkOff.isSelected()) {
                return JunkLayer.OFF;
            }
            if (junkLight.isSelected()) {
                return JunkLayer.LIGHT;
            }
            if (junkInsane.isSelected()) {
                return JunkLayer.INSANE;
            }
            return JunkLayer.STRONG;
        }

        private MemberLayer selectedMethods() {
            if (methodSafe.isSelected()) {
                return MemberLayer.SAFE;
            }
            if (methodFull.isSelected()) {
                return MemberLayer.FULL;
            }
            return MemberLayer.OFF;
        }

        private MemberLayer selectedFields() {
            if (fieldSafe.isSelected()) {
                return MemberLayer.SAFE;
            }
            if (fieldFull.isSelected()) {
                return MemberLayer.FULL;
            }
            return MemberLayer.OFF;
        }

        private EnumLayer selectedEnums() {
            if (enumSafe.isSelected()) {
                return EnumLayer.SAFE;
            }
            if (enumFull.isSelected()) {
                return EnumLayer.FULL;
            }
            return EnumLayer.OFF;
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

        private void loadPrefs() {
            try {
                prefs = Preferences.userRoot().node("dev/elitejar/gui");
            } catch (RuntimeException ignored) {
                prefs = null;
            }
            if (prefs == null) {
                return;
            }
            background = new Color(prefs.getInt("theme.background", 0xFFFFFF));
            surface = new Color(prefs.getInt("theme.surface", 0xF6F8FB));
            textColor = new Color(prefs.getInt("theme.text", 0x111827));
            accentColor = new Color(prefs.getInt("theme.accent", 0x0F766E));
            mutedColor = new Color(prefs.getInt("theme.muted", 0x6B7280));
            fontFamily = prefs.get("theme.font", Font.SANS_SERIF);
            fontSize = prefs.getInt("theme.size", 13);
            fontSizer.setValue(fontSize);
        }

        private void restoreRunPrefs() {
            if (prefs == null) {
                return;
            }
            seedField.setText(prefs.get("seed", "0"));
            yarnField.setText(prefs.get("yarn", ""));
            int layer = prefs.getInt("layer", 1);
            if (layer == 0) {
                layerOff.setSelected(true);
            } else if (layer == 2) {
                layer2.setSelected(true);
            } else {
                layer1.setSelected(true);
            }

            int strings = prefs.getInt("strings", StringLayer.STRONG.id());
            switch (strings) {
                case 0:
                    stringOff.setSelected(true);
                    break;
                case 1:
                    stringLight.setSelected(true);
                    break;
                case 3:
                    stringInsane.setSelected(true);
                    break;
                default:
                    stringStrong.setSelected(true);
                    break;
            }

            int keyMode = prefs.getInt("stringKey", KeyMode.SEPARATE.ordinal());
            if (keyMode >= 0 && keyMode < keyModeBox.getItemCount()) {
                keyModeBox.setSelectedIndex(keyMode);
            }
            groupSpinner.setValue(prefs.getInt("stringGroup", 8));

            int math = prefs.getInt("math", MathLayer.STRONG.id());
            switch (math) {
                case 0:
                    mathOff.setSelected(true);
                    break;
                case 1:
                    mathLight.setSelected(true);
                    break;
                case 3:
                    mathInsane.setSelected(true);
                    break;
                default:
                    mathStrong.setSelected(true);
                    break;
            }
            mathPinBox.setSelected(prefs.getBoolean("mathPin", false));
            mathPinField.setText(prefs.get("mathPinCode", ""));
            mathPinField.setEnabled(mathPinBox.isSelected());

            int junk = prefs.getInt("junk", JunkLayer.STRONG.id());
            switch (junk) {
                case 0:
                    junkOff.setSelected(true);
                    break;
                case 1:
                    junkLight.setSelected(true);
                    break;
                case 3:
                    junkInsane.setSelected(true);
                    break;
                default:
                    junkStrong.setSelected(true);
                    break;
            }

            int methods = prefs.getInt("methods", MemberLayer.OFF.id());
            switch (methods) {
                case 1:
                    methodSafe.setSelected(true);
                    break;
                case 2:
                    methodFull.setSelected(true);
                    break;
                default:
                    methodOff.setSelected(true);
                    break;
            }
            int fields = prefs.getInt("fields", MemberLayer.OFF.id());
            switch (fields) {
                case 1:
                    fieldSafe.setSelected(true);
                    break;
                case 2:
                    fieldFull.setSelected(true);
                    break;
                default:
                    fieldOff.setSelected(true);
                    break;
            }
            int enums = prefs.getInt("enums", EnumLayer.OFF.id());
            switch (enums) {
                case 1:
                    enumSafe.setSelected(true);
                    break;
                case 2:
                    enumFull.setSelected(true);
                    break;
                default:
                    enumOff.setSelected(true);
                    break;
            }
        }

        private void savePrefs() {
            if (prefs == null) {
                return;
            }
            prefs.put("seed", seedField.getText().trim());
            prefs.put("yarn", yarnField.getText().trim());
            prefs.putInt("layer", selectedLayer().id());
            prefs.putInt("strings", selectedStrings().id());
            prefs.putInt("stringKey", keyModeBox.getSelectedIndex());
            prefs.putInt("stringGroup", (Integer) groupSpinner.getValue());
            prefs.putInt("math", selectedMath().id());
            prefs.putBoolean("mathPin", mathPinBox.isSelected());
            prefs.put("mathPinCode", mathPinField.getText().trim());
            prefs.putInt("junk", selectedJunk().id());
            prefs.putInt("methods", selectedMethods().id());
            prefs.putInt("fields", selectedFields().id());
            prefs.putInt("enums", selectedEnums().id());
            prefs.putInt("theme.background", background.getRGB() & 0xFFFFFF);
            prefs.putInt("theme.surface", surface.getRGB() & 0xFFFFFF);
            prefs.putInt("theme.text", textColor.getRGB() & 0xFFFFFF);
            prefs.putInt("theme.accent", accentColor.getRGB() & 0xFFFFFF);
            prefs.putInt("theme.muted", mutedColor.getRGB() & 0xFFFFFF);
            prefs.put("theme.font", fontFamily);
            prefs.putInt("theme.size", fontSize);
        }

        private void log(String message) {
            SwingUtilities.invokeLater(() -> {
                logArea.append(message + "\n");
                if (autoScroll.isSelected()) {
                    logArea.setCaretPosition(logArea.getDocument().getLength());
                }
            });
        }
    }
}
