<p align="center">
  <img src="docs/images/logo.png" width="88" alt="ZLLCY CLI HUB 应用图标">
</p>

<h1 align="center">ZLLCY CLI HUB</h1>

<p align="center">
  使用 JavaFX 21 编写的命令行工具集成桌面客户端<br>
  批量任务 · 自动匹配工具 · 串行队列 · 工具自动更新
</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white">
  <img alt="JavaFX 21.0.5" src="https://img.shields.io/badge/JavaFX-21.0.5-5A29E4?style=flat-square">
  <img alt="Maven 3.6+" src="https://img.shields.io/badge/Maven-3.6%2B-C71A36?style=flat-square&logo=apachemaven&logoColor=white">
  <img alt="Platform Windows" src="https://img.shields.io/badge/Platform-Windows-0078D4?style=flat-square&logo=windows&logoColor=white">
</p>

把需要命令行交互的工具集中到一个桌面程序里：粘贴一个或多个地址 → 自动匹配工具 → 排队执行，任务进度、实时输出、取消和重试都在同一个窗口里完成。项目基于 JDK 21 + JavaFX 21 编写，仅保留图形界面入口（`com.zllcy.CliHubLauncher`），内置 `tdl` 与 `yt-dlp`，支持工具自动更新，并可通过 SPI 扩展新工具。

## 界面预览

| 主界面 | 配置页 |
| :---: | :---: |
| <img src="docs/images/main.png" width="400" alt="ZLLCY CLI HUB 主界面，包含新建任务输入区、任务队列、实时输出日志和底部状态栏"> | <img src="docs/images/config.png" width="400" alt="ZLLCY CLI HUB 配置页，按网络、通用和各工具分组管理配置项"> |

<p align="center"><sub>主界面集中完成批量输入、排队执行、进度查看和日志输出；配置页按工具分组管理代理、下载目录、cookies 等参数</sub></p>

## 功能特性

### 任务处理

- **批量添加任务**：一次粘贴多行链接即可批量提交，按空白或换行分隔，支持 `Ctrl+Enter` 快捷提交。
- **自动匹配工具**：根据输入自动选择处理工具；`t.me` / `telegram.me` 链接交给 `tdl`，其余链接交给 `yt-dlp` 兜底，后续工具可按优先级接入。
- **串行任务队列**：任务按提交顺序单线程执行，表格实时展示序号、输入、工具、状态、进度和说明。
- **任务控制**：支持多选取消、重试选中任务和全部取消；取消任务或退出程序时会结束对应工具的子进程树，避免残留后台进程。
- **进度展示**：解析 `yt-dlp` 的百分比进度，`tdl` 等不输出百分比的任务显示运行中动画并在完成后正常收尾。
- **实时输出日志**：集中展示工具输出与错误信息，自动清理 ANSI 控制字符并限制日志行数，长时间运行也不会占满内存。

### 配置管理

- **用户目录 JSON 配置**：配置保存在 `~/.zllcy-cli-hub/config.json`，升级或替换程序目录不会丢失；删除该文件即可恢复内置默认值。
- **可视化配置页**：按网络、通用和各工具分组展示配置项，表单由配置 schema 自动生成，保存时写入完整配置。
- **常用参数**：支持代理地址、下载目录、文件名模板、工具输出编码；cookies 支持拖拽或点击上传，自动复制到用户目录 `.zllcy-cli-hub/cookies/` 下。
- **配置校验与提示**：字符集、cookies 等问题在保存或启动时给出提示，非致命问题写入日志而不中断任务。

### 工具管理

- **工具自动更新**：支持检测并更新 `tdl / yt-dlp / deno / ffmpeg`。启动时后台检查一次，有新版本只在日志区提示；点击右上角「更新工具」可确认并自动下载安装，更新过程实时输出进度。
- **独立工具目录**：每个工具固定存放在用户目录的 `~/.zllcy-cli-hub/tools/<工具名>/` 下，升级或替换程序目录不会丢失，互不干扰；单文件资产原子替换，压缩包整包解压到各自目录，无需手动替换可执行文件。
- **更新代理支持**：更新过程中的网络请求遵循配置里的代理设置。

### 扩展与发布

- **可扩展工具架构**：通过 `ToolProvider` + `ServiceLoader` 注册新工具，工具配置、配置表单、配置读写、任务路由和界面会自动接入。
- **Windows 便携版**：自带 Java 运行时，解压后直接运行 `ZLLCY CLI HUB.exe`；外部工具不随包分发，首次启动后通过「更新工具」下载；支持生成 zip 便携包，也可选生成 EXE 安装包。

### 内置工具

| 工具 | 负责的输入 | 说明 |
| --- | --- | --- |
| `tdl` | `t.me` / `telegram.me` 链接 | Telegram 下载，不解析进度百分比 |
| `yt-dlp` | 其它链接（兜底） | 通用站点视频下载，解析进度百分比，可调用 ffmpeg 合并音视频 |

## 使用流程

1. 启动程序（便携版解压后运行 `ZLLCY CLI HUB.exe`，源码运行方式见下文「构建与运行」）。
2. 首次使用若用户目录没有 `tools/`，点击右上角「更新工具」，按提示下载 `tdl / yt-dlp / deno / ffmpeg`。
3. 在主界面输入区粘贴一个或多个链接，点击「添加任务」或按 `Ctrl+Enter` 提交。
4. 在任务队列中查看状态和进度，需要时取消或重试；详情和错误信息显示在下方「输出日志」中。
5. 需要代理、下载目录、输出模板或 cookies 时，点击右上角「配置」修改并保存。

### 自动导入 Get cookies.txt LOCALLY 的导出文件

Chrome 或 Edge 使用 Export All Cookies 导出 Netscape 格式到 `%USERPROFILE%\Downloads`，保留 `cookies.txt` 或 `cookies (1).txt` 等默认名称。软件只在运行期间监听新建或覆盖的导出文件，按站点更新对应文件。启动时不扫描历史下载。只监听 Downloads，Cookies 存储目录仅用于保存结果，仍支持手动拖入上传。

支持 Export All Cookies 和单站点导出。软件只处理新建或修改的文件（仅匹配 cookies.txt 及带编号的副本），约一秒后按域名分别更新 `cookies-youtube.txt` 和 `cookies-bilibili.txt`，不覆盖未匹配的站点或自定义路径。两个正式文件不会再次触发导入，请勿把全站导出直接覆盖到它们上面。日志提示更新结果，不验证账号是否登录。

软件无法确认文件来自哪个扩展，请勿让其他来源写入监听目录。导出原件会保留，尤其是全站导出可能包含其他账号的登录信息，请在导入完成后妥善清理。

## 配置

配置分两层：

1. 内置默认值：在代码里由各 `SettingField.withDefault(...)` 声明（资源目录不放配置模板）
2. 用户配置：用户目录下的 `.zllcy-cli-hub/config.json`（Windows 为 `%USERPROFILE%\.zllcy-cli-hub\config.json`）。点击「配置」里的保存会把全部配置项写入这里；删掉整个文件即回到内置默认值。配置以 JSON 保存，存放在用户目录，升级或替换软件目录不会丢失。上传的 cookies 同样保存在 `~/.zllcy-cli-hub/cookies/` 下。

所有配置项的界面表单都由工具声明的 schema 自动生成，不需要改界面代码。当前主要配置项：

| 配置项 | 说明 |
| --- | --- |
| `proxy.url` | 网络代理地址，例如 `socks5://localhost:7897`；留空表示不使用代理 |
| `download.dir` | 下载目录，默认填入当前用户的 `~/Downloads/zllcy-cli-hub`，留空也会回退到该目录 |
| `output.template` | 输出文件名模板，支持 `%(title)s`、`%(id)s`、`%(ext)s` 等变量 |
| `tdl.charset` / `ytdlp.charset` | 工具输出编码，中文乱码时可调整为 `GBK` |
| `ytdlp.cookies.youtube` / `ytdlp.cookies.bilibili` | 站点 cookies 文件，界面为上传框，拖入文件后复制到 `~/.zllcy-cli-hub/cookies/` 下 |

补充说明：代理留空时不会给工具加 `--proxy`（`yt-dlp` 仍会读取 `HTTP_PROXY` / `HTTPS_PROXY` 环境变量）；cookies 文件不存在时会自动跳过并在日志里提示，不算错误；配置 JSON 的值统一按字符串处理。

`tdl / yt-dlp / deno / ffmpeg` 固定放在用户目录各自的 `~/.zllcy-cli-hub/tools/<工具名>/` 目录下（如 `~/.zllcy-cli-hub/tools/tdl/tdl.exe`、`~/.zllcy-cli-hub/tools/ffmpeg/ffmpeg.exe`），由右上角「更新工具」自动下载/解压维护，不作为配置项展示，也不需要手动修改路径。需要手动上传的文件（目前是 cookies）是受管项：界面里是上传框，拖入或选择文件后会复制到受管路径，避免文件放在别处换机器后失效。

### 工具自动更新说明

- 启动时在后台检查一次，只把结果写入输出日志；发现新版本时提示点击「更新工具」，不会自动下载。
- 手动点击「更新工具」会展示可更新列表，确认后下载并安装，更新过程输出实时进度日志。
- 单文件资产（如 `yt-dlp.exe`）直接原子替换；zip 包（如 `tdl`、`deno`）整包解压到各自 `~/.zllcy-cli-hub/tools/<工具名>/` 目录；`ffmpeg` 解压包内 `bin/` 到 `~/.zllcy-cli-hub/tools/ffmpeg/`。
- 更新过程中的网络请求会使用配置里的代理设置。

## 目录结构

```
src/main/java/com/zllcy/
├── ui/          JavaFX 界面：主窗口、任务表、日志区、配置对话框、启动器
├── tool/        工具扩展层：Tool / ToolProvider / ToolRegistry / ToolRouter
│   └── download/ 内置的 tdl、yt-dlp 实现及各自的配置声明
├── task/        通用任务队列（单线程串行）：排队、运行、取消、重试
├── config/      配置模型与读写：schema、双层配置（用户目录 .zllcy-cli-hub）、受管文件上传（cookies 等）
├── update/      工具自检更新：查询最新版本、下载、解压到固定工具路径
├── process/     子进程执行：流式输出、进度解析、杀进程树
├── AppContext.java  启动时装配上述对象，并在配置保存后重建路由
└── AppVersion.java  读取构建时从 pom.xml 注入的版本号
src/main/resources/
├── app.css            界面样式
├── icon.png           窗口图标
├── version.properties 版本号占位，构建时过滤为 pom.xml 的 <version>
└── META-INF/services/com.zllcy.tool.ToolProvider  工具插件注册表
```

## 构建与运行

要求 JDK 21+。本机若默认 `mvn` 用的不是 JDK 21，运行时显式指定 `JAVA_HOME`：

```bash
# 编译
JAVA_HOME="/c/Program Files/Java/jdk-21" mvn -q test-compile

# 启动界面（JavaFX Maven 插件）
JAVA_HOME="/c/Program Files/Java/jdk-21" mvn javafx:run

# 打 jar（运行还需把 JavaFX 依赖放到 classpath，日常用下面的打包脚本即可）
JAVA_HOME="/c/Program Files/Java/jdk-21" mvn package
```

### 打包 Windows 可执行文件

需要 JDK 21 和 Maven。脚本会自动查找 JDK 21（`JAVA_HOME` 指向旧版本也没关系，也可以用 `-JdkPath` 指定），并使用 JDK 自带的 `jpackage` 打包。

双击 `package\package-windows.cmd`，或在项目根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File package\package-windows.ps1
```

默认产物：

- `dist\ZLLCY CLI HUB\ZLLCY CLI HUB.exe`：自带 Java 运行时的免安装版，不附带 `tools/`，首次启动后点右上角「更新工具」下载外部工具到用户目录 `.zllcy-cli-hub/tools/`；配置与 `cookies` 同样保存在用户目录 `.zllcy-cli-hub` 下；
- `dist\ZLLCY-CLI-HUB-<版本>-windows-x64.zip`：上述目录的压缩包。

生成 EXE 安装包（需要安装 [WiX Toolset v3](https://github.com/wixtoolset/wix3/releases)，并把它的 `bin` 目录加入 `PATH`）：

```powershell
powershell -ExecutionPolicy Bypass -File package\package-windows.ps1 -Installer
```

安装包输出到 `dist\installer\`，同样不附带 `tools/`，首次启动后点右上角「更新工具」下载工具到用户目录 `.zllcy-cli-hub/tools/` 即可。其他参数：

| 参数 | 作用 |
| --- | --- |
| `-Installer` | 额外生成 EXE 安装包 |
| `-NoZip` | 不生成便携版压缩包 |
| `-Console` | 生成带控制台的调试版本 |
| `-JdkPath <目录>` | 指定 JDK 21 根目录 |
| `-MavenPath <路径>` | 指定 `mvn.cmd` 的路径 |

### 自检

项目不引测试框架，自检都是 `main` 方法：

```bash
JAVA_HOME="/c/Program Files/Java/jdk-21" mvn -q test-compile
JAVA_HOME="/c/Program Files/Java/jdk-21" mvn -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
CP="target/classes;target/test-classes;$(cat target/cp.txt)"
JAVA="/c/Program Files/Java/jdk-21/bin/java"

"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.SelfCheck      # 执行/队列/取消重试
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.config.ConfigCheck  # 配置读写
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.tool.ToolCheck      # 工具注册与路由
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.update.UpdateCheck  # 工具自检更新（假网络，不联网）
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.ui.UiCheck          # JavaFX 界面装配
```

## 新增工具

新增一个命令行工具只需要四步，界面、任务队列、配置对话框、配置读写都会自动接入。

### 1. 实现工具

大多数工具继承 `AbstractCliTool`，只负责拼参数：

```java
package com.zllcy.tool.demo;

import com.zllcy.config.Config;
import com.zllcy.process.ProgressParser;
import com.zllcy.tool.AbstractCliTool;
import com.zllcy.tool.ToolDescriptor;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

public final class DemoTool extends AbstractCliTool {

    public DemoTool(Config config) {
        super(ToolDescriptor.of("demo", "demo", "示例工具", 20), config);
    }

    /** 决定哪些输入归它处理；路由按 order 从小到大找第一个认领的 */
    @Override
    public boolean supports(String input) {
        return input.startsWith("demo:");
    }

    /** 输入规整；默认只 trim，需要补协议头等逻辑时覆写 */
    @Override
    public String normalizeInput(String raw) {
        return raw == null ? "" : raw.trim();
    }

    @Override
    protected Path executable() {
        return config.path("demo.path");
    }

    @Override
    protected String executableKey() {
        return "demo.path";
    }

    @Override
    protected List<String> buildArgs(String input, Consumer<String> warn) {
        // warn.accept("...") 会写进日志区，适合提示 cookies 缺失这类非致命问题
        return List.of(input.substring("demo:".length()));
    }

    @Override
    protected Charset charset() {
        return config.charset("demo.charset");
    }

    /** 输出里有百分比进度时覆写；不覆写就不显示百分比 */
    @Override
    protected ProgressParser progressParser() {
        return ProgressParser.NONE;
    }
}
```

`execute` 已经由 `AbstractCliTool` 固定：检查可执行文件路径 → 拼参数 → 执行子进程 → 把输出和进度转给任务队列；子进程进程树在取消时会被整棵杀掉。如果需要不完全基于外部命令的逻辑，也可以直接实现 `Tool` 接口。

### 2. 声明配置项

实现 `ToolProvider`，由它描述本工具的配置分组，并用当前配置快照创建工具：

```java
package com.zllcy.tool.demo;

import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolProvider;

import java.util.List;

public final class DemoToolProvider implements ToolProvider {

    private static final List<SettingSection> SETTINGS = List.of(
            SettingSection.of("demo",
                    // 可执行文件路径：普通文件输入框，通常指向用户目录 .zllcy-cli-hub/tools/demo/demo.exe，由「更新工具」自动维护
                    SettingField.file("demo.path", "demo.exe",
                            "示例工具可执行文件，通常位于用户目录 .zllcy-cli-hub/tools/demo/demo.exe"),
                    SettingField.charset("demo.charset", "输出编码", "一般保持 UTF-8")
                            .withDefault("UTF-8")));

    @Override
    public List<SettingSection> settings() {
        return SETTINGS;
    }

    @Override
    public List<Tool> create(Config config) {
        return List.of(new DemoTool(config));
    }
}
```

可用的字段工厂：

- `SettingField.text(key, label, hint)`：普通文本
- `SettingField.file(key, label, hint)` / `SettingField.dir(key, label, hint)`：文件/目录输入框，带「浏览…」并支持拖入路径（不复制）
- `SettingField.charset(key, label, hint)`：可编辑字符集下拉框，保存时会校验并在非法时警告
- `SettingField.managedFile(key, label, hint, targetPath, what)`：受管单文件上传框，相对路径按用户目录 `.zllcy-cli-hub` 解析（适合 cookies 这类需要拖拽复制上传的文件）
- `SettingField.managedDir(key, label, hint, targetPath, what, "a.exe", "b.exe")`：受管目录上传框，需凑齐清单里的文件
- `.withDefault(value)`：声明该项的内置默认值（可链式调用；不声明时默认空串）

### 3. 注册插件

把 provider 的全限定类名写进 `src/main/resources/META-INF/services/com.zllcy.tool.ToolProvider`，每行一个：

```
com.zllcy.tool.download.TdlToolProvider
com.zllcy.tool.download.YtdlpToolProvider
com.zllcy.tool.demo.DemoToolProvider
```

启动时 `ToolRegistry.load()` 用 `ServiceLoader` 自动发现所有 provider。工具 id 重复或没有任何工具时会明确报错。

### 4. 声明默认值

在 provider 返回的 `SettingField` 上用 `.withDefault("...")` 声明该项的默认值（和配置项定义写在一起，不需要额外维护默认配置模板）；不声明时默认为空串，下载目录这类空值会在运行时按用户目录补全。

### 5. 接入自动更新（可选）

`ToolProvider.updaters()` 默认返回空列表；如果工具放在 GitHub Releases 上，可以声明一个 `GitHubReleaseUpdater`，主界面的「更新工具」会自动汇总并接入：

```java
private static final List<ToolUpdater> UPDATERS = List.of(
        new GitHubReleaseUpdater("demo", "demo", Paths.get("tools", "demo", "demo.exe"),
                "owner/demo", "demo-windows.zip", List.of("--version"),
                VersionParsers::firstLine));

@Override
public List<ToolUpdater> updaters() {
    return UPDATERS;
}
```

- 更新器 id 全局唯一，目标路径直接传给更新器（相对路径按用户目录 `.zllcy-cli-hub` 解析）；
- 资产是 `.exe` 时直接原子替换；是 `.zip` 时整包解压到目标可执行文件所在目录（如 `~/.zllcy-cli-hub/tools/tdl/`），要求压缩包根目录直接包含目标 exe；
- 特殊来源（例如 ffmpeg 从 gyan.dev 取 zip 并把包内 `bin/` 整体解压到 `~/.zllcy-cli-hub/tools/ffmpeg`）可以直接实现 `ToolUpdater`，参考 `FfmpegUpdater`。

### 路由优先级

`ToolDescriptor.order()` 数字越小越先被询问，`ToolRouter.route(input)` 返回第一个 `supports` 为 true 的工具；`yt-dlp` 用 `Integer.MAX_VALUE` 兜底。因此专用工具（如 tdl）应设置比兜底小的 order，并让 `supports` 尽量精确（内置工具按域名精确匹配，避免仿冒域名被误领）。
