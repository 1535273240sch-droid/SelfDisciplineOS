# MistPulse · 紫雾灰

一款面向 Android 12 及以上版本的离线桌面小组件。每月最多设定三条主线，每天只保留三件事。勾选或撤销时，事项、月度进度和打卡记录一起更新。

**1.0.1 · Android 12 及以上**

[下载安装包 APK](https://github.com/1535273240sch-droid/SelfDisciplineOS/raw/refs/heads/mistpulse/downloads/MistPulse-1.0.1.apk) · [查看中文图解指南](downloads/MistPulse-Guide.pdf) · [校验文件 SHA-256](SHA256SUMS.txt)

本版修复了编辑窗口在 Android 15 上冷启动时可能闪退的问题。APK 使用测试证书签名。需要自行编译时，请检出 `mistpulse` 分支并使用 Android Studio 打开项目根目录。

<p>
  <img src="app/src/main/res/drawable-nodpi/widget_preview_large.png" width="320" alt="浅色双层卡预览" />
  <img src="app/src/main/res/drawable-night-nodpi/widget_preview_large.png" width="320" alt="深色双层卡预览" />
</p>
<p>
  <img src="app/src/main/res/drawable-nodpi/widget_preview_compact.png" width="320" alt="浅色执行卡预览" />
  <img src="app/src/main/res/drawable-night-nodpi/widget_preview_compact.png" width="320" alt="深色执行卡预览" />
</p>

以上为使用示例数据渲染的 Glance 界面，安装后不会写入示例数据。

## 开始使用

1. 安装 APK，打开 MistPulse。点「设定第一条主线」，填写名称、目标次数和颜色。
2. 点「添加第一件事」。默认关联本月首条主线，每次推进 1 个单位。也可以更改权重，或选择「仅限今天」。
3. 点「添加到桌面」，选择 4 × 4 双层卡或 4 × 2 执行卡。也可长按桌面空白处，打开「小组件」，找到 MistPulse。
4. 点事项左侧圆环打卡，再点一次撤销。点文字编辑事项，点月度区管理主线。满格后点亮当日圆点，取消睡前提醒。
5. 如需定时提醒，在「设置 → 系统权限」中打开通知及「闹钟和提醒」。夜间专注单独启用。

支持跟随系统、浅色、深色。无账号、无网络同步、无导出和云备份功能。清除应用数据或卸载会删除本地记录。WorkManager 会合入读取网络状态的权限。最终 APK 不申请联网权限，任务和口令均只在设备上处理。

## 作息和复盘

| 默认时间 | 行为 |
| --- | --- |
| 08:00 | 解除专注并恢复应用。昨日尚未复盘时，先处理未完成事项。 |
| 白天 | 可在桌面直接勾选，也可在悬浮窗中新增、改绑或删除。 |
| 22:30 | 未满格时显示莓紫边框和距零点倒计时。在系统允许时发送持续通知。 |
| 00:00 | 按本地自然日切换。昨日有记录且不足三件时，需先选原因，逐项顺延或放弃，随后才能继续录入和打卡。 |

提醒与专注起止时间可调，结算时间固定为当地零点。首次安装不会凭空产生昨日复盘。跨月顺延保留事项和顺延次数，解除旧月份的主线绑定。当日已有事项不会被顺延覆盖。已完成的事项改绑、修改权重或删除时，主线累计同步校正。

## 夜间专注与安全

夜间专注默认未激活。请先设置独立的 6 位数字口令，选择要限制的应用，并按需开启相应权限。口令经独立随机盐和 PBKDF2-HMAC-SHA256 派生后保存在本地。连续 5 次错误会暂停尝试 1 分钟。临时解锁有效 60 分钟，期满后按当前作息恢复。

- 授权悬浮窗后可显示复盘或专注入口。在「设置 → 系统权限」中另行开启「自动打开复盘或专注页」，设备亮屏且已解锁时会尝试直接打开相应页面。
- 启用无障碍服务后，在专注时段打开名单内应用会进入休息页。服务只匹配前台应用包名，不读取屏幕文字、键盘或通知。
- **固定专注页**使用 Android 自带的屏幕固定功能。点按并通过系统确认后可以减少应用切换。点「取消固定」或按系统手势即可退出。打开闹钟、拨号、短信或管理专注时，会先请求取消固定。
- **Root 增强**仅在机主明确授权、精确闹钟可用并启动专注后，对当前主用户选中的第三方游戏、视频和音频应用执行系统暂停。系统应用、桌面、闹钟、电话、短信和 MistPulse 自身排除在外。其他用户空间使用兼容模式。
- **恢复应用**时，可点击专注页左下角「紧急解锁」，或在「管理专注」中关闭专注。请在撤销 Root、强行停止应用、清除数据或卸载之前先关闭专注，确认已恢复所有应用。系统暂停可能在进程结束后继续生效，详见 [恢复说明](docs/OPERATIONS.md)。

应用不会替换系统锁屏、禁用系统退出手势或干预权限管理与卸载。后台弹窗受 Android 和厂商策略限制。设备未授予显示权限、处于系统锁屏或熄屏时，通过小组件、通知与下次进入应用时的复盘入口完成流程。Android 14 及以上允许用户移除部分持续通知。

## 工程和构建

使用 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。打开本目录即可在 Android Studio 中同步。首次构建需要从 Google Maven、Maven Central、JitPack 和 Gradle 获取依赖。应用运行时无需联网。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleDebugAndroidTest
# 已连接独立的空白测试设备时
./gradlew :app:connectedDebugAndroidTest
```

本地测试截图保存在 `app/build/reports/widgets/` 和 `app/build/reports/screens/`。

调试安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。运行 `./gradlew :app:assembleRelease` 可生成开启 R8 和资源缩减的未签名版本，位于 `app/build/outputs/apk/release/app-release-unsigned.apk`。Windows 可把命令中的 `./gradlew` 换为 `gradlew.bat`。

随附的可安装 APK 使用测试证书。希望长期维护自己的版本时，建议在首次记录前，使用 Android Studio 的 Generate Signed App Bundle or APK 向导，以自己的密钥签名并妥善保管密钥。使用不同证书的同包名应用通常无法直接覆盖安装，卸载会清除记录。工程不包含签名私钥。

可用 Python 3.9 及以上版本和 Android Build Tools 离线检查已签名 APK。设置 `ANDROID_HOME` 后，在工程目录运行以下命令。脚本会核对签名、文件对齐、权限、备份开关、关键组件和回调类，并输出证书及安装包的 SHA-256。

```sh
python3 tools/verify_apk.py /path/to/MistPulse-1.0.1.apk
python3 tools/verify_apk.py --debug app/build/outputs/apk/debug/app-debug.apk
```

| 目录 | 内容 |
| --- | --- |
| `app/src/main/java/com/mistpulse/data` | Room 表、DAO、原子事务和仓库 |
| `domain` | 日界、时段、进度、顺延和口令校验 |
| `widget` | Glance 组件、原生倒计时、勾选操作和离屏磨砂图层 |
| `ui` | Compose 编辑窗、复盘、专注页和权限设置 |
| `constraint` | AlarmManager、WorkManager、提醒、可选 Root 及兼容服务 |
| `app/schemas` | Room 导出的数据库版本定义 |
| `app/src/test` | Kotlin 逻辑、SQLite 事务、Compose 交互和 RemoteViews 渲染测试 |
| `app/src/androidTest` | 安装环境下的交互测试 |

更多内容见 [运行与验收](docs/OPERATIONS.md) 和 [测试记录](docs/VERIFICATION.md)。
