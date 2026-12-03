package dev.elitejar.cli;

import dev.elitejar.gui.GuiMain;
import picocli.CommandLine;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        if (args.length == 0 || "--gui".equals(args[0])) {
            GuiMain.launch();
            return;
        }
        int exitCode = new CommandLine(new ObfuscateCommand()).execute(args);
        System.exit(exitCode);
    }
}
