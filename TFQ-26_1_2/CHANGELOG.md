# Changelog

All notable changes to this project will be documented in this file.

## [1.5.1] - 2026-11-22

### Added
- **Minecraft 26.1.2 (NeoForge)**: a new build for Minecraft 26.1.2 with NeoForge and Java 25. It reads quest text from the new language tables of FTB Quests 26.1.2.
- **Colored and clickable text is translated**: quest lines written as JSON text components (colored words, keys, links and hover hints) used to stay in the original language. Now their visible text is translated, and colors, keys, links and click actions stay as they were. Batch translations from earlier versions that left such a line untranslated are cleared for those quests, so translate their chapters again.

### Changed
- **Batch translations belong to the quest pack, not to the world**: every world and server with the same modpack now shares them. A new world, a renamed or moved instance, or a server added under a different address no longer loses your translations.
- **Modpack updates keep your translations**: each translation remembers the quest text it was made from. After an update, only the changed quests show their original text until you translate them again; everything else stays translated.
- **Translations from 1.5.0 move over automatically**: when you open a pack, the translations 1.5.0 kept for the current world or server and for every singleplayer world of the same instance are imported. The paused queue and the chosen chapters continue too. The old files stay on disk. If you updated the modpack after translating with 1.5.0, translate its chapters again once.

### Fixed
- **"?" instead of letters, remaining cases**: glossary terms that versions before 1.5.0 saved without their letters (Minecraft 1.20.1 and 1.20.4 on Windows) put "?" into every new translation. They are now removed from the glossary and kept in `config/tfq_glossary-damaged.json`, so you can add them again. Batch translations containing them are translated again, and so are saved single-quest translations that lost only a few letters.
- **Google's backup connection**: when the direct connection to Google failed (blocked or rate-limited), the backup route misread long responses with non-Latin text, so the request failed or part of the translation was lost. Such responses are now read correctly.

### Requirements
- **1.20.1 Fabric**: FTB Quests 2001.4.2+, FTB Library 2001.2.1+
- **1.20.1 Forge**: FTB Quests 2001.4.0+, FTB Library 2001.2.0+
- **1.20.4 Fabric**: FTB Quests 2004.2.0+, FTB Library 2004.2.0+
- **1.20.4 NeoForge**: FTB Quests 2004.2.0+, FTB Library 2004.2.1+
- **1.21.1 Fabric / NeoForge**: FTB Quests 2101.1.0+, FTB Library 2101.1.1+
- **26.1.2 NeoForge**: NeoForge 26.1.2.122+, FTB Quests 26.1.2.9+, FTB Library 26.1.2.10+ (FTB Quests also needs FTB Teams), Java 25
