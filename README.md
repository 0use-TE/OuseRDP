# OuseRDP

让安卓平板，接上你的 Windows 工作台。

OuseRDP 是基于 [iiordanov/remote-desktop-clients](https://github.com/iiordanov/remote-desktop-clients) 的 Android RDP 客户端 Fork，聚焦平板上的触摸、外接键盘和持续连接体验，由 [0use-TE](https://github.com/0use-TE) 维护。

[下载最新版](https://github.com/0use-TE/OuseRDP/releases/latest) · [项目网站](https://0use.net/remote-desktop-clients/) · [使用与构建](#开始使用) · [上游文档](docs/UPSTREAM.md)

![OuseRDP 电脑列表，使用演示连接信息](site/assets/connections.png)

## 与 OuseDeskKeys 协同

v0.1.20 起可搭配 [OuseDeskKeys v0.1.11 或更新版](https://github.com/0use-TE/OuseDeskKeys/releases/latest)。请安装同一签名的版本并分别启用两个无障碍服务。协同默认开启，可在「键盘检测与映射」关闭。

远程会话获得输入焦点且 Windows 或自定义模式生效时，DeskKeys 暂停本地快捷键。按 Ctrl+Alt+F12（默认）切回 Android 或移开焦点后恢复。按键检测期间同样让行。两个应用同步窗口控制状态和明确设置的本地组合键例外，不传递实时按键内容。

### v0.1.21 会话设置

- 「键盘检测与映射 → 组合键映射」提供 18 组快捷键，可选其他 Windows 组合键。配合 DeskKeys v0.1.12，Win+D、Win+数字及 Ctrl+Alt+A/W/M 还可交给 DeskKeys。请启用自定义模式并在 DeskKeys 开启对应功能，截图组合需要与 DeskKeys 设置一致。未匹配的按键继续走原有映射。
- 按悬浮球打开「自定义工具」，按勾选顺序排列。通过「此电脑偏好」选择拖动合并、防误触、闲置半隐藏、高刷新率、详细性能数据及弱网降分辨率。这些选项默认关闭。绘图时请保留完整拖动轨迹。「分辨率」可为不同电脑设置独立上限，需要启用动态分辨率和服务端支持。
- 性能浮层显示 TCP 建连时间、客户端绘制 FPS 和应用总接收速率。详细模式增加每秒输入队列等待及画面复制的峰值。这些指标不能直接衡量按键到画面变化的延迟。弱网选项使用每 10 秒一次的 TCP 探测，连续 3 次至少 180 ms 时将最长边限制在 1600 像素，连续 4 次低于 90 ms 后恢复。未知结果不触发缩放。


### v0.1.23 触摸板手势

在「显示与设置 → 触摸板手势」分别设置三指和四指的目标，可选择 Android、Windows 或关闭。锁定鼠标后，触摸板上报独立触点时按下表处理。未锁定时保留系统处理，触摸屏的兼容模式手势单独设置。

| 默认手势 | 左右滑动 | 上滑 | 下滑 |
| --- | --- | --- | --- |
| 三指 | 切换 Android 应用 | 最近任务 | Android 桌面 |
| 四指 | Alt+Tab 或 Alt+Shift+Tab | Win+Tab | Win+D |

- 单指移动指针，双指竖滑滚动。多指动作在手指全部抬起后执行一次。轻微移动、斜滑和取消操作不会触发切换。
- 打开最近任务、按方向切换 Android 应用需要启用 OuseRDP 无障碍服务。横滑会尝试在主显示屏全屏会话中模拟系统底部导航横滑。若系统不支持或未切走，会将当前任务移到后台，显示上一个任务或桌面，两个方向的回退行为相同。
- 某些触摸板由固件直接生成鼠标或快捷键事件，客户端无法从这些事件还原触点数量。可取消鼠标锁定以使用设备原生手势。

### v0.1.22 鼠标锁定

在 Android 8.0 及以上，连接 Windows 后点悬浮球，选择「锁定鼠标，防止误触上下系统栏」。设置按电脑保存，默认关闭。锁定使用系统指针捕获，Windows 光标可以到达远程桌面边缘，安卓本地鼠标不再跟随移动。系统仍保留触屏手势。

- 用手指点悬浮球或同时按鼠标右键和中键打开控制面板，选择「取消鼠标锁定」。
- 切到 Android 键盘模式（默认 Ctrl+Alt+F12）、离开会话或断开连接时释放。回到聚焦的远程模式后重新请求锁定。
- 系统可能拒绝捕获或主动解除。普通鼠标模式仍可用。

## 为平板使用做的改进

- **简单连接**：添加电脑、保存连接配置，点选进入远程桌面。
- **共享文件夹**：在 Windows 打开 `\\tsclient\OuseRDP`，双向复制文件、视频和整个目录；安卓端支持导入、批量保存与取消，见 [使用说明](OuseRDP-app/SHARED_FOLDER.md)。
- **原生触摸**：通过 RDP 触摸通道传递多点触摸，服务端支持时可使用触摸应用；通道未连接时使用兼容操作。
- **键盘路由**：捕获 Win、Alt+Tab 等 Windows 快捷键；Ctrl+Alt+F12 在 Windows 与安卓键盘之间切换，安卓模式显示大字提示。
- **后台保持连接**：切换安卓应用时，通过前台服务维持会话，并提供连接通知。
- **断线恢复**：已连接会话中断后自动重试，网络恢复后继续尝试，也能手动重连。
- **显示与滚动**：调整远程分辨率、Windows 显示缩放和滚动灵敏度；服务端支持时可跟随窗口调整分辨率。本地使用 32 位颜色缓冲，画面更新随屏幕刷新合并。

![OuseRDP 设置](site/assets/settings.png)

## 安装与更新

在 [GitHub Releases](https://github.com/0use-TE/OuseRDP/releases/latest) 下载正式签名 APK。多数新款安卓手机和平板可选 `arm64-v8a`，不确定时选 `universal`。如果已安装不同签名的调试版，请先记录连接和设置并另存本地文件。卸载旧版会删除应用数据。

从 0.1.18 起，打开电脑列表时默认每天向 GitHub 检查一次正式版。设置中的「应用更新」可关闭自动检查或立即检查。检查失败后从 5 分钟开始退避重试，可跳过指定版本或手动检查。发现新版后，确认才会下载。中断后重新选择下载会尝试续传。应用会核对文件大小、SHA-256、包名、版本及签名。请保存远程会话中的工作，再根据安卓提示授权并确认安装。

## 开始使用

1. 在 Windows 电脑开启远程桌面，并确认账户具有远程登录权限。
2. 让平板能够访问电脑的 RDP 地址，可使用局域网或自己的 VPN 网络。
3. 在 OuseRDP 中点击“添加电脑”，填写地址和账户后连接。
4. 使用外接键盘时，在安卓无障碍设置中启用“OuseRDP 键盘快捷键”。

默认键盘控制 Windows。按 **Ctrl+Alt+F12** 交给安卓，再按一次恢复；鼠标与触摸仍用于远程桌面。F1–F12 在部分联想键盘上仍可能触发系统功能，实机适配尚未完成。

Windows 需要支持作为 RDP 服务端的版本，例如专业版或企业版。后台服务与自动重连的行为见 [BACKGROUND.md](OuseRDP-app/BACKGROUND.md)，触摸见 [TOUCH.md](OuseRDP-app/TOUCH.md)，键盘见 [KEYBOARD.md](OuseRDP-app/KEYBOARD.md)。

## 0.1.19 操作指南

- 在「设置 → 键盘检测与映射」点「检测一个按键」，按外接键盘上的实体键，再选目标键。选择「交给 Android」可保留本地操作。检测只处理本次按键，不保存输入历史。固件没有上报的 Fn 组合或系统提前处理的按键无法映射。
- 点击会话悬浮球打开面板，可选 Windows、Android 或自定义映射，发送 Win、Esc、Tab、Alt+Tab、Alt+F4、Ctrl+Alt+Del、截屏和 F1–F12。长按悬浮球切换本地和远程键盘，直接拖动则吸附到最近的屏幕侧边。默认切换快捷键可改为 Ctrl+Alt+F1 至 F12。
- Windows 原生触摸优先。切换至兼容模式后，三指轻点默认打开 Windows 屏幕键盘，横滑切换窗口。两种动作可在设置里单独调整或关闭。
- 性能浮层默认关闭。开启后，FPS 表示本地画布绘制次数，下载速率统计本应用的接收流量，TCP 时间来自每十秒一次到当前服务器或网关的额外连接探测，不代表端到端操作延迟。网络策略可能禁止探测或记录这些连接。
- 电脑列表中点击连接，长按或点「更多」可收藏、置顶、分组。点「迁移」导出或导入明文 JSON（最多 500 台、1 MiB）。导出包含地址、账号、重定向选项和分组标记，不包含密码、证书信任、共享文件或全局键位。请妥善保存并只导入可信文件。
- 外观可选择浅色、深色或跟随系统。断线重连时保留上一帧，恢复后继续显示远程桌面。

## 键盘服务恢复

应用在前台检查无障碍连接。连续两次检查失败后，会话窗口会接手仍能收到的按键。系统保留的快捷键可能仍需重开「OuseRDP 键盘快捷键」。失联时可从会话控制面板查看恢复方法。若状态正常但按键卡住，可在设置中选择「重置按键状态」。再次遇到异常时，请先从设置导出诊断日志，详见 [ACCESSIBILITY.md](OuseRDP-app/ACCESSIBILITY.md)。

## 构建

当前版本为 **0.1.19**。参阅 [共享文件夹](OuseRDP-app/SHARED_FOLDER.md)、[图片复制](OuseRDP-app/CLIPBOARD.md) 和 [稳定性验收记录](OuseRDP-app/STABILITY.md)。使用 JDK 21、Android SDK，以及上游构建流程准备的 FreeRDP 和其他原生依赖，完整依赖准备步骤保留在 [上游构建文档](docs/UPSTREAM.md)。本仓库不包含完整原生依赖产物。

Windows 上先设置 `JAVA_HOME` 与 `ANDROID_HOME`，再构建触摸桥接库和 APK：

```powershell
.\remoteClientLib\src\main\cpp\build-touch.ps1 -NdkRoot C:\path\to\android-ndk
.\gradlew.bat :bVNC:testDebugUnitTest :OuseRDP-app:testDebugUnitTest :OuseRDP-app:assembleDebug
```

APK 输出位于 `OuseRDP-app/build/outputs/apk/debug/`。原生桥接库需要与 FreeRDP 预编译库的版本、ABI 保持一致。

发布更新时同步递增 `versionCode` 和三段数字的 `versionName`，运行 `:OuseRDP-app:assembleRelease`，使用同一正式密钥签名。以 `vX.Y.Z` 为标签发布正式版，并将各架构附件命名为 `OuseRDP-X.Y.Z-<ABI>.apk`，其中通用包的 ABI 为 `universal`。上传完成并确认 GitHub 提供 SHA-256 摘要后再设为 Latest。

## 网站

介绍页源码位于 [`site/`](site/)。[`pages.yml`](.github/workflows/pages.yml) 使用 GitHub Actions 发布 GitHub Pages；推送网站文件后自动更新，也可手动运行。

## 来源与许可

本 Fork 基于 Iordan Iordanov 及其他贡献者维护的 remote-desktop-clients，保留原有历史、版权与许可声明。OuseRDP 的界面、输入和连接管理改动由本 Fork 维护，相关修改记录见 Git 历史。

整体遵循 [GPL v3](LICENSE)。仓库中部分第三方代码另有 MPL、LGPL 等许可，继续适用其原始声明，详见 [COPYRIGHT-bVNC](COPYRIGHT-bVNC) 及各模块许可文件。
