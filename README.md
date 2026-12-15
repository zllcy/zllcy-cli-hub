# zllcy-cli-hub

把需要命令行交互的工具集中到一个桌面程序里：粘贴地址（可一次多个）→ 自动匹配工具 → 排队执行；输出、进度、取消、重试都在同一个窗口里完成。

当前基于 **JDK 21 + JavaFX 21**，只有图形界面一个入口（`com.zllcy.CliHubLauncher`）。

内置工具：

| 工具 | 负责的输入 | 说明 |
| --- | --- | --- |
| `tdl` | `t.me` / `telegram.me` 链接 | Telegram 下载，不解析进度百分比 |
| `yt-dlp` | 其它链接（兜底） | 通用站点视频下载，解析进度百分比 |

## 目录结构

```
src/main/java/com/zllcy/
├── ui/          JavaFX 界面：主窗口、任务表、日志区、配置对话框、启动器
├── tool/        工具扩展层：Tool / ToolProvider / ToolRegistry / ToolRouter
│   └── download/ 内置的 tdl、yt-dlp 实现及各自的配置声明
├── task/        通用任务队列（单线程串行）：排队、运行、取消、重试
├── config/      配置模型与读写：schema、双层配置、受管文件上传
├── process/     子进程执行：流式输出、进度解析、杀进程树
└── AppContext.java  启动时装配上述对象，并在配置保存后重建路由
src/main/resources/
├── config.properties  内置默认配置
├── app.css            界面样式
├── icon.png           窗口图标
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

- `dist\zllcy-cli-hub\zllcy-cli-hub.exe`：自带 Java 运行时的免安装版，仓库里的 `bin/` 和 `cookies/` 会复制到 exe 旁边，可整体复制到其他电脑运行；
- `dist\zllcy-cli-hub-<版本>-windows-x64.zip`：上述目录的压缩包。

生成 EXE 安装包（需要安装 [WiX Toolset v3](https://github.com/wixtoolset/wix3/releases)，并把它的 `bin` 目录加入 `PATH`）：

```powershell
powershell -ExecutionPolicy Bypass -File package\package-windows.ps1 -Installer
```

安装包输出到 `dist\installer\`，不会自动带上 `bin/`，首次启动后可在「配置」里上传工具，或把 `bin/` 放到安装目录的 exe 旁边。其他参数：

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
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" com.zllcy.ui.UiCheck          # JavaFX 界面装配
```

## 配置

配置分两层：

1. 内置默认值：`src/main/resources/config.properties`
2. 用户覆盖：程序启动目录下的 `config.properties`（界面里的「配置」保存后写到这里，只写与默认值不同的项；删掉某项即回到默认值）

所有配置项的界面表单都由工具声明的 schema 自动生成，不需要改界面代码。受管项（如 `tdl.path`、`ytdlp.ffmpeg`）在界面里是上传框：拖入或选择文件后会复制到受管路径（如 `bin/tdl.exe`），避免用户把真实可执行文件放到别处后一换机器就失效。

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
                    // 受管单文件：界面为上传框，上传时复制到 bin/demo.exe
                    SettingField.managedFile("demo.path", "demo.exe", "示例工具可执行文件",
                            "bin/demo.exe", "demo.exe"),
                    SettingField.charset("demo.charset", "输出编码", "一般保持 UTF-8")));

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
- `SettingField.managedFile(key, label, hint, targetPath, what)`：受管单文件上传框
- `SettingField.managedDir(key, label, hint, targetPath, what, "a.exe", "b.exe")`：受管目录上传框，需凑齐清单里的文件

### 3. 注册插件

把 provider 的全限定类名写进 `src/main/resources/META-INF/services/com.zllcy.tool.ToolProvider`，每行一个：

```
com.zllcy.tool.download.TdlToolProvider
com.zllcy.tool.download.YtdlpToolProvider
com.zllcy.tool.demo.DemoToolProvider
```

启动时 `ToolRegistry.load()` 用 `ServiceLoader` 自动发现所有 provider。工具 id 重复或没有任何工具时会明确报错。

### 4. 加默认值

在 `src/main/resources/config.properties` 里补上新增配置键的默认值（界面表单里的分组和顺序来自 provider，默认值来自这里）。

### 路由优先级

`ToolDescriptor.order()` 数字越小越先被询问，`ToolRouter.route(input)` 返回第一个 `supports` 为 true 的工具；`yt-dlp` 用 `Integer.MAX_VALUE` 兜底。因此专用工具（如 tdl）应设置比兜底小的 order，并让 `supports` 尽量精确（内置工具按域名精确匹配，避免仿冒域名被误领）。
