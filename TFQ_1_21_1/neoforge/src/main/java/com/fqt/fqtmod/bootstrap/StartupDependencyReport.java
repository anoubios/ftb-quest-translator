package com.fqt.fqtmod.bootstrap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/** Plain launch data: safe to use before Minecraft or any FTB classes are loaded. */
public record StartupDependencyReport(String minecraft, String loader, List<Issue> issues) {
    public record Requirement(String id, String name, String minimum) {}
    public record Issue(String name, String installed, String minimum) {}

    public StartupDependencyReport { issues = List.copyOf(issues); }
    public boolean compatible() { return issues.isEmpty(); }

    public static StartupDependencyReport inspect(String minecraft, String loader, List<Requirement> requirements,
                                                  Map<String, String> installed, BiPredicate<String, String> accepts) {
        List<Issue> issues = new ArrayList<>();
        for (Requirement requirement : requirements) {
            String version = installed.get(requirement.id());
            if (version == null || !accepts.test(version, requirement.minimum()))
                issues.add(new Issue(requirement.name(), version, requirement.minimum()));
        }
        return new StartupDependencyReport(minecraft, loader, issues);
    }

    public String details(boolean ukrainian) {
        StringBuilder message = new StringBuilder(ukrainian
                ? "FTB Quest Translator: несумісні версії модів\n"
                : "FTB Quest Translator: incompatible mod versions\n");
        message.append("Minecraft ").append(minecraft).append(" / ").append(loader).append("\n\n");
        for (Issue issue : issues) {
            message.append(issue.name()).append(ukrainian ? ": установлено " : ": installed ")
                    .append(issue.installed() == null ? ukrainian ? "не встановлено" : "not installed" : issue.installed())
                    .append(ukrainian ? "; потрібно " : "; required ").append(issue.minimum()).append("+\n");
        }
        message.append(ukrainian
                ? "\nУстановіть або оновіть указані моди для Minecraft "
                : "\nInstall or update the listed mods for Minecraft ");
        message.append(minecraft).append(" / ").append(loader).append(ukrainian
                ? ", приберіть їхні старі JAR-файли та запустіть гру знову."
                : ", remove their old JAR files, then launch the game again.");
        return message.toString();
    }
}
