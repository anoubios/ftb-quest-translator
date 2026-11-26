package com.fqt.fqtmod.mixin;

import com.fqt.fqtmod.translation.BatchTranslationCache;
import com.fqt.fqtmod.translation.BatchTranslationManager;
import com.fqt.fqtmod.translation.QuestTranslationManager;
import com.mojang.datafixers.util.Pair;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.util.TextUtils;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = Quest.class, remap = false)
public abstract class QuestMixin {

    @Inject(method = "editedFromGUI", at = @At("HEAD"))
    private void ftbquesttransl$invalidateEditedSource(CallbackInfo ci) {
        BatchTranslationCache.getInstance().invalidateSource();
    }

    @Inject(method = "getSubtitle", at = @At("HEAD"), cancellable = true)
    private void ftbquesttransl$getSubtitle(CallbackInfoReturnable<Component> cir) {
        Quest self = (Quest) (Object) this;
        var batch = ftbquesttransl$batchTranslation(self);
        if (batch != null && batch.subtitle != null && !batch.subtitle.isEmpty()) {
            cir.setReturnValue(TextUtils.parseRawText(batch.subtitle, self.holderLookup()));
            return;
        }
        QuestTranslationManager manager = QuestTranslationManager.getInstance();
        if (manager.isActiveFor(self.id) && manager.getTranslatedSubtitle() != null) {
            String translatedSubtitle = manager.getTranslatedSubtitle();
            if (!translatedSubtitle.isEmpty()) {
                cir.setReturnValue(TextUtils.parseRawText(translatedSubtitle, self.holderLookup()));
            }
        }
    }

    @Inject(method = "getDescription", at = @At("HEAD"), cancellable = true)
    private void ftbquesttransl$getDescription(CallbackInfoReturnable<List<Component>> cir) {
        Quest self = (Quest) (Object) this;
        List<String> translatedDescription = ftbquesttransl$translatedDescription(self);
        if (translatedDescription != null) {
            cir.setReturnValue(translatedDescription.stream()
                    .map(str -> TextUtils.parseRawText(str, self.holderLookup())).toList());
        }
    }

    @Inject(method = "buildDescriptionIndex", at = @At("HEAD"), cancellable = true)
    private void ftbquesttransl$buildDescriptionIndex(CallbackInfoReturnable<List<Pair<Integer, Integer>>> cir) {
        List<String> description = ftbquesttransl$translatedDescription((Quest) (Object) this);
        if (description == null) return;

        // FTB's spans are inclusive and exclude each page-break line. Build them
        // from the same overlay as getDescription(), since native locale tables
        // can have different line counts and page breaks than the source locale.
        List<Pair<Integer, Integer>> index = new ArrayList<>();
        int first = 0;
        for (int line = 0; line < description.size(); line++) {
            if (description.get(line).equals(Quest.PAGEBREAK_CODE)) {
                index.add(Pair.of(first, line - 1));
                first = line + 1;
            }
        }
        if (first < description.size()) index.add(Pair.of(first, description.size() - 1));
        cir.setReturnValue(index);
    }

    @Unique
    private static List<String> ftbquesttransl$translatedDescription(Quest self) {
        var batch = ftbquesttransl$batchTranslation(self);
        if (batch != null && batch.description != null) return batch.description;
        QuestTranslationManager manager = QuestTranslationManager.getInstance();
        return manager.isActiveFor(self.id) ? manager.getTranslatedDescription() : null;
    }

    @Unique
    private static BatchTranslationCache.TranslatedQuest ftbquesttransl$batchTranslation(Quest quest) {
        if (quest.getQuestChapter() == null) return null;
        String language = BatchTranslationManager.getInstance().getSelectedLangForChapter(quest.getQuestChapter().id);
        return language == null ? null : BatchTranslationCache.getInstance()
                .getQuest(quest.getQuestChapter().id, language, quest.id);
    }
}
