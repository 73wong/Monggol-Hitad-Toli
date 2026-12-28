# Android 发布签名

v1.2.0 的 APK 由 Android Debug 证书签名。后续本地 Release 构建使用 [Android 签名轮换](https://developer.android.com/tools/apksigner)，在一个 APK 中按系统版本选择证书，方便原用户直接更新。全量版与轻量版使用相同的应用 ID 和签名方案。

| 适用范围 | 证书 | 证书 SHA-256 指纹 |
| --- | --- | --- |
| v1.2.0 和轮换后 Android 8.0–12L | Android Debug | `9e6d94a013d323e9a30df9a282bc38c173de98b3ca38a489f6715c743ef912bf` |
| 轮换后 Android 13 及以上 | Toli Android Release | `d32d03244a4cc2f6f48647c0dd2e06c4719a501e6c3a33b58dafe103959b4a0e` |

签名轮换通过旧密钥授权新证书继承应用数据。旧系统仍依赖旧私钥，应同时保护两把密钥。Android 13 及以上安装新签名后，旧签名没有回滚权限，不能指望用原调试包覆盖回退。建议在独立模拟器调试，覆盖升级前建议[单独导出收藏](import-guide.md)。词库 ZIP 不含收藏和查词记录，请勿卸载后再装。

## 维护者本地构建

准备 JDK 21、Android SDK Build Tools 36.0.0、Python 3.9+ 和已恢复的全量数据。按[全量版构建说明](offline-distribution.md#语音包-v2)准备 v2 包，在已配置密钥的 Mac 上从项目根目录运行以下命令。依赖已缓存时可加 `--offline`。

```sh
python3 tools/build_signed_release.py
```

发布前在 `app/build.gradle` 核对 versionName，将 versionCode 提高到上次发布值以上。确认数据分发授权并测试覆盖升级。缺少成品语音包时请按[构建说明](building.md)下载，脚本不会现场转码。

脚本先运行仓库检查、成品库校验、单元测试和资源大小检查，再构建两个 Release APK。密码从 macOS 钥匙串读取，经标准输入交给 apksigner。生成后核对应用 ID、版本、两套证书指纹、内置数据库摘要和导入兼容表。轻量库与全量库逐行比对词目和搜索值。全量 APK 逐个比对 v2 包内录音，轻量 APK 必须不含录音。

每次准备发布都会在 `release/prepared/` 下生成独立的版本目录。检查未通过时不保留半套附件。脚本不改 Git、标签或远端发布。

1. 脚本用同一份统计生成 `RELEASE.md`、`README-stats.md`，同步更新两份 README 和构建指南中的版本、下载链接、大小及词库信息。如果本地已有同名 Git 标签且词库校验值不同，脚本会在签名前停止，提醒更新版本号。首次准备新版本时，脚本还会将草稿写入 `docs/releases/v版本号.md`。请补上改动和升级说明。重新打包会保留已有版本说明，请对照新的 `RELEASE.md` 核对附件与统计。
2. 确认提交与本次构建的源码、清单一致。发布到 GitHub 时使用同一标签和说明正文，只上传 `assets/` 内的五个文件。两个 APK、`toli-voice-v2.zip` 和 `dictionary.db` 都列入 `SHA256SUMS`。
3. 在同一版本的源码目录核验。将下方路径换成脚本输出的附件目录。第一条检查完全离线，第二条还需本地 Git 标签和 GitHub CLI，读取远端标签、发布状态、说明正文及五个附件的大小和 SHA-256。GitHub 未提供摘要时会报错。

```sh
assets=/path/to/assets
python3 -B tools/build_signed_release.py --verify-dir "$assets"
python3 -B tools/build_signed_release.py --verify-dir "$assets" --published
```

也可独立核对校验清单和证书指纹。

```sh
cd "$assets"
shasum -a 256 -c SHA256SUMS
for apk in toli-full.apk toli-lite.apk; do
  "${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/36.0.0/apksigner" verify --print-certs "$apk"
done
```

## 备份和换机

- 维护者密钥目录为 `~/.android/toli-signing/`。保留 `release.p12`（别名 `toli`）、`legacy.p12`（别名 `legacy`）和 `lineage.bin`（轮换证明）。两个密钥库使用同一个随机密码。脚本不依赖 SDK 的默认调试密钥文件。
- 在「钥匙串访问」中找到 `Toli-Android-Release`，服务为 `org.example.mongoldictionary.release`，账户为 `toli-signing`。把密码单独存入可信密码管理器，并把三个文件复制到另一台设备或离线加密存储。仅在同一台电脑保存副本无法防范整机丢失。
- 换机时恢复上述目录和三个文件，目录权限设为 700，文件权限设为 600。在登录钥匙串恢复同一服务、账户和密码。重建后对照上表验证两个指纹。遇到不符先检查备份，不要重新生成密钥替换。
- 仓库只需记录公开指纹。私钥、密码和备份均不应提交、随发布附件上传或粘贴到问题报告中。第三方构建请使用自己的签名。
