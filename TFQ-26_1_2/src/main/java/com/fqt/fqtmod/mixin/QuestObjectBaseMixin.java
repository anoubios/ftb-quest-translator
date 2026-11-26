package com.fqt.fqtmod.mixin;

import com.fqt.fqtmod.translation.BatchTranslationCache;
import com.fqt.fqtmod.translation.BatchTranslationManager;
import com.fqt.fqtmod.translation.QuestTranslationManager;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.util.TextUtils;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = QuestObjectBase.class, remap = false)
public abstract class QuestObjectBaseMixin {

    @Inject(method = "editedFromGUI", at = @At("HEAD"))
    private void ftbquesttransl$invalidateEditedSource(CallbackInfo ci) {
        // Task/item edits reuse the quest-file instance and do not touch a
        // translation table. Refresh the source scope before FTB rebuilds its UI.
        BatchTranslationCache.getInstance().invalidateSource();
    }

    @Inject(method = "getTitle", at = @At("HEAD"), cancellable = true)
    private void ftbquesttransl$getTitle(CallbackInfoReturnable<Component> cir) {
        QuestObjectBase self = (QuestObjectBase) (Object) this;
        Chapter chapter = self instanceof Chapter c ? c : self instanceof Quest q ? q.getQuestChapter() : null;
        if (chapter != null) {
            String selectedLanguage = BatchTranslationManager.getInstance().getSelectedLangForChapter(chapter.id);
            var batch = selectedLanguage == null ? null : BatchTranslationCache.getInstance()
                    .getQuest(chapter.id, selectedLanguage, self.id);
            if (batch != null && batch.title != null && !batch.title.isEmpty()) {
                cir.setReturnValue(TextUtils.parseRawText(batch.title, self.holderLookup()));
                return;
            }
        }
        if (self instanceof Quest quest) {
            QuestTranslationManager manager = QuestTranslationManager.getInstance();
            if (manager.isActiveFor(quest.id) && manager.getTranslatedTitle() != null) {
                String translatedTitle = manager.getTranslatedTitle();
                if (!translatedTitle.isEmpty()) {
                    cir.setReturnValue(TextUtils.parseRawText(translatedTitle, quest.holderLookup()));
                }
            }
        }
    }
}
