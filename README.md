# LanDropLocal 局域网互传

Windows、Android 与浏览器可以在同一局域网内收发文件。Windows 客户端启动服务并自动登记为接收设备。电脑按流转发手机之间的文件，传输期间请保持电脑开启、手机应用在前台。

## 使用

1. 在 Windows 安装可从 PATH 调用的 Node.js（已测试 24.x），准备 .NET Framework 4.8。按下方步骤生成 LanDrop.exe，将它与 server.js、updates.js、index.html 放在同一目录，双击启动。
2. Android 7 或更新版本可安装自行构建并签名的 APK。输入电脑窗口中的局域网地址、端口和配对码，点击连接。浏览器也可以打开该地址配对。
3. 选中在线设备和文件。接收方核对发送者、文件名和大小，明确同意后选择保存位置。Windows 端请选择尚不存在的文件名。
4. 列表为空时，看两端是否连接同一个服务实例，并在手机上点刷新或重新配对。只想运行网页服务时可双击 Start.cmd，此模式需要两台设备分别打开网页配对。每次启动都会生成新的地址端口和配对码。

## Windows 构建

在项目根目录运行 PowerShell 脚本 `./Build-Windows.ps1`。需要 .NET Framework 4.8 Developer Pack。生成的 LanDrop.exe 使用本机 Node.js 和 .NET Framework。

## Android 构建与签名

在 Windows 安装 JDK 17、Android SDK Platform 36 和 Build Tools 36.1.0。将 JAVA_HOME 和 ANDROID_HOME 分别设为 JDK 和 SDK 根目录，在项目根目录运行 `./Build-Android.ps1`。脚本生成 `build/aligned.apk`，这是待签名的 APK。

测试安装时，在自己的电脑上执行以下命令，按提示为调试密钥设置密码。首次生成密钥后请复用它。

```powershell
keytool -genkeypair -keystore build/debug.p12 -alias debug -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=LanDrop Debug"
$signer = Join-Path $env:ANDROID_HOME 'build-tools/36.1.0/apksigner.bat'
& $signer sign --ks build/debug.p12 --out build/LanDrop-debug.apk build/aligned.apk
& $signer verify --verbose build/LanDrop-debug.apk
```

发行版应使用单独保管且有备份的发行密钥，对 aligned.apk 签名并校验。后续覆盖安装需要相同的签名证书。密钥和密码仅保存在本机或专用密钥管理系统中。

## 网络与验证范围

传输采用明文 HTTP，配对码与文件内容可被能监听该网络的设备读取，请仅在可信局域网使用。服务绑定选定私有 IPv4 网卡，检查来源网段及会话，接收方点击同意后才开始流式传输。中断后需重新发送。程序不配置防火墙、端口映射或云端存储。

已在 Windows 实际图形入口使用模拟手机协议会话完成双向收发和文件完整性校验。Android 真机端到端传输仍待验证。


## 源码版更新

本仓库提供 Windows、Android 和网页端源码。请按上述步骤自行构建。源码版的更新服务返回暂无发布。覆盖安装自行构建的 Android 版本需要使用相同的签名密钥。
