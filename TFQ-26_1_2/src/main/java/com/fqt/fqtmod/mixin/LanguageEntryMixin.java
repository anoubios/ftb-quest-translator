package com.fqt.fqtmod.mixin;

import com.fqt.fqtmod.translation.LanguageMapper;
import com.fqt.fqtmod.translation.QuestTranslationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(targets = "net.minecraft.client.gui.screens.options.LanguageSelectScreen$LanguageSelectionList$Entry", remap = false)
public abstract class LanguageEntryMixin extends ObjectSelectionList.Entry<LanguageEntryMixin> {
    @Shadow @Final private String code;

    @Unique
    private static final Set<String> ftbquesttransl$JOKE_LANGUAGES = Set.of(
            "en_pt", "en_ud", "en_ws", "en_an", "enp",
            "lol_us", "tlh_aa", "qya_aa", "jbo_en");

    @Inject(method = "extractContent", at = @At("RETURN"))
    private void ftbquesttransl$renderSupportedIcon(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                   boolean hovered, float partialTick, CallbackInfo ci) {
        if (ftbquesttransl$JOKE_LANGUAGES.contains(code)) return;
        String apiCode = LanguageMapper.getApiLanguageCode(code);
        if (!QuestTranslationManager.getInstance().getActiveProvider().supportsLanguage(apiCode)) return;

        int iconX = getContentRight() - 18;
        int iconY = getContentYMiddle() - Minecraft.getInstance().font.lineHeight / 2;
        Component icon = Component.literal("[T]").withStyle(ChatFormatting.GREEN);
        graphics.text(Minecraft.getInstance().font, icon, iconX, iconY, 0xFFFFFFFF, false);
        if (hovered && mouseX >= iconX - 3 && mouseX <= getContentRight()) {
            Component tooltip = Component.translatable(LanguageMapper.isRegionalVariant(code)
                    ? "ftbquesttransl.supported_language_regional"
                    : "ftbquesttransl.supported_language", apiCode);
            graphics.setTooltipForNextFrame(Minecraft.getInstance().font, tooltip, mouseX, mouseY);
        }
    }
}
