# FTB Quest Translator — Minecraft 26.1.2 (NeoForge)

The Minecraft 26.1.2 build of FTB Quest Translator. Features and usage are described in the [main README](../README.md).

## Requirements

- Minecraft 26.1.2 with NeoForge 26.1.2.122 or newer
- Java 25
- FTB Quests 26.1.2.9 or newer and FTB Library 26.1.2.10 or newer (FTB Quests itself also needs FTB Teams 26.1.2.4 or newer)

The MP3 decoder used by Read aloud (JLayer) is bundled in the jar.

## Notes

- FTB Quests 26.1.2 keeps quest text in language tables. The translator uses the quest pack's fallback language as the source, so changing the game language does not change what gets translated.
- Lines written as JSON text components (colored or clickable text) are translated; colors, key bindings, links and click actions are kept.

## Building

From this folder, with JDK 25:

```
gradlew build
```

The jar is written to `build/libs/ftbquesttransl-26.1.2-neoforge-<version>.jar`.
