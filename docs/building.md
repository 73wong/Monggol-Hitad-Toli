# 从源码构建 / Building from Source

本文档说明如何恢复离线词典数据、构建轻量版与全量版 APK，以及运行本地验证。

## 环境要求

- **JDK 21**（Gradle 8.14；Android `sourceCompatibility` / `targetCompatibility` 为 Java 17）
- **Android SDK Platform 35**（`compileSdk 35`、`targetSdk 34`、`minSdk 26`）
- **Python 3.9+**（校验成品词库与打包资源）
- 如需自行从原始 MP3 重编码 `toli-voice-v2.zip`：另需 `FFmpeg`（含 `libopus`）及 `pip install -r tools/requirements-voice.txt`；若使用已发布校验过的 `toli-voice-v2.zip` 则无需编码依赖

## 1. 恢复成品词库

### v1.7.0 与当前 main 分支

本地已有成品词库时，只需执行下方的校验命令。新工作区请下载 [v1.7.0 成品词库 dictionary.db](https://github.com/73wong/mongolian-chinese-dictionary/releases/download/v1.7.0/dictionary.db)（80.4 MB），并使用下方命令按[清单](../data/manifest.json)核验。版本不同时，应选用与检出提交匹配的成品库。

```sh
python3 -B tools/restore_data.py /path/to/dictionary.db
python3 -B tools/restore_data.py --check
```

如果有与清单匹配的全量 APK，也可将第一条命令的输入换成该 APK。脚本只提取 `assets/dictionary.db`，核对数据库和导入兼容文件的 SHA-256，检查条数、位置及 SQLite 完整性。遇到已有的不同数据库会停止。轻量 APK 的索引已精简，不能当作全量数据库输入。

轻量版只需恢复一次数据库。全量版还需 [toli-voice-v2.zip](https://github.com/73wong/mongolian-chinese-dictionary/releases/download/v1.7.0/toli-voice-v2.zip)。下载文件建议保存在源码目录外。日常构建无需审校底稿、历史覆盖文件或词库实验室环境。

### 仅复现固定标签 v1.6.0

检出该标签时使用 [toli-base-v1.6.0.zip](https://github.com/73wong/mongolian-chinese-dictionary/releases/download/v1.6.0/toli-base-v1.6.0.zip)。在全新的标签目录中校验后解压，跳过标签内的旧恢复脚本，然后执行第 2 节的构建命令。

```sh
base=/path/to/toli-base-v1.6.0.zip
printf '%s  %s\n' 'f21abfe0f4092a98deaf17cdea588480cd48d746cb85ddd8a1791ad97f5ccf21' "$base" | shasum -a 256 -c - &&
  unzip -n "$base" dictionary.json -d app/src/main/assets
```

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

Python 资源规范与数据库测试：

```sh
python3 -B tools/check_asset_limits.py --all --verify-java
python3 -B tools/preflight_repo.py
python3 -B -m unittest discover -s tools -p 'test_*.py'
```

Android 模拟器回归测试（请连接独立测试模拟器并设置 `ANDROID_SERIAL`）：

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
ANDROID_SERIAL=emulator-5554 bash tools/android_checks.sh
```
