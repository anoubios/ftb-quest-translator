# FTB Quest Translator

FTB Quest Translator is a powerful Minecraft mod that allows you to automatically translate quests from the FTB Quests mod directly in-game. This mod is designed to make questing modpacks more accessible to players from all over the world, supporting multiple languages and providing a user-friendly interface for managing translations.

## 🌟 Key Features

- **Instant In-Game Translation**: Translate quest titles, subtitles, and descriptions on the fly while playing.
- **Text-to-Speech (TTS) Support**: The mod can read quest texts aloud in your chosen language. The UI includes visual status indicators (reading, loading, error).
- **Batch Translation**: Translate entire quest chapters at once with a convenient interface for managing the translation cache.
- **Glossary System**: A customizable, language-aware glossary that allows you to preserve original item names or specific terms during translation.
- **Cross-Platform Compatibility**: Supports all major mod loaders and current game versions.

### Saved translations after upgrading

Batch translations belong to the quest pack: every world and server with the same pack shares them. They are stored in `config/ftbqt-batch-packs`, one file per pack; `packs.json` there recognises a pack by its chapter ids, which FTB Quests keeps when a pack is updated. View selection and queue progress are in `config/tfq-batch-state`. Each translation remembers the text it was made from, so after a modpack update only the changed quests show their original text until they are translated again.

1.5.0 kept batch translations separately for every world and server in `config/ftbqt-batch-scoped`. 1.5.1 imports them automatically when the pack is opened: those of the current world or server and of every singleplayer world in the same game folder, made from the same pack text. The old files are left untouched.

Since 1.5.1, quest lines written as JSON text components (colored or clickable text) are translated; earlier versions left them in the original language. Batch translations in which such a line stayed untranslated are cleared for those quests, so their chapters can be translated again.

The old global Batch format from 1.4.0 is unsupported. The Saved tab labels detected `ftbqt-batch-cache.json`, `ftbqt-batch-metadata.json`, `tfq_batch_progress.json` and `tfq_batch_selection.json` as old, unsupported files. Their contents remain on disk, but are not loaded, resumed or imported. Translate the chapters again to create a current cache.

The normal single-quest cache (`config/ftbqt-cache.json`) continues to work. Entries in which an older version lost letters (`?` in place of a letter) are translated again. Glossary terms damaged the same way are removed from `config/tfq_glossary.json` and kept in `config/tfq_glossary-damaged.json`.

### Dependency errors at startup

Fabric checks required mod versions before initializing TFQ and uses its standard incompatible-mods window. Forge and NeoForge also check discovered FTB Quests/FTB Library versions before registering TFQ's FTB mixins. If a dependency is missing or too old, a separate launch window lists installed and minimum versions, the Minecraft version and loader, and update instructions. Players can copy the details or close the game. Closing the window stops the incompatible launch before Minecraft starts initializing mod registries.

The Forge/NeoForge window uses Ukrainian when Minecraft's saved language is Ukrainian, otherwise English. Dedicated servers continue to use their loader's dependency errors in the console.

## 📦 Supported Versions

- **Minecraft**: 1.20.1, 1.20.4, 1.21.1, 26.1.2 (NeoForge)
- **Loaders**: Forge, NeoForge, Fabric

## 🔗 Dependencies

To use this mod, the following dependencies must be installed alongside it:
- **FTB Quests**
- **FTB Library**

## 🚀 Installation

1. Ensure you have **FTB Quests** and the appropriate mod loader (Forge, NeoForge, or Fabric) installed for your game version.
2. Download the `FTB Quest Translator` mod file for your specific version and loader.
3. Place the downloaded `.jar` file into your game's `mods` folder.
4. Launch the game.

## ⚙️ Usage

- **Translate a Quest**: Open any quest in the FTB Quests UI. Additional buttons will appear in the quest panel to translate the text.
- **Text-to-Speech (TTS)**: Click the speaker icon next to the quest text to hear it read aloud.
- **Glossary Management**: Add specific terms to the glossary to prevent them from being mistranslated or distorted by machine translation.
- **Batch Translation**: In the mod settings or via the dedicated menu, you can start translating entire chapters and manage your cache (delete unnecessary translations).

## 🛠️ For Developers

Every folder is a separate Gradle project for one Minecraft version and loader:

| Folder | Minecraft | Loader | JDK |
| --- | --- | --- | --- |
| `TFQ_1_20_1/forge` | 1.20.1 | Forge | 17 |
| `TFQ_1_20_1/fabric` | 1.20.1 | Fabric | 17 |
| `TFQ_1_20_4/neoforge` | 1.20.4 | NeoForge | 17 |
| `TFQ_1_20_4/fabric` | 1.20.4 | Fabric | 17 |
| `TFQ_1_21_1/neoforge` | 1.21.1 | NeoForge | 21 |
| `TFQ_1_21_1/fabric` | 1.21.1 | Fabric | 21 |
| `TFQ-26_1_2` | 26.1.2 | NeoForge | 25 |

Build a project with `gradlew build` (`gradlew.bat build` on Windows) from its folder; the jar is written to `build/libs`. `TFQ_1_20_1/forge` and `TFQ-26_1_2` download FTB Quests and FTB Library themselves. The other projects compile against jars in their `libs` folder, which is not part of the repository: put the FTB Quests and FTB Library builds for that Minecraft version and loader there, together with `jlayer-1.0.1.jar` (the MP3 decoder used by Read aloud, `javazoom:jlayer:1.0.1` on Maven Central). To start the game from a project, also add FTB Teams, and on Fabric Architectury.

## 💬 Community & Support

If you have questions, suggestions, or want to report a bug, join our Discord server!
- **Discord**: [Join here](https://discord.gg/XsZ5czhpJ8)

## 📝 License

This project is licensed under the MIT License. See [LICENSE](LICENSE).

---
*Enjoy your game and happy questing!*
