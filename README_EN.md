# Toli — Mongolian–Chinese Dictionary (Monggol Hitad Toli)

**A clean, offline-first Android dictionary pairing Traditional Mongolian vertical script with Khalkha Cyrillic and Chinese definitions.**

[中文说明](README.md) · [Releases & Downloads](https://github.com/73wong/mongolian-chinese-dictionary/releases) · [Building from Source](docs/building.md) · [Data Sources](docs/data-sources.md) · [Third-Party Notices](THIRD_PARTY_NOTICES.md)

---

## Downloads

[Download v1.7.0](https://github.com/73wong/mongolian-chinese-dictionary/releases/tag/v1.7.0) · [Release notes](docs/releases/v1.7.0.md)

Full includes all recordings. Lite users who already imported the v2 voice pack can keep using it.

| Package | Description | v1.7.0 Size |
|---|---|---:|
| `toli-lite.apk` | **Lite edition** with all entries and fonts, without bundled audio | 18.5 MB |
| `toli-full.apk` | **Full edition** with 25,903 bundled recordings covering 25,916 entries | 252.6 MB |
| `toli-voice-v2.zip` | **Standalone voice pack** importable inside the Lite edition | 208.6 MiB (218.7 MB) |

---

## Key Metrics (v1.7.0)

IPA and audio counts include pronunciations available through cross-references.

| Metric | v1.7.0 Released |
|---|---:|
| Total dictionary entries (deduplicated) | 53,082 |
| Khalkha Cyrillic mappings | 51,359 |
| Cyrillic coverage | 96.75% |
| IPA pronunciation coverage | 50,594 (95.31%) |
| Entries with voice recordings | 25,916 |
| Lite APK size | 18.5 MB |
| Full APK size | 252.6 MB |

---

## Core Capabilities

- **Traditional Mongolian Vertical Rendering & Selection**: Custom `VerticalTextView` layout with embedded Mongolian fonts supporting vertical script display, handle-based partial selection, and clipboard copy inside definitions and examples.
- **Multi-Script Search**: Search by Traditional Mongolian, transliteration, or Cyrillic. All Fields includes Chinese definitions and examples. Results load as you scroll.
- **Structured Entry Cards**: Displays Traditional script, Kuribayashi transliteration, Khalkha Cyrillic, IPA pronunciation, Chinese definitions, and contextual examples together.
- **Offline Human Voice Playback**: Opus-encoded recordings playable offline in Full builds or imported via `toli-voice-v2.zip` in Lite builds.
- **Favorites, History & Data Portability**: Offline favorites, recent lookup history, and dictionary/backup import-export (see [Import Guide](docs/import-guide.md)).

---

## Milestones & Ongoing Curation

- Expanded Khalkha Cyrillic coverage from an initial **26,679** correspondences to **51,359** (96.75%) and IPA pronunciation coverage to **50,594** (95.31%) as of v1.7.0.
- Engineered vertical selection handles and mixed Chinese/Mongolian inline rendering without external Android UI dependencies.
- Normalized Kuribayashi transliterations, optional-`n` nominal forms, historical scan typos, duplicate entries, and Chinese sense ordering.
- Compressed the 25,910-entry audio archive into `toli-voice-v2.zip` to support lightweight distribution alongside a complete offline APK.
- Continues systematic dual-transliteration convergence and print-dictionary verification in a separate private curation workflow.

---

## Lite vs. Full Edition

Both editions contain the same entries and share the same search engine, interface and favorites. Lite creates its search indexes on first launch. Choose **Full** (`252.6 MB`) for instant offline pronunciation on install, or **Lite** (`18.5 MB`) if you prefer a compact APK and optional post-install import of `toli-voice-v2.zip`.

---

## Data Sources & Licensing Scope

Core entries, transliterations, IPA and recordings come from the [web edition of the Mongolian–Chinese Dictionary](http://hkuri.cneas.tohoku.ac.jp/p01/mongol/list?groupId=12), developed by Tohoku University’s Center for Northeast Asian Studies and Inner Mongolia University’s School of Mongolian Studies. It is based on the expanded print edition (Inner Mongolia University Press, 1999). We checked selected entries against the third print edition. Additional references include *Монгол хэлний их тайлбар толь*, *Bolor Toli*, Mongolian Wiktionary and the [datasets listed in the source notes](docs/data-sources.md).

- **Application Source Code**: Original Android source code and build tooling in this repository are licensed under the [Apache License 2.0](LICENSE) (`Copyright 2026 73wong`).
- **Third-Party Data, Audio & Fonts**: The `Apache-2.0` license applies only to original application code and tooling. Redistribution rights for third-party dictionary corpus and audio files remain unconfirmed; font licenses are preserved in `app/src/main/assets/fonts/`. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [Data Sources](docs/data-sources.md) before redistributing derived bundles.
