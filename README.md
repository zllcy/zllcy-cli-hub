<p align="center">
  <img src="docs/images/logo.png" width="88" alt="ZLLCY CLI HUB 应用图标">
</p>

<h1 align="center">ZLLCY CLI HUB</h1>

<p align="center">
  面向 Windows 的批量下载工具<br>
  粘贴链接，自动匹配 tdl 或 yt-dlp，在同一个窗口查看进度和日志。
</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white">
  <img alt="JavaFX 21.0.5" src="https://img.shields.io/badge/JavaFX-21.0.5-5A29E4?style=flat-square">
  <img alt="Maven 3.6+" src="https://img.shields.io/badge/Maven-3.6%2B-C71A36?style=flat-square&logo=apachemaven&logoColor=white">
  <img alt="Platform Windows" src="https://img.shields.io/badge/Platform-Windows-0078D4?style=flat-square&logo=windows&logoColor=white">
</p>

[快速上手](#快速上手) · [任务队列](#任务队列) · [Cookies 导入](#cookies-导入) · [配置与目录](#配置与目录) · [构建与打包](#构建与打包) · [新增工具](docs/adding-tools.md)

[![主窗口，包含新建任务、任务队列和输出日志](docs/images/main.png)](docs/images/main.png)

## 快速上手

1. **启动程序**。完整解压 Windows 便携包，运行 `ZLLCY CLI HUB.exe`。便携包自带 Java 运行时，外部下载工具需要单独安装。使用源码可直接跳到[构建与打包](#构建与打包)。
2. **检查代理**。打开右上角「配置」。默认代理为 `socks5://localhost:7897`，如果本机没有使用这个代理，请清空或改成实际地址并保存。
3. **安装工具**。点击「更新工具」，确认下载并安装缺少的 `tdl`、`yt-dlp`、`deno` 和 `ffmpeg`。以后每次启动只在后台检查版本，下载安装需要手动确认。
4. **提交链接**。在「新建任务」粘贴一个或多个地址，用空格或换行分隔。点击「添加任务」或按 `Ctrl + Enter`，队列立即开始执行。

## 任务队列

**最新任务显示在最上方，执行仍按提交顺序逐个进行。** 例如一次粘贴 A、B、C，列表从上到下显示 C、B、A，先执行 A。

| 链接 | 自动选择 | 进度显示 |
| --- | --- | --- |
| `t.me`、`telegram.me` 及其子域名 | `tdl` | 运行状态和日志 |
| 其他链接 | `yt-dlp` | 工具输出百分比时显示下载进度 |

- **取消**：选中一项或多项，点击「取消选中」。要停止整个队列，点击「全部取消」。
- **重试**：选中失败或已取消的任务，点击「重试」，任务会重新排到队尾。
- **排查失败**：查看下方「输出日志」。如果提示缺少工具，点击「更新工具」。如果更新也失败，先核对代理和网络。

## Cookies 导入

需要使用 YouTube 或 B 站登录状态时，可以从浏览器扩展 **Get cookies.txt LOCALLY** 导入 Netscape 格式的文件。

### 自动导入

1. 保持 ZLLCY CLI HUB 运行，等日志显示「[Cookies] 正在监听」。
2. 在 Chrome 或 Edge 中导出文件到 `%USERPROFILE%\Downloads`，使用 `cookies.txt` 或 `cookies (1).txt` 等带编号的文件名。可导出单个站点，也可使用 **Export All Cookies**。
3. 新建或覆盖文件约一秒后，在日志中查看「已更新 YouTube」或「已更新 B 站」。只更新文件中匹配到有效记录的站点，另一个站点的文件保持不变。

程序只监听运行期间的下载目录变化。**启动时不扫描历史文件**，也不监听 Cookies 存储目录。若浏览器使用其他下载目录，或文件在程序启动前就已导出，可改用手动导入。

### 手动导入

打开「配置 → yt-dlp Cookies」，把对应站点的文件拖到上传框，或点击选择文件。文件会立即复制，点击「取消」不会撤销这次替换。保存配置后，新任务会使用相应路径。

> **注意**：导出的文件可能包含登录凭证。建议只导出所需站点，确认导入后妥善清理下载目录中的原件。程序不会删除原件，也不会验证账号是否仍处于登录状态。

## 配置与目录

点击「配置」修改设置并保存。新配置对后续任务生效，正在运行的任务不受影响。

| 配置项 | 默认值或用途 |
| --- | --- |
| 代理 `proxy.url` | `socks5://localhost:7897`，同时用于工具更新。留空时不传 `--proxy`，yt-dlp 仍可能使用环境变量中的代理 |
| 下载目录 `download.dir` | yt-dlp 默认保存到 `%USERPROFILE%\Downloads\zllcy-cli-hub` |
| 文件名模板 `output.template` | yt-dlp 默认使用 `%(title)s [%(id)s].%(ext)s` |
| 输出编码 `tdl.charset`、`ytdlp.charset` | 默认 `UTF-8`，中文乱码时可尝试 `GBK` |
| `ytdlp.cookies.youtube`、`ytdlp.cookies.bilibili` | 自动导入只更新下方的默认路径。留空可停用对应站点的 Cookies，缺少文件时会跳过并提示 |

配置、Cookies 和工具保存在用户目录，替换程序目录时无需迁移。

```text
%USERPROFILE%\.zllcy-cli-hub\
├── config.json
├── cookies\
│   ├── cookies-youtube.txt
│   └── cookies-bilibili.txt
└── tools\
    ├── tdl\
    ├── yt-dlp\
    ├── deno\
    └── ffmpeg\
```

## 构建与打包

以下命令在项目根目录使用 PowerShell 执行。源码构建需要 **JDK 21** 和 **Maven**。先运行 `mvn -v` 确认 Maven 使用的 Java 版本。

```powershell
# 如果默认 JDK 不是 21，按实际安装位置设置当前会话
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'

mvn javafx:run    # 启动图形界面
mvn package       # 生成 JAR
```

### Windows 便携包

双击 [package-windows.cmd](package/package-windows.cmd)，或执行以下命令。脚本使用 JDK 自带的 `jpackage`，生成应用目录和 ZIP 压缩包。

```powershell
powershell -ExecutionPolicy Bypass -File package\package-windows.ps1
```

- 程序入口为 `dist\ZLLCY CLI HUB\ZLLCY CLI HUB.exe`，分发时保留整个应用目录。
- 便携包为 `dist\ZLLCY-CLI-HUB-<版本>-windows-x64.zip`。
- 需要 EXE 安装包时，安装 [WiX Toolset v3](https://github.com/wixtoolset/wix3/releases)，将其 `bin` 加入 `PATH`，再为上述命令追加 `-Installer`。安装包输出到 `dist\installer\`。

| 参数 | 作用 |
| --- | --- |
| `-Installer` | 额外生成 EXE 安装包 |
| `-NoZip` | 不生成便携版压缩包 |
| `-Console` | 生成带控制台的调试版本 |
| `-JdkPath <目录>` | 指定 JDK 21 根目录 |
| `-MavenPath <路径>` | 指定 `mvn.cmd` 的路径 |

### 自检

项目使用独立的 Java 入口执行自检。以下脚本会依次检查任务队列、配置与 Cookies、工具路由、更新逻辑和 JavaFX 界面。界面自检需要图形桌面环境。

```powershell
mvn -q test-compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
if ($LASTEXITCODE -ne 0) { throw "编译或依赖解析失败" }
$cp = "target/classes;target/test-classes;$(Get-Content -Raw target/cp.txt)"
$checks = 'SelfCheck', 'config.ConfigCheck', 'tool.ToolCheck', 'update.UpdateCheck', 'ui.UiCheck'
foreach ($check in $checks) {
    & "$env:JAVA_HOME\bin\java.exe" "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $cp "com.zllcy.$check"
    if ($LASTEXITCODE -ne 0) { throw "自检失败 $check" }
}
```

### 扩展工具

项目通过 `ToolProvider` 和 `ServiceLoader` 接入新工具。参阅[新增工具指南](docs/adding-tools.md)，了解路由优先级、配置声明、插件注册和更新器实现。

<details>
<summary>查看源码结构</summary>

```
src/main/java/com/zllcy/
├── ui/          JavaFX 界面：主窗口、任务表、日志区、配置对话框
├── tool/        工具扩展层：Tool / ToolProvider / ToolRegistry / ToolRouter
│   └── download/ 内置的 tdl、yt-dlp 实现及各自的配置声明
├── task/        通用任务队列（单线程串行）：排队、运行、取消、重试
├── config/      配置模型与读写：schema、双层配置（用户目录 .zllcy-cli-hub）、受管文件上传（cookies 等）
├── update/      工具自检更新：查询最新版本、下载、解压到固定工具路径
├── process/     子进程执行：流式输出、进度解析、杀进程树
├── CliHubLauncher.java  图形界面入口
├── AppContext.java  启动时装配上述对象，并在配置保存后重建路由
└── AppVersion.java  读取构建时从 pom.xml 注入的版本号
src/main/resources/
├── app.css            界面样式
├── icon.png           窗口图标
├── version.properties 版本号占位，构建时过滤为 pom.xml 的 <version>
└── META-INF/services/com.zllcy.tool.ToolProvider  工具插件注册表
```

</details>
