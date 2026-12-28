# 新增工具

[返回 README](../README.md) · [查看内置工具实现](../src/main/java/com/zllcy/tool/download)

下面用 `demo:example` 演示如何接入 `demo.exe`。前四步完成任务路由与配置，第五步按需接入更新。示例类放在 `src/main/java/com/zllcy/tool/demo/`。

## 1. 实现工具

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

`execute` 已经由 `AbstractCliTool` 固定：检查可执行文件路径 → 拼参数 → 执行子进程 → 把输出和进度转给任务队列；取消任务时会终止对应的进程树。如果需要不完全基于外部命令的逻辑，也可以直接实现 `Tool` 接口。

## 2. 声明配置项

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
                    // 在配置页选择 demo.exe，接入更新器后可选择它安装的文件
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

## 3. 注册插件

把 provider 的全限定类名写进 `src/main/resources/META-INF/services/com.zllcy.tool.ToolProvider`，每行一个：

```
com.zllcy.tool.download.TdlToolProvider
com.zllcy.tool.download.YtdlpToolProvider
com.zllcy.tool.demo.DemoToolProvider
```

启动时 `ToolRegistry.load()` 用 `ServiceLoader` 自动发现所有 provider。工具 id 重复或没有任何工具时会明确报错。

## 4. 声明默认值

在 provider 返回的 `SettingField` 上用 `.withDefault("...")` 声明该项的默认值（和配置项定义写在一起，不需要额外维护默认配置模板）；不声明时默认为空串，下载目录这类空值会在运行时按用户目录补全。

## 5. 接入自动更新（可选）

`ToolProvider.updaters()` 默认返回空列表；如果工具放在 GitHub Releases 上，可以声明一个 `GitHubReleaseUpdater`，主界面的「更新工具」会自动汇总并接入：

```java
// 在 DemoToolProvider 中添加以下成员，并导入 java.nio.file.Paths、
// com.zllcy.update 包下的 ToolUpdater、GitHubReleaseUpdater 和 VersionParsers。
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
- 此示例的 `demo.path` 需要在配置页指向更新器安装的文件。若希望固定路径，可参考 `TdlTool`，在 `executable()` 中通过 `ToolPaths.resolve(...)` 解析安装位置。
- 特殊来源（例如 ffmpeg 从 gyan.dev 取 zip 并把包内 `bin/` 整体解压到 `~/.zllcy-cli-hub/tools/ffmpeg`）可以直接实现 `ToolUpdater`，参考 `FfmpegUpdater`。

## 路由优先级

`ToolDescriptor.order()` 数字越小越先被询问，`ToolRouter.route(input)` 返回第一个 `supports` 为 true 的工具；`yt-dlp` 用 `Integer.MAX_VALUE` 兜底。因此专用工具（如 tdl）应设置比兜底小的 order，并让 `supports` 尽量精确（内置工具按域名精确匹配，避免仿冒域名被误领）。
