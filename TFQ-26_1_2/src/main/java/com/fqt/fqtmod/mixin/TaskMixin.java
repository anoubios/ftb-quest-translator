package com.fqt.fqtmod.mixin;

import com.fqt.fqtmod.translation.BatchTranslationCache;
import dev.ftb.mods.ftbquests.quest.task.Task;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An unnamed quest inherits its first task's title, including item/task edits. */
@Mixin(value = Task.class, remap = false)
public abstract class TaskMixin {
    @Inject(method = "editedFromGUI", at = @At("HEAD"))
    private void ftbquesttransl$invalidateEditedSource(CallbackInfo ci) {
        // Task overrides this method without calling QuestObjectBase's version.
        BatchTranslationCache.getInstance().invalidateSource();
    }
}
