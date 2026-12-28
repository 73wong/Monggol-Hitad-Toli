# 从源码构建 / Building from Source

本文档说明如何恢复离线词典数据、构建轻量版与全量版 APK，以及运行本地验证。

## 环境要求

- **JDK 21**（Gradle 8.14；Android `sourceCompatibility` / `targetCompatibility` 为 Java 17）
- **Android SDK Platform 35**（`compileSdk 35`、`targetSdk 34`、`minSdk 26`）
- **Python 3.9+**（校验成品词库与打包资源）
- 全量版另需下载与清单匹配的 v2 语音包。两个版本的构建均只用 Python 标准库。

仅检查源码时，解压后在项目根目录运行以下两条命令即可，无需下载数据库或语音包。

```sh
python3 -B tools/preflight_repo.py
python3 -B -m unittest discover -s tools
```

## 1. 恢复成品词库

新工作区请下载 [v1.7.0 成品词库 dictionary.db](https://github.com/73wong/mongolian-chinese-dictionary/releases/download/v1.7.0/dictionary.db)（80.4 MB）。在项目根目录运行以下命令，按当前提交的[清单](../data/manifest.json)恢复并校验词库。已有成品词库时只需运行第二条命令。

```sh
python3 -B tools/restore_data.py /path/to/dictionary.db
python3 -B tools/restore_data.py --check
```

如果有与清单匹配的全量 APK，也可将第一条命令的输入换成该 APK。脚本只提取 `assets/dictionary.db`，核对数据库和导入兼容文件的 SHA-256，检查条数、位置及 SQLite 完整性。遇到已有的不同数据库会停止。轻量 APK 的索引已精简，不能当作全量数据库输入。

轻量版只需恢复一次数据库。全量版还需 [toli-voice-v2.zip](https://github.com/73wong/mongolian-chinese-dictionary/releases/download/v1.7.0/toli-voice-v2.zip)。下载文件建议保存在源码目录外。日常构建无需审校底稿、历史覆盖文件或词库实验室环境。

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

提交前可单独运行 `python3 -B tools/preflight_repo.py --staged` 检查暂存内容。它会检查误加入的录音、发布产物、内部文档、私钥文件和 Markdown 本地链接。已有自定义 Git 钩子时可把这条命令纳入原流程。若没有自定义钩子，可在本仓运行 `git config --local core.hooksPath .githooks`，让每次提交自动执行检查。

Android 模拟器回归测试（请连接独立测试模拟器并设置 `ANDROID_SERIAL`）：

```sh
export ANDROID_SERIAL=emulator-5554
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
bash tools/android_checks.sh
```

单独检查导航时运行 `bash tools/android_checks.sh navigationOnly`。测试覆盖从设置返回时保留搜索状态，以及从详情返回时恢复查询内容和列表滚动位置。
