# Indexed runtime dictionary

## Publishing and packaging

Editorial work takes place in the lexicon lab. The compiler resolves references before merging aliases. In the v1.6.0 baseline, 53,712 original records and 295 additions form 54,007 intermediate records. Some intermediate IDs are needed to resolve other entries. Removing them early loses 184 resolved definitions. The lab checks those definitions by stable ID and SHA-256 before exporting 52,937 final entries.

The Android project uses the finished database directly. [Restore it](building.md) once. The Gradle task `verifyOfflineData` checks the pinned database and import metadata against [the manifest](../data/manifest.json). A new data release must provide a matching full database or an APK containing it, together with the matching manifest and import metadata.

Both variants stage only runtime assets. The full APK keeps the database intact and includes the verified v2 recordings. The lite APK omits recordings and drops four search indexes from a temporary database copy. Each variant includes its own database digest. Neither ships the source dictionary JSON or editorial files.

## Opening and searching

On first use the app verifies a temporary copy of the packaged database against its digest. Lite builds the missing indexes locally. Later launches reopen the installed database. A bounded cache holds up to 512 rows. Exact and prefix searches use B-tree indexes. Contains and suffix searches scan normalized columns. Java SearchRules verifies candidates. Mongolian narrow no-break spaces and vowel separators remain distinct.

## User data

Imported JSON remains the editable source for user dictionaries. A versioned sidecar index is rebuilt after changes to the source or bundled data. Failed indexing leaves user data intact. The compatibility file contains IDs, reference paths and fingerprints of old values. It supports importing older snapshots and migrating favorites without shipping a second copy of the text. The finished catalog supplies replacement fields for recognized originals. Custom definitions take precedence.

## Regression checks

Run the [Android checks](offline-distribution.md) on a disposable emulator. The indexed suite replays the catalog through import, compares fields and search results, and exercises CSV updates and index invalidation. The optional `oldSnapshotOnly` suite reads an independent legacy fixture named `legacy.json` from the app's external files directory. Keep that fixture outside source control and the APK. Compare installation and reopening times separately.
