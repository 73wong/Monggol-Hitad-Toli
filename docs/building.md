# 从源码构建 / Building from Source

本文档说明如何恢复离线词典数据、构建轻量版与全量版 APK，以及运行本地验证。

## 环境要求

- **JDK 21**（Gradle 8.14；Android `sourceCompatibility` / `targetCompatibility` 为 Java 17）
- **Android SDK Platform 35**（`compileSdk 35`、`targetSdk 34`、`minSdk 26`）
- **Python 3.9+**（校验成品词库与打包资源）
- 全量版另需下载与清单匹配的 v2 语音包。两个版本的构建均只用 Python 标准库。

仅检查源码时，解压后在项目根目录运行以下两条命令即可，无需下载数据库或语音包。GitHub Actions 在推送和拉取请求时检查 Git 中的文件，运行同一套源码测试。检查范围包括字体、图版、附录结构、资源大小和清单一致性。该流程不编译 APK，也不校验实际词条。

```sh
python3 -B tools/preflight_repo.py
python3 -B -m unittest discover -s tools
```

## 1. 恢复成品词库

**复现已发布版本**时，请把同一标签的源码和附件放在一起使用。下载的数据库和语音包请保存在源码目录外。

<!-- BEGIN GENERATED BUILD INPUTS -->
| v1.8.0 | 用途 |
| --- | --- |
| [源码 ZIP](https://github.com/73wong/Monggol-Hitad-Toli/archive/refs/tags/v1.8.0.zip) | 解压后进入项目根目录 |
| [dictionary.db](https://github.com/73wong/Monggol-Hitad-Toli/releases/download/v1.8.0/dictionary.db) | 两个版本共用，53,203 条，80.6 MB |
| [toli-voice-v2.zip](https://github.com/73wong/Monggol-Hitad-Toli/releases/download/v1.8.0/toli-voice-v2.zip) | 仅全量版需要，219.9 MB |

v1.8.0 的 `dictionary.db` SHA-256 为 `ec9272936ead78ac39066708a1b255b5343dd7a368e07e3521df6bc0b9ec58c9`。
<!-- END GENERATED BUILD INPUTS -->

**构建 `main` 或其他提交**时，先查看该提交的 [data/manifest.json](../data/manifest.json)。只有 `database_sha256` 与上表一致，才能使用上面的数据库。即使应用版本号相同，开发中的词库也可能已经更新。如果不一致，请使用该提交对应的词库实验室导出文件或全量 APK。没有匹配文件时，请解压上面的稳定版源码，在它的根目录构建。

在选定的源码根目录运行以下命令。已安装匹配词库时只需运行第二条。

```sh
python3 -B tools/restore_data.py /path/to/dictionary.db
python3 -B tools/restore_data.py --check
```

恢复后运行 `python3 -B tools/check_dictionary.py`，核验成品库、导入兼容清单、附录义项和参见链接。缺库、版本标记不符或数据库摘要不符都会导致检查失败。签名发布脚本会在打包前依次执行源码和完整词库检查。

如果有与清单匹配的全量 APK，也可将第一条命令的输入换成该 APK。脚本只提取 `assets/dictionary.db`，核对数据库和导入兼容文件的 SHA-256，检查条数、位置及 SQLite 完整性。遇到已有的不同数据库会停止。轻量 APK 的索引已精简，不能当作全量数据库输入。

轻量版只需恢复数据库。全量版还需与 [data/voice-v2.json](../data/voice-v2.json) 匹配的语音包。日常构建无需审校底稿、历史覆盖文件或词库实验室环境。

## 2. 构建轻量版（`lite`）与全量版（`full`）

### 轻量版（无内置音频，约 20 MB）

```sh
chmod +x gradlew
./gradlew --project-cache-dir .gradle/lite-project -Plite :app:assembleDebug
```

输出位于：`app/build/lite/outputs/apk/debug/app-debug.apk`

### 全量版（内置 v2 优化录音，约 251 MB，调试包）

建议直接复用已校验通过的 `toli-voice-v2.zip`，无需解压：

```sh
export TOLI_VOICE_V2=/path/to/toli-voice-v2.zip
./gradlew :app:assembleDebug
```

输出位于：`app/build/outputs/apk/debug/app-debug.apk`

Gradle 在打包前运行 `verifyOfflineData`。两种版本共享成品库，轻量版打包时从副本移除可重建索引。详情见以下说明。

- [运行时数据库说明](runtime-database.md)
- [双版本离线构建与语音包说明](offline-distribution.md)
- [签名与证书轮换说明](signing.md)

## 3. 本地校验与测试

恢复成品库后，再校验资源大小、读取限制和真实词库。

```sh
python3 -B tools/check_asset_limits.py --all --verify-java
python3 -B tools/restore_data.py --check
```

提交前可单独运行 `python3 -B tools/preflight_repo.py --staged` 检查暂存内容。它会检查误加入的录音、发布产物、内部文档、私钥文件和 Markdown 本地链接。已有自定义 Git 钩子时可把这条命令纳入原流程。若没有自定义钩子，可在本仓运行 `git config --local core.hooksPath .githooks`，让每次提交自动执行检查。推送前的钩子还会扫描待推送提交中的文件路径，包括中途添加后又删除的文件。每次新克隆都需单独启用本地钩子。远端检查发生在上传后，无法阻止文件首次外发。

Android 模拟器回归测试（请连接独立测试模拟器并设置 `ANDROID_SERIAL`）：

```sh
export ANDROID_SERIAL=emulator-5554
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
bash tools/android_checks.sh
```

默认回归包含附录和导航。构建测试 APK 时，Gradle 从经过摘要校验的成品库生成词条、展开释义和可播放词条的预期数量。多个词条可引用同一录音，因此可播放词条数与语音文件数可以不同。

- `bash tools/android_checks.sh appendixOnly` 检查笔画、时位词、指定义项和歧义回退。
- `bash tools/android_checks.sh navigationOnly` 检查搜索、分页、多层返回、阅读位置和 Activity 重建后的查词记录。
- `bash tools/android_checks.sh rotationOnly` 在允许旋转的手机模拟器上核对横竖屏切换和返回后的阅读位置。
- `bash tools/android_checks.sh linkAuditOnly` 单独遍历内置词库，统计已解析链接、定位及多义项数量。可用 `adb exec-out run-as org.example.mongoldictionary cat cache/sense-links.jsonl` 读取调试结果。每行依次记录来源 ID、链接起止位置、目标 ID 和高亮区间数组。区间使用当前显示文本的 UTF-16 偏移，左闭右开。空数组表示打开全文。

### 蒙文句末标点

- 搜索摘要和竖排释义中，紧跟蒙文的全角、半角问号和感叹号统一用随包的 `MongolianBaiti.ttf` 原字形，与蒙文正文同字号、同字重，不额外加粗。这个版本的字形位于 `U+003F` 和 `U+0021`。汉语和拉丁文本沿用各自的排版。
- 竖排时圆点朝下，标点的可见轮廓水平居中于前一个蒙文词的字脊。按该词的基线、实际偏移和连接笔画 `U+180A` 计算中轴。禁止按列框居中或写死像素补偿。
- 字形映射只用于显示。保留原始 Unicode、检索和复制内容。
- `tools/test_reference_assets.py` 校验字体文件。默认 Android 回归中的 `DefinitionLayoutChecks` 检查混排、复制及 15、19、24 sp 下的实际像素，标点中心与字脊偏差不得超过 1.5 px。改动排版后还应在词条详情中复核问句和感叹句。
