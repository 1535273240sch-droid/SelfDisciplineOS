# MistPulse 1.0.1 验证记录

## 构建与交付

工程使用 JDK 17、Gradle 8.10.2、Android Gradle Plugin 8.8.2、Kotlin 2.1.20 和 SDK 35。最低支持 Android 12。安装包的应用 ID 为 `com.mistpulse`，版本代码为 2。

Debug、Android 仪器测试 APK、Release 均构建成功。Release 已开启 R8 代码优化与资源缩减。Debug 与 Release 的 Android Lint 检查均为零错误。离线检查未报告警告。

- 交付 APK 大小为 4,973,973 字节。使用 Android 测试证书签名，适合安装体验。源码包中没有私钥。
- 已通过 apksigner 验签与 zipalign 16 KB 页对齐检查。已检查原生库的 ELF 加载段对齐。
- 已核对成品中的两个桌面组件、Glance 点击回调、后台任务、系统权限和备份开关。APK 未请求 INTERNET 权限。
- 安装包的 SHA-256 为 `a4ba15804cc58b3d6d6233b5d7c1f1d7a3025686ca26725843a9c91682d6fd09`。
- 已在独立的干净源码目录执行 Gradle Wrapper 构建，113 项任务全部完成。

## 自动化测试

共 10 组、47 项本地自动化测试，全部通过，无跳过项。

| 测试 | 检查内容 |
| --- | --- |
| DisciplineTest | 当地日期、睡前和夜间边界、夏令时、顺延位置、进度上限与口令校验 |
| RoomDisciplineTest | 原子勾选、回滚下限、写入失败时整笔撤销、并发、三槽位约束、改绑、删除、跨月和一小时豁免 |
| BoundaryIntegrationTest | 精确和普通闹钟、常驻提醒的发送和撤回、名单校验、排除通信与闹钟应用、合并后的权限和备份配置 |
| EditorFlowTest | 确认窗口附着后再应用模糊、系统拒绝模糊时仍可编辑、Room 文件数据库、关联权重、切换主题、复盘顺延、恢复入口、设置口令及两种桌面卡的预览 |
| DashboardRenderTest | 主页、首次使用引导及两种主题 |
| WidgetLayoutTest | Android 12 和 15 下渲染两种 Glance 卡，检查深浅色、空态、满格、窄屏、睡前倒计时和 160% 字号 |
| WidgetActionTest | 通过 Glance 的实际 PendingIntent 点击圆环，核对数据库中的勾选和撤销 |
| WidgetHostTest | 在同一 AppWidgetManager 测试环境中绑定两张卡，交替勾选到满格并撤销，核对两张卡的计数、权重和跟随系统的颜色变化 |
| NightScreenTest | 夜间倒计时、基本通信入口、固定前确认、取消固定和含前导零的六位数字输入 |
| SuspensionLedgerTest | 不接管已有暂停状态、变更前记账、暂停中断、恢复失败和重试 |

单元和界面测试使用 JUnit、Robolectric 和 Android 原生图形渲染。截图使用测试数据。测试不会在用户的数据库里创建示例记录。

## 安装环境

在 Android 15（API 35）模拟器上覆盖安装 1.0.1 签名包。停止进程后冷启动成功，已查看首页、睡前倒计时与组件选择页。系统识别两种小组件，4 × 4 双层卡已添加到 Launcher3 桌面。

Android 12（API 31）的前一版调试包已完成一次安装环境测试，覆盖创建主线和事项、在两张卡上勾选及撤销。两次操作从点击到测试读出新状态分别耗时 317 和 214 毫秒。这个数值包含模拟器与测试开销。1.0.1 在 Android 12 模拟器上的复测已暂停，未计入本版通过项。

Android 15 测试环境还使用 ADB 对专用测试应用验证过系统的暂停和恢复指令。机主授权下的完整 Root 流程仍待实机确认。

## 仍需在目标手机上验证

- 200 毫秒指从用户触摸圆环到手机桌面实际绘出新状态。模拟器、JVM 测试和应用内部的埋点无法证明所有手机都能达标。
- Root 提供方、厂商后台弹窗策略、屏幕固定的系统确认、Doze 下的提醒精度及设备级服务均需结合实际授权测试。
- 夜间专注、自动打开和 Root 增强都需要机主主动启用。应用不会阻止用户使用 Android 的安全退出和管理功能。

复现方法见 [构建说明](../README.md) 和 [设备验收步骤](OPERATIONS.md)。安装包的签名和权限可用 `tools/verify_apk.py` 复查。
