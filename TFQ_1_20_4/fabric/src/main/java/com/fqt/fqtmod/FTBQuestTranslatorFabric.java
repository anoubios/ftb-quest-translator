package com.fqt.fqtmod;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import com.fqt.fqtmod.translation.TranslationCache;
import org.slf4j.Logger;

public class FTBQuestTranslatorFabric implements ClientModInitializer {
    public static final String MODID = "ftbquesttransl";
    public static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onInitializeClient() {

        FabricConfig.load();
        SecretsConfig.load();
        
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            TranslationCache.getInstance().flush();
        });

        LOGGER.info("FTB Quest Translator (Fabric) loaded!");
    }

}
