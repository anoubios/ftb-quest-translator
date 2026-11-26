package com.fqt.fqtmod.bootstrap;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

/** Check discovered mod metadata before Mixin even reads the FTB integration classes. */
public final class TFQMixinPlugin implements IMixinConfigPlugin {
    private static final List<StartupDependencyReport.Requirement> REQUIREMENTS = List.of(
            new StartupDependencyReport.Requirement("ftbquests", "FTB Quests", "2001.4.0"),
            new StartupDependencyReport.Requirement("ftblibrary", "FTB Library", "2001.2.0"));
    private static final List<String> FTB_MIXINS = List.of("ViewQuestPanelMixin", "QuestMixin",
            "QuestObjectBaseMixin", "OtherButtonsPanelTopMixin");
    private boolean enabled;

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() {
        if (FMLLoader.getDist() != Dist.CLIENT) return List.of();
        var loading = FMLLoader.getLoadingModList();
        if (loading == null) {
            LoggerFactory.getLogger("FTBQuestTranslator-Startup").error("Mod discovery is not ready; skipping FTB integration");
            return List.of();
        }
        var installed = new HashMap<String, String>();
        for (var requirement : REQUIREMENTS) {
            // The sorted getMods() list can be empty after a dependency error. Read all discovered files.
            var file = loading.getModFileById(requirement.id());
            if (file != null) file.getMods().stream().filter(mod -> requirement.id().equals(mod.getModId()))
                    .findFirst().ifPresent(mod -> installed.put(requirement.id(), mod.getVersion().toString()));
        }
        var report = StartupDependencyReport.inspect("1.20.1", "Forge", REQUIREMENTS, installed,
                (version, minimum) -> new DefaultArtifactVersion(version).compareTo(new DefaultArtifactVersion(minimum)) >= 0);
        if (!report.compatible()) {
            StartupDependencyDialog.showAndExit(report, FMLLoader.getGamePath());
            return List.of();
        }
        enabled = true;
        return FTB_MIXINS;
    }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return enabled || mixinClassName.endsWith(".LanguageEntryMixin");
    }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
