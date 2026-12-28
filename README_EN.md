# Toli · Mongolian–Chinese Dictionary

An offline dictionary for Android. Look up words in traditional Mongolian script, Mongolian Cyrillic, Latin transliteration or Chinese.

[中文说明](README.md) · [Downloads](https://github.com/73wong/mongolian-chinese-dictionary/releases) · [Building from source](docs/building.md) · [Sources and acknowledgments](docs/data-sources-en.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)

| Search for mori | Horse · mori(n) | Book · nom | Livestock · mal |
| :---: | :---: | :---: | :---: |
| ![Highlighted matches in the results list](docs/screenshots/search.png) | ![Two forms of the word for horse](docs/screenshots/mori.png) | ![Numbered senses and examples for book](docs/screenshots/nom.png) | ![Vertical text in the entry for livestock](docs/screenshots/mal.png) |

*Toli Lite on a Samsung phone.*

## Downloads

<!-- BEGIN GENERATED DOWNLOADS -->
[Download v1.7.0](https://github.com/73wong/mongolian-chinese-dictionary/releases/tag/v1.7.0) · [Release notes](docs/releases/v1.7.0.md)

Full includes all recordings. Lite users who already imported the v2 voice pack can keep using it.

| Package | Description | v1.7.0 Size |
|---|---|---:|
| `toli-lite.apk` | **Lite edition** with all entries and fonts, without bundled audio | 18.5 MB |
| `toli-full.apk` | **Full edition** with 25,903 bundled recordings covering 25,916 entries | 252.6 MB |
| `toli-voice-v2.zip` | **Standalone voice pack** importable inside the Lite edition | 208.6 MiB (218.7 MB) |
<!-- END GENERATED DOWNLOADS -->

---

<!-- BEGIN GENERATED DICTIONARY COVERAGE -->
## Dictionary coverage in v1.7.0

IPA and audio counts include pronunciations available through cross-references.

| Measure | v1.7.0 |
|---|---:|
| Total dictionary entries (deduplicated) | 53,087 |
| Entries with Cyrillic spellings | 51,364 |
| Cyrillic coverage | 96.75% |
| Entries with IPA transcriptions | 50,599 (95.31%) |
| Entries with voice recordings | 25,916 |
| Lite APK size | 18.5 MB |
| Full APK size | 252.6 MB |
<!-- END GENERATED DICTIONARY COVERAGE -->

---

## Using Toli

- Search in either Mongolian script or use Latin transliteration. Choose **All fields** to search Chinese definitions and examples as well.
- Read traditional Mongolian vertically. Long-press a word and drag the selection handles to copy part of a definition or example.
- Compare written forms with pronunciations. The IPA transcriptions follow Chakhar pronunciation. Cyrillic spellings generally reflect Khalkha usage.
- Listen to recordings offline with the Full edition or import the voice pack into Lite. Both editions include the same entries. Lite builds its search indexes on first launch.
- Go to **Settings → Data management → Manage favorites** to export, share or merge a [CSV word list](docs/import-guide.md). Recent lookups stay on your device.

## Editorial work

When I started, 26,679 entries had Cyrillic spellings. I also checked transcriptions against print sources, corrected errors in digitized text and grouped forms with and without a final *n* where they belong to the same entry. I am still checking spellings and Chinese definitions.

## Sources and acknowledgments

Most headwords, transliterations, IPA transcriptions, Chinese definitions and recordings come from the [online edition of the *Mongolian–Chinese Dictionary*](http://hkuri.cneas.tohoku.ac.jp/p01/mongol/list?groupId=12). The online edition is based on the 1999 revised and expanded edition of *蒙汉词典*. The Center for Northeast Asian Studies at Tohoku University and the School of Mongolian Studies at Inner Mongolia University developed it jointly, with technical support from ALMAS Inc.

I checked selected entries against the third edition of the *Mongolian–Chinese Dictionary*, published by Inner Mongolia University Press in October 2024. I also used [*Монгол хэлний их тайлбар толь*](https://mongoltoli.mn/), [Bolor Toli](https://bolor-toli.com/) and [Mongolian Wiktionary](https://mn.wiktionary.org/) to check spellings, meanings and usage.

My thanks to Hitoshi Kuribayashi, the dictionary editors, the speakers who recorded the pronunciations and the teams who made these resources available online. The [source notes](docs/data-sources-en.md) give full bibliographic details and credit the contributors to the datasets and tools used in editing Toli.

## License

The original Android code and build tools are licensed under the [Apache License 2.0](LICENSE). Third-party dictionary content, recordings and fonts are subject to their own terms. Permission to redistribute the dictionary data and recordings has yet to be confirmed. See the [third-party notices](THIRD_PARTY_NOTICES.md).
