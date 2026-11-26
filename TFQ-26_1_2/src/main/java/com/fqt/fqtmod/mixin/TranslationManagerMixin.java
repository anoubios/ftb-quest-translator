package com.fqt.fqtmod.mixin;

import com.fqt.fqtmod.translation.BatchTranslationCache;
import dev.ftb.mods.ftbquests.quest.translation.TranslationManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Quest text arrives separately from the quest graph in FTB Quests 26.1.2. */
@Mixin(value = TranslationManager.class, remap = false)
public abstract class TranslationManagerMixin {
    @Inject(method = {
            "syncTableFromServer",
            "addTranslation(Ldev/ftb/mods/ftbquests/quest/QuestObjectBase;Ljava/lang/String;Ldev/ftb/mods/ftbquests/quest/translation/TranslationKey;Ljava/lang/String;)V",
            "addTranslation(Ldev/ftb/mods/ftbquests/quest/QuestObjectBase;Ljava/lang/String;Ldev/ftb/mods/ftbquests/quest/translation/TranslationKey;Ljava/util/List;)V",
            "removeTranslation",
            "removeAllTranslations"
    }, at = @At("TAIL"))
    private void ftbquesttransl$invalidateSourceText(CallbackInfo ci) {
        BatchTranslationCache.getInstance().invalidateSource();
    }
}
