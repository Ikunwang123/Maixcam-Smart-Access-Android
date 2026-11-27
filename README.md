# MaixCAM 智能门禁与氛围灯系统

Android 手机端与 MaixCAM 视觉终端协同工作的课程设计项目。手机通过局域网查看实时画面、管理人脸、发送门锁和灯光指令，并查看设备状态及本机通行统计。

## 功能

- 本机账号注册与登录、设备 IP 和端口配置。
- HTTP MJPEG 实时画面、人脸登记与删除。
- 远程开门、视频页面前台自动开门、陌生人告警。
- 串口灯光开关控制和场景开关设置。
- 设备状态与诊断：状态回复、请求往返时间、运行时长、人脸数量、摄像头状态等。
- 通行统计与 CSV 导出：日期、方式、姓名筛选，近七天趋势图。
- MaixCAM 屏幕显示当前 Wi-Fi IP、TCP 和实际视频端口，每 2 秒检查 IP 变化。

## 系统组成

```text
Android App ←── TCP JSON（8888）──→ MaixCAM
Android App ←── HTTP MJPEG ─────── MaixCAM 摄像头
                                  │
                                  └── UART ──→ 门锁与灯光执行模块
```

人脸推理在 MaixCAM 上运行，手机无需打包人脸模型。视频页面使用系统 WebView，已移除未使用的 VLC 和 ExoPlayer 依赖。

## 安装包下载与体积

在仓库 [Releases](https://github.com/Ikunwang123/Maixcam-Smart-Access-Android/releases) 中下载课程联调用的调试 APK。

2026-11-27 移除未使用的 VLC 和 ExoPlayer 依赖后，APK 从约 189.7 MB 降到约 5.9 MB（减少约 96.9%）。原包约 95.2% 的体积来自 VLC 四种 CPU 架构的原生库。精简后已重新通过单元测试和模拟器集成测试。

## 源码目录

```text
app/src/main/java/com/example/maixcam/  Android Java 源码
app/src/main/res/                      页面布局、图标和字符串
app/src/main/AndroidManifest.xml       权限和页面注册
app/src/test/                         Java 单元测试
app/src/androidTest/                  Android 集成测试
Android_main.py                       MaixCAM 主程序
tests/test_firmware.py                MaixCAM 模拟逻辑测试
docs/                                 需求分析和部署说明
gradle/                               Gradle Wrapper 与构建配置
tools/validation.gradle               中文路径测试构建辅助配置
```

## 打开和构建 Android 工程

1. 克隆仓库，或下载源码 ZIP 并解压。
2. 在 Android Studio 中打开仓库根目录，选择包含 `settings.gradle` 的文件夹。
3. 配置 JDK 17 和 Android SDK 34，等待 Gradle 同步。`local.properties` 由本机 SDK 配置生成，不提交到仓库。
4. 运行 `app` 到 Android 7.0 及以上手机，或执行以下命令构建调试 APK。

```powershell
.\gradlew.bat assembleDebug
```

Windows 中文路径若出现测试类加载异常，可使用辅助配置：

```powershell
.\gradlew.bat -I .\tools\validation.gradle assembleDebug testDebugUnitTest
python -X utf8 .\tests\test_firmware.py
```

辅助配置把构建产物放在 Java 临时目录下的 `maixcam-validation-build`。首次在新电脑上构建需要联网下载依赖。

## 运行 MaixCAM 并连接

1. 通过 MaixVision 上传并运行 `Android_main.py`。
2. 设备上需已有 `/root/models/yolov8n_face.mud` 与 `/root/models/insghtface_webface_r50.mud` 及对应模型数据。模型不随本仓库发布，人脸库保存在设备 `/root/faces.bin`。
3. 让手机与设备接入可互通的局域网，在设备屏幕读取 Wi-Fi IP。
4. App 的系统设置中填写该 IP 和 TCP 端口 `8888`，保存后在设备状态页确认实际回复，再打开视频页面。
5. 设备 IP 改变后重新填写；程序需要保持运行。`WAIT WIFI` 表示尚未获取有效 Wi-Fi 地址。

UART 使用 A16/TX、A17/RX，波特率 115200。下发 `UN_LOCK`、`LOCK`、`ON`、`OFF` 文本，实际门锁与灯光需要配套执行模块及正确接线。

## 文档与验证

- [需求分析说明书 Markdown](docs/需求分析说明书.md)
- [需求分析说明书 Word](docs/需求分析说明书.docx)
- [部署与验证说明](docs/部署与验证说明.md)
- [模拟器集成测试结果](docs/模拟器集成测试结果.txt)

已完成调试 APK 构建、6 项固件模拟逻辑测试、5 项 Java 单元测试（含原有基础测试）和 5 项 Android 模拟器集成测试。实体 MaixCAM 的屏幕、模型、Wi-Fi 和 UART 仍须实机联调。

## 当前范围

本项目是局域网教学原型。App 账号和记录存储在当前手机，没有设备端鉴权、跨手机同步、门磁反馈或云端服务。开门成功回执表示串口指令已下发，不能证明物理门锁已打开。自动开门和陌生人告警在实时视频页面前台按开关生效；RGB 颜色、亮度和动态灯效不属于当前串口协议。

需求文档提供四人建议分工；成员姓名及贡献记录由团队按实际工作填写。

## 提交后续修改

在项目目录打开终端，先检查差异，再提交并推送：

```powershell
git status
git add app Android_main.py docs tests tools README.md
git diff --cached --stat
git commit -m "描述本次修改"
git push
```

APK、构建缓存、本机 SDK 路径、备份、数据库和人脸特征库已通过 `.gitignore` 排除。安装包可单独作为 Release 附件发布。
