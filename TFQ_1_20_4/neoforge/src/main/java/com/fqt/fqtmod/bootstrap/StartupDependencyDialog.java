package com.fqt.fqtmod.bootstrap;

import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** A launch error window which does not depend on a working Minecraft/FTB renderer. */
public final class StartupDependencyDialog {
    private static final AtomicBoolean REPORTED = new AtomicBoolean();
    private StartupDependencyDialog() {}

    public static void showAndExit(StartupDependencyReport report, Path gameDirectory) {
        if (!REPORTED.compareAndSet(false, true)) return;
        boolean ukrainian = usesUkrainian(gameDirectory);
        var logger = LoggerFactory.getLogger("FTBQuestTranslator-Startup");
        logger.error(report.details(false));
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                Runnable show = () -> showWindow(report, ukrainian);
                if (SwingUtilities.isEventDispatchThread()) show.run();
                else SwingUtilities.invokeAndWait(show);
            }
        } catch (Exception | LinkageError error) {
            logger.error("Could not display the TFQ dependency error window", error);
        }
        // Do not let registry mixins from other mods run in an invalid loading state.
        System.exit(1);
    }

    private static boolean usesUkrainian(Path gameDirectory) {
        if (gameDirectory != null) {
            Path options = gameDirectory.resolve("options.txt");
            if (Files.isRegularFile(options)) {
                try (var lines = Files.lines(options, StandardCharsets.UTF_8)) {
                    String language = lines.filter(line -> line.startsWith("lang:")).findFirst().orElse("");
                    if (!language.isEmpty()) return language.substring(5).toLowerCase(Locale.ROOT).startsWith("uk");
                } catch (Exception ignored) {}
            }
        }
        return "uk".equals(Locale.getDefault().getLanguage());
    }

    static JPanel content(StartupDependencyReport report, boolean ukrainian) {
        JPanel panel = new JPanel(new BorderLayout(0, 16));
        panel.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        JPanel heading = new JPanel(new BorderLayout(0, 8));
        JLabel title = new JLabel(ukrainian ? "Потрібно оновити залежності TFQ" : "TFQ dependencies need updating");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        heading.add(title, BorderLayout.NORTH);
        heading.add(new JLabel("Minecraft " + report.minecraft() + " / " + report.loader()), BorderLayout.SOUTH);
        panel.add(heading, BorderLayout.NORTH);

        String[] columns = ukrainian ? new String[]{"Мод", "Установлено", "Потрібно мінімум"}
                : new String[]{"Mod", "Installed", "Minimum required"};
        Object[][] rows = report.issues().stream().map(issue -> new Object[]{issue.name(),
                issue.installed() == null ? ukrainian ? "Не встановлено" : "Not installed" : issue.installed(),
                issue.minimum() + "+"}).toArray(Object[][]::new);
        JTable table = new JTable(rows, columns) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        table.setRowHeight(32);
        table.setFocusable(false);
        table.setRowSelectionAllowed(false);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(200);
        table.setPreferredScrollableViewportSize(new Dimension(550, rows.length * 32));
        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.add(new JScrollPane(table), BorderLayout.NORTH);
        JTextArea instructions = new JTextArea(ukrainian
                ? "Установіть або оновіть указані моди для цієї версії Minecraft і цього завантажувача. Приберіть їхні старі JAR-файли з папки mods та запустіть гру знову."
                : "Install or update the listed mods for this Minecraft version and loader. Remove their old JAR files from the mods folder, then launch the game again.");
        instructions.setEditable(false);
        instructions.setLineWrap(true);
        instructions.setWrapStyleWord(true);
        instructions.setFont(UIManager.getFont("Label.font"));
        instructions.setBackground(panel.getBackground());
        instructions.setRows(3);
        body.add(instructions, BorderLayout.CENTER);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    private static void showWindow(StartupDependencyReport report, boolean ukrainian) {
        JDialog window = new JDialog((Frame) null, "FTB Quest Translator — "
                + (ukrainian ? "Несумісні моди" : "Incompatible mods"), true);
        window.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel panel = content(report, ukrainian);
        JLabel feedback = new JLabel(" ");
        JButton copy = new JButton(ukrainian ? "Копіювати подробиці" : "Copy details");
        copy.addActionListener(event -> {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(report.details(ukrainian)), null);
                feedback.setText(ukrainian ? "Скопійовано" : "Copied");
            } catch (Exception error) {
                feedback.setText(ukrainian ? "Не вдалося скопіювати" : "Could not copy");
            }
        });
        JButton close = new JButton(ukrainian ? "Закрити гру" : "Close game");
        close.addActionListener(event -> window.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(feedback);
        buttons.add(copy);
        buttons.add(close);
        panel.add(buttons, BorderLayout.SOUTH);
        window.setContentPane(panel);
        window.getRootPane().setDefaultButton(close);
        window.getRootPane().registerKeyboardAction(event -> window.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        try (var icon = StartupDependencyDialog.class.getResourceAsStream("/assets/ftbquesttransl/icon.png")) {
            if (icon != null) window.setIconImage(ImageIO.read(icon));
        } catch (Exception ignored) {}
        window.pack();
        window.setMinimumSize(window.getSize());
        window.setLocationRelativeTo(null);
        window.setAlwaysOnTop(true);
        window.setVisible(true);
    }
}
