package com.zllcy.tool;

import com.zllcy.config.AppPaths;
import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.config.SettingsSchema;
import com.zllcy.config.ConfigStore;
import com.zllcy.task.TaskQueue;
import com.zllcy.task.TaskState;
import com.zllcy.task.ToolTask;
import com.zllcy.tool.download.TdlTool;
import com.zllcy.tool.download.YtdlpTool;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;

/**
 * 工具扩展架构的自检：ServiceLoader 发现、排序与路由、配置项声明、无匹配输入、缺可执行文件提示。
 *
 * @author zllcy
 */
public final class ToolCheck {

    private static int passed;
    private static int failed;

    private ToolCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkDiscoveryAndRouting();
        checkToolOrder();
        checkRegistryErrors();
        checkMissingExecutableMessage();
        checkToolPaths();
        checkCustomProviderSettings();
        checkNoMatchingTool();

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void checkDiscoveryAndRouting() throws Exception {
        System.out.println("[ServiceLoader 发现与路由]");
        ToolRegistry registry = ToolRegistry.load();
        ok("发现至少两个内置 provider（实际 " + registry.providers().size() + "）",
                registry.providers().size() >= 2);

        Path dir = Files.createTempDirectory("zllcy-cli-hub-toolcheck");
        try {
            ConfigStore store = new ConfigStore(dir.resolve("config.json"),
                    SettingsSchema.of(registry.settings()));
            Config config = Config.load(store);
            ToolRouter router = registry.createRouter(config);

            is("工具按 order 排好", router.tools().stream().map(Tool::descriptor)
                    .map(ToolDescriptor::id).toList(), List.of("tdl", "ytdlp"));

            Tool telegram = router.route("t.me/abc");
            ok("t.me 链接归 tdl", telegram instanceof TdlTool);
            is("tdl 规整输入补上协议头", telegram.normalizeInput("t.me/abc"), "https://t.me/abc");

            ok("telegram.me 链接归 tdl", router.route("https://telegram.me/channel") instanceof TdlTool);
            ok("仿冒域名不归 tdl", router.route("https://t.me.evil.com/x") instanceof YtdlpTool);
            ok("其它站点落到 yt-dlp", router.route("https://www.youtube.com/watch?v=x") instanceof YtdlpTool);
            is("yt-dlp 规整输入补上协议头",
                    router.route("www.youtube.com/watch?v=x").normalizeInput("www.youtube.com/watch?v=x"),
                    "https://www.youtube.com/watch?v=x");

            List<String> keys = store.schema().keys();
            ok("schema 含通用项和各工具声明的项",
                    keys.containsAll(List.of("proxy.url", "download.dir", "output.template",
                            "ytdlp.cookies.youtube", "ytdlp.cookies.bilibili",
                            "tdl.charset", "ytdlp.charset")));
            ok("可执行文件路径不再作为配置项展示",
                    List.of("tdl.path", "ytdlp.path", "ytdlp.deno", "ytdlp.ffmpeg").stream()
                            .allMatch(key -> store.schema().field(key) == null));
            ok("cookies 仍是受管上传项",
                    store.schema().field("ytdlp.cookies.youtube").isManaged()
                            && !store.schema().field("ytdlp.cookies.youtube").managed().directory()
                            && store.schema().field("ytdlp.cookies.bilibili").isManaged()
                            && !store.schema().field("ytdlp.cookies.bilibili").managed().directory());
        } finally {
            deleteRecursively(dir);
        }
    }

    private static void checkToolOrder() {
        System.out.println("[按 order 排序]");
        ToolProvider late = provider(List.of(stub("late", 20)));
        ToolProvider early = provider(List.of(stub("early", 10)));
        ToolRegistry registry = ToolRegistry.of(late, early);
        Config config = dummyConfig();
        ToolRouter router = registry.createRouter(config);
        is("注册顺序不影响优先级，按 order 升序", router.tools().stream().map(Tool::name).toList(),
                List.of("early", "late"));
    }

    private static void checkRegistryErrors() {
        System.out.println("[注册表校验]");
        Config config = dummyConfig();

        ToolRegistry empty = ToolRegistry.of();
        boolean emptyThrown = false;
        try {
            empty.createRouter(config);
        } catch (IllegalStateException e) {
            emptyThrown = e.getMessage().contains("没有发现任何工具");
        }
        ok("没有任何工具时明确报错", emptyThrown);

        ToolProvider duplicateA = provider(List.of(stubWithId("same", "one")));
        ToolProvider duplicateB = provider(List.of(stubWithId("same", "two")));
        boolean duplicateThrown = false;
        try {
            ToolRegistry.of(duplicateA, duplicateB).createRouter(config);
        } catch (IllegalStateException e) {
            duplicateThrown = e.getMessage().contains("same");
        }
        ok("工具 id 重复时拒绝启动并点名 id", duplicateThrown);
    }

    private static void checkMissingExecutableMessage() {
        System.out.println("[缺可执行文件提示]");
        Config empty = new Config(new Properties(), SettingsSchema.of(ToolRegistry.load().settings()));
        ToolContext context = new ToolContext(empty, line -> {
        });

        Tool nullPath = new AbstractCliTool(ToolDescriptor.of("null-path", "无路径", "自检", 0), empty) {
            @Override
            public boolean supports(String input) {
                return true;
            }

            @Override
            protected Path executable() {
                return null;
            }

            @Override
            protected String executableKey() {
                return "demo.path";
            }

            @Override
            protected Charset charset() {
                return StandardCharsets.UTF_8;
            }

            @Override
            protected List<String> buildArgs(String input, Consumer<String> warn) {
                return List.of();
            }
        };
        var emptyResult = nullPath.execute("x", context);
        ok("executable() 返回 null 时提示对应配置键",
                !emptyResult.launched() && !emptyResult.ok()
                        && emptyResult.reason().contains("demo.path"));

        Path missing = Paths.get("target", "selfcheck-不存在的可执行文件.exe").toAbsolutePath().normalize();
        Tool fixedPath = new AbstractCliTool(ToolDescriptor.of("fixed-path", "固定路径", "自检", 0), empty) {
            @Override
            public boolean supports(String input) {
                return true;
            }

            @Override
            protected Path executable() {
                return missing;
            }

            @Override
            protected Charset charset() {
                return StandardCharsets.UTF_8;
            }

            @Override
            protected List<String> buildArgs(String input, Consumer<String> warn) {
                return List.of();
            }
        };
        var missingResult = fixedPath.execute("x", context);
        ok("固定路径的可执行文件不存在时提示用「更新工具」下载",
                !missingResult.launched() && !missingResult.ok()
                        && missingResult.reason().contains("找不到可执行文件")
                        && missingResult.reason().contains("更新工具"));
    }

    private static void checkToolPaths() throws Exception {
        System.out.println("[工具目录位置]");
        Path root = Files.createTempDirectory("zllcy-cli-hub-toolpaths");
        String previous = System.getProperty("zllcy.home");
        try {
            System.setProperty("zllcy.home", root.toString());
            Path home = root.toAbsolutePath().normalize();
            Path tools = home.resolve("tools");
            is("外部工具目录位于用户数据目录 .zllcy-cli-hub/tools",
                    ToolPaths.resolve(ToolPaths.TOOLS_DIR), tools);
            is("AppPaths.toolsDir 与工具路径一致", AppPaths.toolsDir(), tools);
            ok("内置工具在用户目录 tools/ 下各自占一个独立目录",
                    ToolPaths.resolve(ToolPaths.TDL).equals(tools.resolve("tdl").resolve("tdl.exe"))
                            && ToolPaths.resolve(ToolPaths.YTDLP).equals(tools.resolve("yt-dlp").resolve("yt-dlp.exe"))
                            && ToolPaths.resolve(ToolPaths.DENO).equals(tools.resolve("deno").resolve("deno.exe"))
                            && ToolPaths.resolve(ToolPaths.FFMPEG_DIR).equals(tools.resolve("ffmpeg")));
        } finally {
            if (previous == null) {
                System.clearProperty("zllcy.home");
            } else {
                System.setProperty("zllcy.home", previous);
            }
            deleteRecursively(root);
        }
    }

    /** 新工具只需要 provider + service 注册：这里验它的配置声明会自动进入 schema 和配置读写 */
    private static void checkCustomProviderSettings() throws Exception {
        System.out.println("[新增工具声明配置]");
        ToolProvider custom = new ToolProvider() {
            @Override
            public List<SettingSection> settings() {
                return List.of(SettingSection.of("示例工具",
                        SettingField.managedFile("demo.path", "demo.exe", "示例可执行文件",
                                "bin/demo.exe", "demo.exe"),
                        SettingField.charset("demo.charset", "示例输出编码", "示例")));
            }

            @Override
            public List<Tool> create(Config config) {
                return List.of(stub("demo", 5));
            }
        };
        ToolRegistry registry = ToolRegistry.of(custom);
        SettingsSchema schema = SettingsSchema.of(registry.settings());
        ok("通用项自动拼在最前，工具分组追加在后",
                schema.sections().get(0).title().equals("网络")
                        && schema.sections().get(schema.sections().size() - 1).title().equals("示例工具"));

        Path dir = Files.createTempDirectory("zllcy-cli-hub-toolcheck-custom");
        try {
            ConfigStore store = new ConfigStore(dir.resolve("config.json"), schema);
            Properties edited = store.effective();
            edited.setProperty("demo.path", "C:/tools/demo.exe");
            edited.setProperty("demo.charset", "GBK");
            is("保存自定义工具配置返回已写入", store.save(edited), ConfigStore.Outcome.WRITTEN);
            Config config = Config.load(store);
            is("自定义工具读得到自己的路径", config.path("demo.path"),
                    java.nio.file.Paths.get("C:/tools/demo.exe"));
            is("自定义工具声明的字符集项被 schema 识别", config.charset("demo.charset").name(), "GBK");
            is("自定义 provider 创建出的工具参与路由",
                    registry.createRouter(config).route("anything").name(), "demo");
        } finally {
            deleteRecursively(dir);
        }
    }

    private static void checkNoMatchingTool() throws Exception {
        System.out.println("[没有工具能处理]");
        Tool noMatch = new Tool() {
            @Override
            public ToolDescriptor descriptor() {
                return ToolDescriptor.of("none", "none", "不认任何输入", 0);
            }

            @Override
            public boolean supports(String input) {
                return false;
            }

            @Override
            public com.zllcy.process.CommandResult execute(String input, ToolContext context) {
                throw new AssertionError("不该被调用");
            }
        };
        List<String> logs = new ArrayList<>();
        TaskQueue queue = new TaskQueue(new ToolRouter(List.of(noMatch)), dummyConfig(), new TaskQueue.Sink() {
            @Override
            public void log(String line) {
                logs.add(line);
            }

            @Override
            public void rowChanged() {
            }
        });
        ToolTask task = queue.add("  hello world  ");
        is("没有工具认领时工具列显示「未匹配」", task.tool(), "未匹配");
        is("输入仍然做了 trim", task.input(), "hello world");
        queue.start();
        long deadline = System.currentTimeMillis() + 5000;
        while (!task.isFinished() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        is("任务判为失败", task.state(), TaskState.FAILED);
        ok("失败原因说清没有工具能处理", task.message().contains("没有工具能处理"));
        ok("日志记录失败原因", logs.stream().anyMatch(line -> line.contains("失败")));
        queue.shutdownNow();
    }

    // ------------------------------------------------------------------ fixtures

    private static Config dummyConfig() {
        return new Config(new Properties(), SettingsSchema.of(List.of()));
    }

    private static Tool stub(String name, int order) {
        return stubWithId("stub-" + name, order, name);
    }

    private static Tool stubWithId(String id, String name) {
        return stubWithId(id, 0, name);
    }

    private static Tool stubWithId(String id, int order, String name) {
        return new Tool() {
            @Override
            public ToolDescriptor descriptor() {
                return ToolDescriptor.of(id, name, "自检", order);
            }

            @Override
            public boolean supports(String input) {
                return true;
            }

            @Override
            public com.zllcy.process.CommandResult execute(String input, ToolContext context) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static ToolProvider provider(List<Tool> tools) {
        return new ToolProvider() {
            @Override
            public List<SettingSection> settings() {
                return List.of();
            }

            @Override
            public List<Tool> create(Config config) {
                return tools;
            }
        };
    }

    private static void deleteRecursively(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            for (Path path : (Iterable<Path>) paths.sorted(java.util.Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void ok(String what, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + what);
        } else {
            failed++;
            System.out.println("  FAIL  " + what);
        }
    }

    private static void is(String what, Object actual, Object expected) {
        ok(what + "（期望 " + expected + "，实际 " + actual + "）", expected.equals(actual));
    }
}
