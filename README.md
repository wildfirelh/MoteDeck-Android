# MoteDeck Android

用 Chromecast / Google TV 蓝牙遥控器刷视频、阅读网页和控制音乐。支持 Android 8.0 及以上系统，无需 Root。这个非官方 Android 项目借鉴了 [HZDavy/MoteDeck](https://github.com/HZDavy/MoteDeck) 的按键编辑和按应用切换功能，使用 Java 与 Android 原生服务独立实现。

**[下载安装包](https://github.com/wildfirelh/MoteDeck-Android/releases/latest)**　·　[版本和校验文件](https://github.com/wildfirelh/MoteDeck-Android/releases)

GitHub 连接困难时，可从 [镜像一](https://gh-proxy.com/https://github.com/wildfirelh/MoteDeck-Android/releases/download/v2.3.0/MoteDeck-Android-2.3.0.apk)、[镜像二](https://ghproxy.net/https://github.com/wildfirelh/MoteDeck-Android/releases/download/v2.3.0/MoteDeck-Android-2.3.0.apk) 或 [镜像三](https://gh-proxy.org/https://github.com/wildfirelh/MoteDeck-Android/releases/download/v2.3.0/MoteDeck-Android-2.3.0.apk) 下载 2.3.0。三个链接对应同一个 APK，任选一个即可。首次安装前请核对 APK 的 SHA-256。

`3678366a1a41ab34834c3654011a9f0fa45efe5ff0d57d0713eb2189d4ca3555`

<p>
<img src="docs/mapping.png" width="31%" alt="点选键位，分别设置单击、双击和长按">
<img src="docs/library.png" width="31%" alt="使用模板、保存副本和迁移按键">
<img src="docs/updates.png" width="31%" alt="自动选择镜像、检查更新和下载">
</p>

## 第一次使用

1. 在系统蓝牙设置中配对遥控器。已连接时无需重复配对。
2. 安装 APK，打开 MoteDeck，点「去开启」。在手机的无障碍设置中找到「MoteDeck 遥控助手」，阅读说明并开启服务。[首次设置示意](docs/setup.png)　1.0 用户需手动覆盖安装一次，原有按键配置会保留。
3. 进入「按键检测」按上下键。确认显示「无障碍服务已收到按键」和「符合设备筛选条件」。如需避免影响外接键盘，点「仅使用这台设备」。
4. 打开抖音标准版的全屏视频流。按下键看下一条，按上键回上一条。默认保留其他按键原功能。
5. 点首页加号添加抖音极速版、浏览器等应用。点应用名称切换要编辑的配置。实际生效的配置跟随前台应用。

部分手机会限制手动安装应用的无障碍设置。开关灰色时，请先核实安装包来源，参阅 [Android 受限制的设置说明](https://support.google.com/android/answer/12623953?hl=zh-Hans)。

## YouTube、Netflix 已能分开识别，黑色语音键没反应

从 2.3.0 起，可以单独开启「黑键蓝牙通道」。有些 Chromecast 遥控器通过独立的蓝牙控制通知报告黑键，普通按键检测可能一直收不到。已能分开识别视频键的用户可以沿用现有的 MonetSU 或 Shizuku 授权。

1. 打开「按键检测」，按一下方向键唤醒遥控器，确认「专用键增强」已连接。
2. 点下方的「黑键蓝牙通道 · 试用」，核对设备名称，点「开启并连接」。该功能默认关闭。
3. 等这一行显示「控制通道已连接，请按黑键」，直接短按并松开右上方的黑色键。无需先点 8 秒测试。
4. 看到「语音助手」和「黑键蓝牙通道已识别」后，点「设置『语音助手』的动作」。先试单击。有些固件只发一次请求，无法判断长按。

<p>
<img src="docs/black-key.png" width="31%" alt="按键检测页中的黑键蓝牙通道">
<img src="docs/black-key-enable.png" width="31%" alt="确认设备与权限后开启并连接">
<img src="docs/black-key-hit.png" width="31%" alt="收到模拟控制通知后可设置语音助手键动作">
</p>

以上为模拟设备演示。若没有出现「语音助手」，请看「黑键蓝牙通道」这一行。

- **连接超时或断开**　按方向键唤醒遥控器，点这一行重连。也可以在这里关闭。
- **没有可核实的地址、系统限制访问或未发现 ATVV 服务**　当前环境无法建立控制通道。其他专用键可继续使用。
- **控制通道已连接，按键仍没反应**　连接成功只代表已订阅。固件可能没有发送可识别的按键通知。可再试一次长按后松开，反馈时请附上这一行的完整提示。也可用下方的 8 秒测试查找普通按键信号，或改用长按确认键。

该功能参考 [Windows 版的控制通知处理](https://github.com/HZDavy/MoteDeck/blob/main/apps/windows/motedeck/src/motedeck/chromecast_voice_receiver.py#L231-L249) 和 [G9N9N 遥控器的实测记录](https://gist.github.com/roylez/82ecf84aed756088ab79da4b33617d9d)。只订阅 ATVV 控制通知，不订阅音频，不发送开麦指令。收到单次请求时按短按处理，收到成对的按下和松开信号时才可区分长按。

## 常驻通知与快捷开关

1. 打开「设置 → 后台运行 → 常驻通知」，阅读说明并允许通知。展开通知可暂停、恢复按键映射或关闭常驻。点通知正文回到设置。
2. 点「添加快捷开关」。若系统没有弹出添加窗口，下拉控制中心，点编辑，把 MoteDeck 拖到常用位置。轻点开关暂停或恢复映射，长按进入设置。无障碍未连接时，轻点也会打开设置。
3. 常驻默认关闭。打开后，前台服务持续显示连接状态，在重启解锁或覆盖升级后尝试恢复。关闭常驻不影响映射。仅添加快捷开关无法保证进程常驻。强行停止、省电策略和厂商后台限制都可能中断服务。若频繁断开，可从「应用详情」检查自启动和电池限制。

<p>
<img src="docs/background.png" width="31%" alt="设置页的后台运行开关">
<img src="docs/notification.png" width="31%" alt="在常驻通知暂停映射和关闭常驻">
<img src="docs/tile.png" width="31%" alt="Android 16 快捷设置中的 MoteDeck 开关">
</p>

常驻和快捷开关的功能分工参考 [GKD 的状态服务](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/androidMain/kotlin/li/gkd/app/service/StatusService.kt) 和 [快捷设置服务](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/androidMain/kotlin/li/gkd/app/service/GkdTileService.kt)，使用本项目的 Java 代码独立实现。常驻不代替无障碍服务，也不会自动启动 MonetSU 或 Shizuku。

## YouTube 和 Netflix 都显示 0 / 240 时

这表示 Android 把两个信号都交给应用作为未知键。2.1.0 不再沿用旧版对 0 / 240 的猜测，之前给 YouTube、Netflix 各自设置的动作仍保留。普通模式可点「使用共享键」，给两颗键共同设置单击、双击和长按。同一设备、同一来源的其他 0 / 240 信号也会触发这些动作。

**专用键增强**默认关闭。普通按键和抖音翻页无需额外授权工具。需要区分这两个键时，可按以下步骤尝试。

1. 在已安装的 MonetSU 中启动兼容 Shizuku 的 ADB 服务，或使用 [Shizuku 13 或更高版本](https://shizuku.rikka.app/zh-hans/download/)，按[官方指南](https://shizuku.rikka.app/zh-hans/guide/setup/)用无线调试配对并启动。无线调试需 Android 11 或更高版本，手机重启后请检查授权服务是否运行。只需启动其中一个工具。本功能要求 ADB 模式。
2. 确认 MoteDeck 无障碍服务已开启且映射未暂停。进入「按键检测」，按一下遥控器方向键。核实显示的是要控制的蓝牙遥控器。
3. 点「专用键增强」下标有 MonetSU / Shizuku 的卡片，阅读说明后授权。两种工具均可授予应用较高的 ADB 权限，请先核实安装包来源。如果设备名称不对，请取消。
4. 显示已连接后，依次按 YouTube 和 Netflix。两次都显示「增强已识别」且名称不同，才表示可以独立配置。点「设置动作」或返回映射页，选择目标应用，给两键分别设动作。增强连接时，此遥控器的 0 / 240 共享动作停用。

### 用 8 秒测试查找黑键的普通按键信号

增强连接后，点「测试黑色语音键」。8 秒内只按这颗黑键并松开。短按和长按可以分两轮测试。若系统助手弹出，返回检测页查看结果。若之前已经测试过且没有信号，直接试用上方介绍的「黑键蓝牙通道」。

- 显示「语音助手」时，可进入动作设置。系统可能同时启动助手。
- 显示「发现候选信号」时，确认只按了黑键，点「绑定为黑色语音键」。每台遥控器可保存一个增强语音键编号。若与搜索键共用信号，搜索键也会被识别为语音键。在「专用键增强」菜单中可以清除。[查看候选信号示例](docs/voice.png)
- 显示「增强检测未连通」时，检查授权工具、无障碍服务、映射是否暂停和遥控器连接，等到增强已连接后重新测试。
- 两种通道均没有可用信号，或只收到没有独立编号的 240 时，无法可靠地区分。可点「改用长按确认键」启动手机语音转文字或系统助手。设置长按后别忘了按需设置单击。

<p>
<img src="docs/shared.png" width="31%" alt="普通模式下，两键都为 0 / 240">
<img src="docs/youtube.png" width="31%" alt="增强模式识别到 YouTube">
<img src="docs/netflix.png" width="31%" alt="增强模式识别到 Netflix">
</p>

这些截图来自模拟蓝牙输入测试。增强功能根据 [Windows 版记录的遥控器编号](https://github.com/HZDavy/MoteDeck/blob/main/apps/windows/motedeck/src/motedeck/remote_layout.py#L171-L179)，识别 Linux 240 搭配 HID Consumer 0x77、0x78 的事件。语音键支持 Linux 582、583 以及 240 搭配 0xCF 或 0x1CB 的事件。增强测试还可手动确认搜索键 217 或带特定 HID Consumer 编号的 240。实际固件可能使用其他信号。[Windows 版还使用独立的蓝牙语音通道](https://github.com/HZDavy/MoteDeck/blob/main/apps/windows/motedeck/src/motedeck/chromecast_device_windows.py#L217-L245)，[Android 蓝牙服务对该通道的访问设有限制](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/gatt/GattService.java#2936)。实际可用性取决于系统和遥控器固件。

若提示找不到唯一设备、读取中断或仍只显示同码信号，确认 MonetSU 或 Shizuku 正在运行并核对所选遥控器。点「专用键增强 → 重新连接或授权」可重试。手机系统可能限制读取，或没有保留独立编号。可在同一菜单关闭增强，改用共享键。

增强模式在本机通过 [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 检查输入设备元数据，匹配唯一的指定蓝牙设备，只从该设备节点读取按键流。平时只转发匹配的三种专用键信号。用户主动测试黑色语音键时，8 秒内还可返回一个候选编号或缺少编号的提示。手动确认的编号仅保存在本机。不记录原始按键或上传设备信息。暂停映射、锁屏、关闭增强或断开设备后停止读取。可在授权工具中撤销授权。[Shizuku API 许可](app/src/main/assets/Shizuku-API-LICENSE.txt)

开启黑键蓝牙通道后，授权进程会核对自身的系统蓝牙权限，并两次匹配所选输入设备的节点与地址。只连接已经配对的目标设备，不主动扫描，地址只在本次连接中使用。若系统没有为授权进程初始化蓝牙模块，会尝试调用系统内部的蓝牙初始化接口。部分系统不提供此接口或限制调用。启用此功能可能增加耗电，锁屏或暂停映射会断开控制通道，增强重新连接时会尝试恢复。

## 自定义遥控器

- **键位**　点示意图、切换到列表，或在映射页直接按外接遥控器选键。提供方向环和确认、返回、助手、主页、静音、YouTube、Netflix、电源、输入源和侧边音量加减共 15 个键位，还有更多控制键可选。
- **专用键**　例如先点图上的 YouTube，再点「识别此键」，按下实体键，核对设备和信号后确认绑定。[识别示例](docs/detect.png) 使用模拟输入设备。固件可能使用不同键码，同一设备的相同键码和扫描码只能对应一个键位。
- **触发方式**　只配置单击时立即执行。双击间隔小于 300 毫秒，长按至少 520 毫秒。配置双击或长按后会接管整次按键，若未指定单击动作，单击不再执行原功能。
- **触控**　支持四向滑动、中央单击、双击、长按和按屏幕比例指定点击位置。鼠标模式用方向键移动指针，确认键点击，返回键退出。切换应用或 30 秒无操作后自动退出。
- **快捷操作**　播放暂停、切歌、快进快退、媒体音量、静音、最近任务、通知、快捷设置、截屏、锁屏、启动应用、打开 HTTPS 网址、调用系统助手。可用性取决于系统和播放器，锁屏与截屏需要 Android 9 或更高版本。
- **语音**　使用手机麦克风和系统识别服务转文字，可以编辑、复制、分享或搜索。系统服务可能联网。此版本尚未接入遥控器专有麦克风、Windows 驱动、离线 SenseVoice、Quicker 或米家联动。

## 模板与配置

| 模板 | 方向键 | 确认键 |
| --- | --- | --- |
| 短视频 | 上下换视频，左右翻图 | 点屏幕中央 |
| 网页阅读 | 上下滚动，左键返回，右键点中央 | 开启鼠标模式 |
| 音乐播放 | 上下调音量，左右切歌 | 播放或暂停 |

通用映射默认关闭。开启后，未单独设置的动作可以沿用通用设置。关闭某个应用的开关可让该应用保留系统行为。套用模板会替换当前配置，建议先在配置库保存副本。副本可以改名、删除和套用到其他应用。

配置库可导出 JSON 文件，在另一台手机导入。文件明文包含各应用的按键、网页地址和滑动时长。导入会替换当前配置并暂停映射，核对后点「恢复」。设备绑定、按键识别记录和本机副本不随文件迁移。无法直接载入 Windows 配置文件。

## 版本更新与隐私

从 2.0 开始，在「设置 → 版本更新」可以手动检查、更改来源或关闭自动检查和自动下载。默认由系统每天安排检查，打开应用时也会补查。实际时间受省电设置影响。新版本可在非计费 Wi-Fi 下自动下载，打开应用时提示，安装仍需本人确认。

自动模式仅连接镜像。从 2.0.1 开始，应用通过 gh-proxy.com、ghproxy.net 和 gh-proxy.org 检查 GitHub 最新正式版附件及 main 分支中的 update.json，另通过 jsDelivr 检查分支文件。若各站缓存时间不同，应用会在等待窗口内选择通过验证的最高版本。下载 APK 时优先使用返回该版本的代理镜像，失败时换源。jsDelivr 只提供清单。

「设置 → 更新来源」可以固定某个镜像，也可以手动选择 GitHub 直连。[查看更新提示示例](docs/upgrade.png)。第一次从应用内安装更新时，系统可能要求授权安装应用，授权后还需在系统安装界面点「更新」。

已安装最新版时，点「检查更新 → 校验本版安装包」可核对当前版本。若手机上已有校验通过的同一安装包，会复用缓存。切换镜像后，清单来源和缓存安装包的来源可能不同。

第三方镜像可见 IP 和请求地址，可能有缓存或临时不可用。更新请求不包含按键、设备绑定或应用配置。客户端使用已安装版本的证书验证清单签名，再核对长度、SHA-256、包名、版本和 APK 签名。验证失败时拒绝安装。首次安装请使用可信来源。

无障碍服务接收硬件按键及窗口的包名，具备操作屏幕和显示指针的能力。应用不请求读取屏幕节点，不保存按键历史。蓝牙配对由系统管理。仅在主动开启黑键蓝牙通道后，应用才会通过授权服务连接遥控器的蓝牙控制服务。配置保存在手机应用私有目录。要停止接收事件，请到系统设置关闭服务。

## 常见问题

- **图中有按键，按实体键无反应**　系统可能保留主页、电源和语音助手键。部分红外按键不发送蓝牙信号。Android 未传递的按键无法重映射。若只有音量键能识别，可让音量加减分别控制上一条和下一条。
- **只有当前页面收到按键**　确认服务已连接，并排查其他按键映射服务的冲突。更换设备后检查「设置 → 输入设备」。
- **滑动后弹回**　关闭评论面板，在全屏视频流测试，将滑动时长从 220 毫秒缩短到 160 毫秒试试。
- **无法更新**　到「设置 → 更新来源」选择其他镜像，再点「检查更新」。

## 构建和发布

使用 JDK 17、Android SDK 36、Build Tools 36.0.0 和 Gradle Wrapper。在 Android Studio 打开根目录，或运行以下命令。

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
~~~

维护者在 Windows 上使用 PowerShell 7.2+，设置 ANDROID_HOME 并将 JDK 的 bin 加入 PATH。修改 app/build.gradle 中的 versionCode 与 versionName，更新 release-notes.txt，运行 `.\build-apk.ps1`。脚本生成 dist 下的 APK、SHA-256 校验文件与根目录的签名 update.json。首次构建会在用户目录的 .android/motedeck-local 下生成密钥，密码由 Windows DPAPI 保护。覆盖升级需要原始签名。不要提交私钥或密码。

发布时将 APK、校验文件和 update.json 一起放到对应标签的 GitHub Release，例如标签 `v2.3.0` 和文件 `MoteDeck-Android-2.3.0.apk`。设为最新正式版，确认下载可用后，再将同一份 update.json 发布到 main，并更新文首的镜像链接和摘要。自行分发请修改 ReleaseSources.java 的仓库地址，并使用独立的应用 ID 和签名。

若发布后 jsDelivr 仍提供旧清单，可用 [jsDelivr 的缓存刷新工具](https://www.jsdelivr.com/tools/purge) 刷新 `https://cdn.jsdelivr.net/gh/wildfirelh/MoteDeck-Android@main/update.json`。在镜像上抽查签名清单和 APK 是否与发布附件一致。

测试覆盖 84 项单元测试，以及 Android 16 模拟器上的外接输入、触控、配置导入导出和从 2.0.0 经镜像下载并升级到 2.0.1 的流程。2.1.0 已使用 Shizuku 13.6、模拟蓝牙输入和独立触控测试应用，验证视频键分开映射及共享键模式。2.2.0 在 Android 16 模拟器上验证了从 2.1.0 覆盖升级、常驻通知、快捷开关、划掉最近任务、重启后恢复通知，以及 MonetSU ADB 模式下的模拟按键识别和绑定。

2.3.0 使用两台 Android 16 模拟器和 MonetSU ADB 服务验证了蓝牙控制通知、黑键触发点击、锁屏断开和解锁重连，以及视频键的独立识别。模拟输入设备没有蓝牙地址，因此只在独立测试工程里将它关联到已配对的模拟遥控器。正式签名包另行验证了从 2.2.0 覆盖升级、保留增强授权及原有映射、地址不可用时提示且视频键仍可用。尚未在红米 K80 或一加 Ace 3 Pro 与实体 Chromecast 遥控器上验证。
