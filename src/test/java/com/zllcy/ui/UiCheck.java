package com.zllcy.ui;

import com.zllcy.AppContext;
import com.zllcy.AppVersion;
import com.zllcy.config.Config;
import com.zllcy.config.ConfigStore;
import com.zllcy.config.ManagedFiles;
import com.zllcy.config.ManagedSpec;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.config.SettingsSchema;
import com.zllcy.process.CommandResult;
import com.zllcy.task.TaskFixtures;
import com.zllcy.task.TaskQueue;
import com.zllcy.task.ToolTask;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolContext;
import com.zllcy.tool.ToolDescriptor;
import com.zllcy.tool.ToolProvider;
import com.zllcy.tool.ToolRegistry;
import com.zllcy.tool.ToolRouter;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * JavaFX 界面结构的自检。
 * <p>
 * 刻意<b>不</b>调 {@code show()}：验的是组件装配、显示规则和配置表单逻辑，窗口观感只能靠人眼看。
 * 需要真实拖放事件或模态确认框的路径不在这里（会挂住自检），对应逻辑通过包内方法和
 * {@link TaskVisuals} 等纯函数验证。
 *
 * @author zllcy
 */
public final class UiCheck {

    private static final List<String> MANAGED_KEYS = List.of(
            "ytdlp.cookies.youtube", "ytdlp.cookies.bilibili");

    private static final List<String> HIDDEN_PATH_KEYS = List.of(
            "tdl.path", "ytdlp.path", "ytdlp.deno", "ytdlp.ffmpeg");

    private static final List<String> TEXT_KEYS = List.of(
            "proxy.url", "download.dir", "output.template");

    private static final List<String> CHARSET_KEYS = List.of("ytdlp.charset", "tdl.charset");

    private static final String PROXY_PROBE = "socks5://自检:1080";
    private static final String TEMPLATE_PROBE = "%(title)s [%(id)s] 自检.%(ext)s";

    private static int passed;
    private static int failed;

    private UiCheck() {
    }

    public static void main(String[] args) throws Exception {
        Path isolatedHome = Files.createTempDirectory("zllcy-cli-hub-uicheck-home");
        String previousHome = System.getProperty("zllcy.home");
        System.setProperty("zllcy.home", isolatedHome.toString());
        try {
            startToolkit();
            checkTaskVisuals();
            checkMarkQueuedResets();
            checkTableStructure();
            checkAppContextReload();
            checkRouterSwap();
            checkConfigDialog();
            checkDropTargets();
            checkManagedUploadWithTempTargets();
            checkConfigWarningsReachLog();
            checkRetryButton();
            checkMainWindowBuilds();
            checkLogView();
        } finally {
            if (previousHome == null) {
                System.clearProperty("zllcy.home");
            } else {
                System.setProperty("zllcy.home", previousHome);
            }
            deleteRecursively(isolatedHome);
            // 自检刻意关掉隐式退出（否则中途创建/关闭窗口会让工具包提前停掉），
            // 跑完必须显式收掉 FX 线程，不然 JVM 不会自己退出
            Platform.exit();
        }

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void startToolkit() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyRunning) {
            ready.countDown();
        }
        ok("JavaFX 工具包启动", ready.await(15, TimeUnit.SECONDS));
        Platform.setImplicitExit(false);
    }

    // ------------------------------------------------------------------ 显示规则

    private static void checkTaskVisuals() {
        System.out.println("[任务显示规则]");
        ToolTask task = TaskFixtures.task(1, "https://example.com/a", "yt-dlp");
        is("排队中", TaskVisuals.stateText(task), "排队中");
        TaskVisuals.ProgressDisplay display = TaskVisuals.progress(task);
        ok("排队中显示空条而不是跑马灯",
                !display.indeterminate() && display.progress() == 0 && display.text().isEmpty());

        TaskFixtures.markRunning(task);
        is("运行中", TaskVisuals.stateText(task), "运行中");
        display = TaskVisuals.progress(task);
        ok("运行中且拿不到百分比 → 跑马灯", display.indeterminate());
        is("跑马灯不显示文字", display.text(), "");

        task.setProgress(0.453);
        display = TaskVisuals.progress(task);
        ok("运行中且拿得到百分比 → 确定模式", !display.indeterminate());
        near("进度条数值", display.progress(), 0.453);
        is("进度条文字", display.text(), "45%");

        task.requestCancel();
        is("点了取消但进程还没死透时显示「取消中…」", TaskVisuals.stateText(task), "取消中…");
        task.setProgress(0.8);
        display = TaskVisuals.progress(task);
        ok("从不确定切回确定模式后数值生效", !display.indeterminate() && display.progress() == 0.8);
        is("80% 文字", display.text(), "80%");

        TaskFixtures.markSucceeded(task);
        is("已完成", TaskVisuals.stateText(task), "已完成");
        display = TaskVisuals.progress(task);
        ok("已完成但全程没有百分比（tdl）→ 显示 100% 而不是跑马灯",
                !display.indeterminate() && display.progress() == 1.0 && "100%".equals(display.text()));

        ToolTask failed = TaskFixtures.task(2, "https://example.com/f", "yt-dlp");
        TaskFixtures.markRunning(failed);
        failed.setProgress(0.4);
        TaskFixtures.markFailed(failed, "boom");
        is("失败状态文字", TaskVisuals.stateText(failed), "失败");
        display = TaskVisuals.progress(failed);
        ok("失败显示空条", !display.indeterminate() && display.progress() == 0 && display.text().isEmpty());

        ToolTask canceled = TaskFixtures.task(3, "https://t.me/y", "tdl");
        TaskFixtures.markRunning(canceled);
        canceled.requestCancel();
        TaskFixtures.markCanceled(canceled);
        is("已取消状态文字", TaskVisuals.stateText(canceled), "已取消");
        display = TaskVisuals.progress(canceled);
        ok("已取消显示空条", !display.indeterminate() && display.progress() == 0);
    }

    /** 重试的字段重置：直接在任务上调、不起 worker——起真队列的话，「重试那一刻还是不是排队中」没法断言 */
    private static void checkMarkQueuedResets() {
        System.out.println("[重试回到排队中]");
        ToolTask task = TaskFixtures.task(1, "https://example.com/f", "yt-dlp");
        TaskFixtures.markRunning(task);
        task.requestCancel();
        task.setProgress(0.453);
        is("前提：跑着点了取消，显示为「取消中…」", TaskVisuals.stateText(task), "取消中…");
        TaskFixtures.markFailed(task, "找不到可执行文件");

        TaskFixtures.markQueued(task);
        is("状态列回到「排队中」而不是「取消中…」", TaskVisuals.stateText(task), "排队中");
        near("进度回到未知（否则进度条停在上一次的位置）", task.progress(), -1);
        is("说明列清空（否则排队中的行还挂着上次的失败原因）", task.message(), "");
        ok("取消标记被清掉", !task.isCancelRequested());
    }

    private static void checkTableStructure() {
        System.out.println("[任务表格结构]");
        Throwable error = onFx(() -> {
            TaskTable table = new TaskTable();
            is("列数", table.getColumns().size(), 6);
            List<String> names = table.getColumns().stream()
                    .map(TableColumn::getText).collect(Collectors.toList());
            is("列名", names, List.of("#", "输入", "工具", "状态", "进度", "说明"));
            is("支持多选", table.getSelectionModel().getSelectionMode(), SelectionMode.MULTIPLE);

            ToolTask task = TaskFixtures.task(1, "https://example.com/a", "yt-dlp");
            table.addBatch(List.of(task));
            is("加进表格", table.getItems().size(), 1);
            table.refreshAll();
            table.getSelectionModel().select(0);
            is("选中项能取出来", table.selectedTasks(), List.of(task));
            ToolTask second = TaskFixtures.task(2, "https://example.com/b", "yt-dlp");
            ToolTask third = TaskFixtures.task(3, "https://example.com/c", "yt-dlp");
            table.addBatch(List.of(second, third));
            is("新批次置顶且最新任务在首行", table.getItems(), List.of(third, second, task));
            is("置顶后仍选中原任务", table.selectedTasks(), List.of(task));
        });
        ok("表格装配不抛异常" + describe(error), error == null);
    }

    // ------------------------------------------------------------------ 配置重载与路由切换

    private static void checkAppContextReload() throws Exception {
        System.out.println("[改完配置重建路由]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-reload");
        try {
            ToolProvider provider = new ToolProvider() {
                @Override
                public List<SettingSection> settings() {
                    return List.of(SettingSection.of("测试",
                            SettingField.text("test.mode", "模式", "自检用")));
                }

                @Override
                public List<Tool> create(Config config) {
                    return List.of(new StubTool(config.textOr("test.mode", "默认")));
                }
            };
            AppContext context = AppContext.create(ToolRegistry.of(provider), dir.resolve("config.json"));
            is("初始配置生效", context.router().tools().get(0).name(), "默认");
            ToolRouter oldRouter = context.router();

            Properties edited = context.store().effective();
            edited.setProperty("test.mode", "新配置");
            context.store().save(edited);
            context.reload();

            is("重新加载后新路由用新配置", context.router().tools().get(0).name(), "新配置");
            is("旧路由对象不被追溯修改", oldRouter.tools().get(0).name(), "默认");
        } finally {
            deleteRecursively(dir);
        }
    }

    /**
     * 配置通过 {@code setRouter()} 生效：{@link TaskQueue#add} 在加入那一刻就用路由解析出工具名，
     * 所以这里不起 worker、纯同步就能验「换完之后加进来的任务认的是新路由」。
     */
    private static void checkRouterSwap() {
        System.out.println("[换路由与配置]");
        Config config = new Config(new Properties(), SettingsSchema.of(List.of()));
        TaskQueue queue = new TaskQueue(new ToolRouter(List.of(new StubTool("旧工具"))), config, SINK);
        ToolTask earlier = queue.add("https://example.com/a");
        is("换之前加的任务记的是旧工具", earlier.tool(), "旧工具");

        queue.setRouter(new ToolRouter(List.of(new StubTool("新工具"))), config);
        is("换之后加的任务用新工具", queue.add("https://example.com/b").tool(), "新工具");
        is("已经加进来的任务不被追溯改动", earlier.tool(), "旧工具");
    }

    // ------------------------------------------------------------------ 配置对话框

    private static void checkConfigDialog() throws Exception {
        System.out.println("[配置对话框]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-config");
        ConfigStore store = new ConfigStore(dir.resolve("config.json"), realSchema());
        Properties edited = store.base();
        edited.setProperty("proxy.url", PROXY_PROBE);
        edited.setProperty("output.template", TEMPLATE_PROBE);
        store.save(edited);
        Properties effective = store.effective();

        AtomicReference<ConfigDialog> holder = new AtomicReference<>();
        Throwable error = onFx(() -> holder.set(new ConfigDialog(null, store)));
        ok("构造不抛异常" + describe(error), error == null);
        if (error != null) {
            error.printStackTrace();
            deleteRecursively(dir);
            return;
        }
        ConfigDialog dialog = holder.get();

        ok("对话框图标也装上了", fx(() -> !dialog.getIcons().isEmpty()));
        is("输入框就是三个普通项", dialog.textFields.keySet(), Set.copyOf(TEXT_KEYS));
        ok("可执行文件路径完全不出现在配置对话框里",
                HIDDEN_PATH_KEYS.stream().allMatch(key -> store.schema().field(key) == null
                        && !dialog.textFields.containsKey(key)
                        && !dialog.uploadBoxes.containsKey(key)
                        && !dialog.charsetBoxes.containsKey(key)));
        is("字符集下拉框就是两项", dialog.charsetBoxes.keySet(), Set.copyOf(CHARSET_KEYS));
        is("上传框就是 cookies 两个受管项", dialog.uploadBoxes.keySet(), Set.copyOf(MANAGED_KEYS));

        for (String key : TEXT_KEYS) {
            String expected = effective.getProperty(key, "");
            String actual = fx(() -> dialog.textFields.get(key).getText());
            is("文本框显示配置值（" + key + "）", actual, expected);
        }
        for (String key : CHARSET_KEYS) {
            String expected = effective.getProperty(key, "");
            Throwable boxError = onFx(() -> {
                ComboBox<String> box = dialog.charsetBoxes.get(key);
                ok("下拉框可编辑（" + key + "）", box.isEditable());
                is("下拉框编辑器显示配置值（" + key + "）", box.getEditor().getText(), expected);
            });
            ok("读取下拉框不抛异常（" + key + "）" + describe(boxError), boxError == null);
        }
        for (String key : MANAGED_KEYS) {
            ManagedSpec spec = store.schema().field(key).managed();
            String value = effective.getProperty(key, "");
            String expectedDisplay = ManagedFiles.present(spec, value)
                    ? value : "把 " + spec.what() + " 拖到这里，或点击选择";
            Throwable boxError = onFx(() -> {
                ConfigDialog.UploadBox box = dialog.uploadBoxes.get(key);
                ok(key + " 行是上传框，不是输入框", !TextField.class.isInstance(box));
                is("上传框显示的就是配置里的值或提示语（" + key + "）",
                        box.displayText(), expectedDisplay);
                is("显示规则不影响框里保存的值（" + key + "）", box.value(), value);
                is("占位提示状态（" + key + "）",
                        box.showingPlaceholder(), !ManagedFiles.present(spec, value));
                is("上传框里有「重新选择」和「清除」",
                        buttonTexts(box), List.of("重新选择", "清除"));
            });
            ok("读取上传框不抛异常（" + key + "）" + describe(boxError), boxError == null);
        }

        Properties collected = fx(dialog::collect);
        ok("collect 覆盖全部配置键（" + store.schema().keys().size() + " 项）",
                collected.keySet().equals(Set.copyOf(store.schema().keys())));

        // 校验函数本身：字符集写错给警告，空值放过
        Properties bad = new Properties();
        bad.setProperty("ytdlp.charset", "NOT-A-CHARSET");
        bad.setProperty("tdl.charset", "");
        List<String> warnings = ConfigDialog.validate(bad, store.schema());
        ok("字符集写错会被指出来" + warnings,
                warnings.size() == 1 && warnings.get(0).contains("ytdlp.charset"));
        bad.setProperty("ytdlp.charset", "GBK");
        ok("合法字符集和空值不报警", ConfigDialog.validate(bad, store.schema()).isEmpty());

        Scene scene = fx(dialog::getScene);
        Node root = scene.getRoot();
        Throwable saveError = onFx(() -> findButton(root, "保存").fire());
        ok("点「保存」不抛异常" + describe(saveError), saveError == null);
        ok("保存后回报已保存", dialog.saved());
        is("界面里的值原样存进了文件", store.effective().getProperty("proxy.url"), PROXY_PROBE);
        is("界面里的模板原样存进了文件", store.effective().getProperty("output.template"), TEMPLATE_PROBE);

        Throwable restoreError = onFx(() -> {
            findButton(root, "恢复内置默认").fire();
            is("恢复默认后代理回到内置值",
                    dialog.textFields.get("proxy.url").getText(), store.base().getProperty("proxy.url", ""));
            is("恢复默认后模板回到内置值",
                    dialog.textFields.get("output.template").getText(),
                    store.base().getProperty("output.template", ""));
            is("恢复默认后受管 cookies 框的值回到内置路径",
                    dialog.uploadBoxes.get("ytdlp.cookies.youtube").value(),
                    store.base().getProperty("ytdlp.cookies.youtube", ""));
            is("恢复默认后字符集回到内置值",
                    dialog.charsetBoxes.get("ytdlp.charset").getEditor().getText(),
                    store.base().getProperty("ytdlp.charset", ""));
        });
        ok("点「恢复内置默认」不抛异常且全部回填" + describe(restoreError), restoreError == null);

        fx(() -> {
            dialog.close();
            return null;
        });
        deleteRecursively(dir);
    }

    // ------------------------------------------------------------------ 拖拽与上传

    private static void checkDropTargets() throws Exception {
        System.out.println("[拖拽接收文件]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-drop");
        ConfigStore store = new ConfigStore(dir.resolve("config.json"), realSchema());
        AtomicReference<ConfigDialog> holder = new AtomicReference<>();
        Throwable error = onFx(() -> holder.set(new ConfigDialog(null, store)));
        ok("构造不抛异常" + describe(error), error == null);
        if (error != null) {
            error.printStackTrace();
            deleteRecursively(dir);
            return;
        }
        ConfigDialog dialog = holder.get();
        Node root = fx(() -> dialog.getScene().getRoot());

        Path file = Files.writeString(dir.resolve("送进来的.txt"), "送进来的内容", StandardCharsets.UTF_8);
        Path folder = Files.createDirectory(dir.resolve("送进来的目录"));

        // 目录行只有下载目录这一行（可执行文件路径不再展示，cookies 是受管上传框）
        TextField downloadDir = fx(() -> dialog.textFields.get("download.dir"));
        Boolean acceptedDir = fx(() -> dialog.handleFiles("download.dir", List.of(folder.toFile()), true));
        ok("目录送进目录行，认了", Boolean.TRUE.equals(acceptedDir));
        is("送进来的目录路径填进了输入框", fx(downloadDir::getText), plainPath(folder));
        ok("源目录没被挪动（只填路径，不搬文件）", Files.isDirectory(folder));

        onFx(() -> downloadDir.setText(""));
        ok("往目录行的标签上送，也认（同一逻辑）",
                Boolean.TRUE.equals(fx(() -> dialog.handleFiles("download.dir", List.of(folder.toFile()), false))));
        is("从标签上送进来一样填进输入框", fx(downloadDir::getText), plainPath(folder));

        // 类型不对就拒绝；isDrop=false（粘贴形状）不弹拒绝框，弹了这里就永远等下去
        onFx(() -> downloadDir.setText("原值"));
        ok("目录行对文件不认，输入框也不动",
                Boolean.FALSE.equals(fx(() -> dialog.handleFiles("download.dir", List.of(file.toFile()), false)))
                        && "原值".equals(fx(downloadDir::getText)));

        ok("一次送两个目录不认，输入框也不动",
                Boolean.FALSE.equals(fx(() -> dialog.handleFiles("download.dir",
                        List.of(folder.toFile(), folder.toFile()), false)))
                        && "原值".equals(fx(downloadDir::getText)));

        // 文本行和字符集行不接：handleFiles 直接拒绝，节点上也没装拖拽处理器
        onFx(() -> dialog.textFields.get("proxy.url").setText("保持不动"));
        ok("普通文本行对文件没反应",
                Boolean.FALSE.equals(fx(() -> dialog.handleFiles("proxy.url", List.of(file.toFile()), false)))
                        && "保持不动".equals(fx(() -> dialog.textFields.get("proxy.url").getText())));
        ok("字符集行对文件没反应",
                Boolean.FALSE.equals(fx(() -> dialog.handleFiles("ytdlp.charset", List.of(file.toFile()), false))));

        // 可执行文件路径没有对应的配置行，拖拽处理函数也不认这些键
        for (String key : HIDDEN_PATH_KEYS) {
            ok(key + " 没有配置行，也被拖拽处理拒绝",
                    findById(root, "label-" + ConfigDialog.idKey(key)) == null
                            && findById(root, "ctl-" + ConfigDialog.idKey(key)) == null
                            && Boolean.FALSE.equals(fx(() -> dialog.handleFiles(key,
                                    List.of(file.toFile()), false))));
        }

        // 拖拽处理器只装在文件/目录行上（含受管上传框内部每个节点）
        Node dirLabel = findById(root, "label-download-dir");
        Node dirField = findById(root, "ctl-download-dir");
        Node dirBrowse = findById(root, "browse-download-dir");
        ok("目录行的标签、输入框、浏览按钮都接了拖拽",
                hasDropHandlers(dirLabel) && hasDropHandlers(dirField) && hasDropHandlers(dirBrowse));
        ok("文本行的标签、输入框没接拖拽",
                !hasDropHandlers(findById(root, "label-proxy-url"))
                        && !hasDropHandlers(findById(root, "ctl-proxy-url")));
        ok("字符集下拉框没接拖拽", !hasDropHandlers(findById(root, "ctl-ytdlp-charset")));

        List<Button> browses = findNodes(root, Button.class).stream()
                .filter(button -> "浏览…".equals(button.getText())).collect(Collectors.toList());
        is("只剩下载目录一行有「浏览…」", browses.size(), 1);
        is("「浏览…」的 id", browses.get(0).getId(), "browse-download-dir");
        is("没有「上传…」按钮（受管项换成上传框了）",
                findNodes(root, Button.class).stream().filter(b -> "上传…".equals(b.getText())).count(), 0L);

        for (String key : MANAGED_KEYS) {
            Node label = findById(root, "label-" + ConfigDialog.idKey(key));
            ConfigDialog.UploadBox box = dialog.uploadBoxes.get(key);
            ok(key + " 行的标签和上传框都接了拖拽",
                    hasDropHandlers(label) && hasDropHandlers(box));
            ok(key + " 行上传框内部每个节点都接了拖拽", allNodesHaveDrop(box));
            is("上传框里的按钮是「重新选择」「清除」", buttonTexts(box), List.of("重新选择", "清除"));

            // 点「清除」清成空，当闸门的对照组：这一行的复制只认真拖拽，粘贴形状（isDrop=false）
            // 进来必须原封不动，否则剪贴板里有文件时误按 Ctrl+V 就把用户目录里的 cookies 或工具换了
            onFx(() -> findButton(box, "清除").fire());
            String emptied = fx(box::displayText);
            ok(key + " 行点「清除」后框里回到提示语且值为空",
                    emptied.contains("拖到这里") && fx(box::value).isEmpty());
            ok(key + " 行对非拖拽形状不认，框里原封不动",
                    Boolean.FALSE.equals(fx(() -> dialog.handleFiles(key, List.of(file.toFile()), false)))
                            && fx(box::value).isEmpty()
                            && emptied.equals(fx(box::displayText)));
        }

        fx(() -> {
            dialog.close();
            return null;
        });
        deleteRecursively(dir);
    }

    /** 自检专用：用临时目录里的目标验证受管上传与受管目录上传，不碰用户目录里的 cookies 或工具 */
    private static void checkManagedUploadWithTempTargets() throws Exception {
        System.out.println("[受管上传到临时目标]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-upload");
        try {
            String targetFile = plainPath(dir.resolve("managed").resolve("test.bin"));
            String targetDir = plainPath(dir.resolve("managed").resolve("ffmpeg"));
            SettingsSchema schema = SettingsSchema.of(List.of(
                    SettingSection.of("测试工具",
                            SettingField.managedFile("test.bin", "测试文件", "说明",
                                    targetFile, "测试文件"),
                            SettingField.managedDir("test.ffmpeg", "测试目录", "说明",
                                    targetDir, "测试文件夹", "a.exe", "b.exe"))));
            ConfigStore store = new ConfigStore(dir.resolve("custom.json"), schema);
            AtomicReference<ConfigDialog> holder = new AtomicReference<>();
            Throwable error = onFx(() -> holder.set(new ConfigDialog(null, store)));
            ok("自定义 schema 构造对话框不抛异常" + describe(error), error == null);
            if (error != null) {
                error.printStackTrace();
                return;
            }
            ConfigDialog dialog = holder.get();

            is("受管项都在上传框里", dialog.uploadBoxes.keySet(), Set.of("test.bin", "test.ffmpeg"));
            ConfigDialog.UploadBox fileBox = dialog.uploadBoxes.get("test.bin");
            ConfigDialog.UploadBox dirBox = dialog.uploadBoxes.get("test.ffmpeg");
            ok("文件没传时显示提示语", fx(fileBox::showingPlaceholder));

            Path payload = Files.writeString(dir.resolve("payload.bin"), "payload-data", StandardCharsets.UTF_8);
            Boolean installed = fx(() -> dialog.installUpload("test.bin", payload));
            ok("单文件上传成功", Boolean.TRUE.equals(installed));
            is("文件复制到了受管目标", Files.readString(dir.resolve("managed").resolve("test.bin"),
                    StandardCharsets.UTF_8), "payload-data");
            is("上传后框里的值变成受管路径", fx(fileBox::value), targetFile);
            is("上传后框里显示路径而不是提示语", fx(fileBox::displayText), targetFile);
            ok("上传后不再是占位状态", !fx(fileBox::showingPlaceholder));

            Path sourceDir = Files.createDirectory(dir.resolve("ffmpeg-src"));
            Files.writeString(sourceDir.resolve("a.exe"), "a-data", StandardCharsets.UTF_8);
            Files.writeString(sourceDir.resolve("b.exe"), "b-data", StandardCharsets.UTF_8);
            Files.writeString(sourceDir.resolve("ignored.exe"), "ignore", StandardCharsets.UTF_8);
            Boolean installedDir = fx(() -> dialog.installUpload("test.ffmpeg", sourceDir));
            ok("目录型上传成功", Boolean.TRUE.equals(installedDir));
            is("清单里的 a.exe 装进去了",
                    Files.readString(dir.resolve("managed").resolve("ffmpeg").resolve("a.exe"),
                            StandardCharsets.UTF_8), "a-data");
            is("清单里的 b.exe 装进去了",
                    Files.readString(dir.resolve("managed").resolve("ffmpeg").resolve("b.exe"),
                            StandardCharsets.UTF_8), "b-data");
            ok("清单外的文件不拷", !Files.exists(dir.resolve("managed").resolve("ffmpeg").resolve("ignored.exe")));
            is("目录上传后框里的值变成受管路径", fx(dirBox::value), targetDir);

            fx(() -> {
                dialog.close();
                return null;
            });
        } finally {
            deleteRecursively(dir);
        }
    }

    // ------------------------------------------------------------------ 主窗口

    private static void checkConfigWarningsReachLog() throws Exception {
        System.out.println("[配置警告进日志区]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-warn");
        try {
            ConfigStore store = new ConfigStore(dir.resolve("config.json"), realSchema());
            Properties edited = store.base();
            edited.setProperty("ytdlp.charset", "NOT-A-CHARSET");
            store.save(edited);

            AppContext context = AppContext.create(ToolRegistry.load(), dir.resolve("config.json"));
            ok("前提：Config 确实攒下了警告" + context.config().warnings(),
                    !context.config().warnings().isEmpty());

            AtomicReference<Stage> stageHolder = new AtomicReference<>();
            AtomicReference<MainWindow> holder = new AtomicReference<>();
            Throwable error = onFx(() -> {
                Stage stage = new Stage();
                stageHolder.set(stage);
                holder.set(new MainWindow(stage, context));
            });
            ok("构造不抛异常" + describe(error), error == null);
            if (error != null) {
                error.printStackTrace();
                return;
            }
            Stage stage = stageHolder.get();
            MainWindow window = holder.get();

            String log = awaitFx(() -> window.logView().getText(),
                    text -> text.contains("ytdlp.charset"), 5000);
            ok("日志区里出现了这条警告" + (log.isEmpty() ? "（日志区是空的）" : ""),
                    log.contains("ytdlp.charset"));

            onFx(() -> {
                window.queue().shutdownNow();
                window.killChildrenNow();
                stage.close();
            });
        } finally {
            deleteRecursively(dir);
        }
    }

    /**
     * 「添加」之后队列自己就开跑（界面上没有「开始」按钮），「重试」按钮也真的接通了；
     * 重试走的是拒绝路径——那一行还在运行中，点重试应当说清为什么没动它。
     * 必须注入假工具：添加就会启动 worker，拿真工具会去调 yt-dlp。
     */
    private static void checkRetryButton() throws Exception {
        System.out.println("[添加即开跑与重试按钮]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-retry");
        BlockingTool tool = new BlockingTool();
        AtomicReference<MainWindow> holder = new AtomicReference<>();
        try {
            ToolProvider provider = new ToolProvider() {
                @Override
                public List<SettingSection> settings() {
                    return List.of();
                }

                @Override
                public List<Tool> create(Config config) {
                    return List.of(tool);
                }
            };
            AppContext context = AppContext.create(ToolRegistry.of(provider), dir.resolve("config.json"));

            Throwable buildError = onFx(() -> holder.set(new MainWindow(new Stage(), context)));
            ok("构造不抛异常" + describe(buildError), buildError == null);
            if (buildError != null) {
                buildError.printStackTrace();
                return;
            }
            MainWindow window = holder.get();
            Node root = fx(() -> window.stage().getScene().getRoot());

            ok("界面上没有「开始」按钮",
                    findNodes(root, Button.class).stream().noneMatch(b -> "开始".equals(b.getText())));

            Throwable actionError = onFx(() -> {
                window.input().setText("https://example.com/retry-me");
                ((Button) findById(root, "addBtn")).fire();
            });
            ok("输入 → 添加不抛异常" + describe(actionError), actionError == null);

            // 不点任何按钮，看那一行会不会自己跑起来；worker 在另一个线程上，只能轮询等
            String state = awaitFx(() -> window.table().getItems().isEmpty() ? ""
                            : TaskVisuals.stateText(window.table().getItems().get(0)),
                    value -> "运行中".equals(value), 10000);
            is("添加之后没人再点按钮，那一行自己进了「运行中」", state, "运行中");
            is("地址进了表格", fx(() -> window.table().getItems().size()), 1);
            is("表格里显示的是规整后的地址", fx(() -> window.table().getItems().get(0).input()),
                    "https://example.com/retry-me");

            Throwable retryError = onFx(() -> {
                window.table().getSelectionModel().select(0);
                ((Button) findById(root, "retryBtn")).fire();
            });
            ok("选中 → 重试不抛异常" + describe(retryError), retryError == null);

            // 等日志刷新出来
            String log = awaitFx(() -> window.logView().getText(),
                    text -> text.contains("已加入 1 个地址，开跑") && text.contains("没有可重试的任务"), 5000);

            is("被拒绝的行没被改动",
                    fx(() -> TaskVisuals.stateText(window.table().getItems().get(0))), "运行中");
            ok("日志里报的是加了就开跑" + (log.isEmpty() ? "（日志区是空的）" : ""),
                    log.contains("已加入 1 个地址，开跑"));
            ok("日志里说清了为什么没动" + (log.isEmpty() ? "（日志区是空的）" : ""),
                    log.contains("没有可重试的任务"));

            String status = fx(window::statusText);
            ok("状态栏统计到了运行中的任务：" + status,
                    status.contains("运行中 1") && status.contains("排队 0"));
        } finally {
            // 先放行卡着的假工具：让它自己跑完收尾，别把状态机停在半路
            tool.release();
            MainWindow window = holder.get();
            if (window != null) {
                onFx(() -> {
                    window.queue().shutdownNow();
                    window.killChildrenNow();
                    window.stage().close();
                });
            }
            Thread.sleep(100);
            deleteRecursively(dir);
        }
    }

    /** 真正建一次主窗口但不显示：抓装配、图标、样式、按钮接线这类错 */
    private static void checkMainWindowBuilds() throws Exception {
        System.out.println("[主窗口装配]");
        Path dir = Files.createTempDirectory("zllcy-cli-hub-uicheck-window");
        try {
            AppContext context = AppContext.create(ToolRegistry.load(), dir.resolve("config.json"));
            AtomicReference<Stage> stageHolder = new AtomicReference<>();
            AtomicReference<MainWindow> holder = new AtomicReference<>();
            Throwable error = onFx(() -> {
                Stage stage = new Stage();
                stageHolder.set(stage);
                holder.set(new MainWindow(stage, context));
            });
            ok("MainWindow 构造不抛异常" + describe(error), error == null);
            if (error != null) {
                error.printStackTrace();
                return;
            }
            Stage stage = stageHolder.get();
            MainWindow window = holder.get();

            is("标题", fx(stage::getTitle), "zllcy-cli-hub");
            ok("关窗交给确认逻辑处理，而不是直接退出", fx(stage::getOnCloseRequest) != null);
            ok("窗口图标装上了（" + fx(() -> stage.getIcons().size()) + " 张）",
                    fx(() -> !stage.getIcons().isEmpty()));
            ok("样式表 app.css 挂上了",
                    fx(() -> stage.getScene().getStylesheets().stream()
                            .anyMatch(url -> url.endsWith("app.css"))));

            Node root = fx(() -> stage.getScene().getRoot());
            ok("输入框、表格、日志区、状态栏都在",
                    findById(root, "input") != null && findById(root, "tasks") != null
                            && findById(root, "log") != null && findById(root, "status") != null);
            is("按钮齐全", buttonIds(root),
                    List.of("updateToolsBtn", "configBtn", "addBtn", "cancelSelectedBtn",
                            "retryBtn", "cancelAllBtn"));
            is("初始状态栏", fx(window::statusText),
                    "排队 0 · 运行中 0 · 完成 0 · 失败 0 · 已取消 0");
            ok("构建时已把 pom.xml 的版本号写入资源", AppVersion.VALUE.matches("\\d+\\.\\d+\\.\\d+.*"));
            Node version = findById(root, "version");
            ok("右下角显示版本号 v" + AppVersion.VALUE, version instanceof Label
                    && ("v" + AppVersion.VALUE).equals(((Label) version).getText()));
            ok("右下角不再显示 Java / JavaFX 版本", findNodes(root, Label.class).stream()
                    .map(Label::getText)
                    .filter(text -> text != null)
                    .noneMatch(text -> text.contains("JAVA 21") || text.contains("JAVAFX 21")));

            onFx(() -> {
                window.queue().shutdownNow();
                stage.close();
            });
        } finally {
            deleteRecursively(dir);
        }
    }

    private static void checkLogView() throws Exception {
        System.out.println("[日志区]");
        Throwable error = onFx(() -> {
            LogView log = new LogView();
            log.append("\u001B[31m红字\u001B[0m\r\n普通");
            is("ANSI 转义和裸 \\r 被剥掉", log.getText(), "红字\n普通");

            StringBuilder bulk = new StringBuilder();
            for (int i = 0; i < 2100; i++) {
                bulk.append("L").append(i).append('\n');
            }
            log.append(bulk.toString());
            String text = log.getText();
            ok("超过上限时从头部删行，保留最后 2000 行",
                    text.startsWith("L101\n") && text.contains("L2099")
                            && !text.contains("\nL0\n"));
            log.append(null);
            log.append("");
            ok("空内容不改变日志", log.getText().equals(text));
        });
        ok("日志区逻辑不抛异常" + describe(error), error == null);
    }

    // ------------------------------------------------------------------ 工具

    private static SettingsSchema realSchema() {
        return SettingsSchema.of(ToolRegistry.load().settings());
    }

    private static final class StubTool implements Tool {

        private final String name;

        StubTool(String name) {
            this.name = name;
        }

        @Override
        public ToolDescriptor descriptor() {
            return ToolDescriptor.of("stub-" + name, name, "自检假工具", 0);
        }

        @Override
        public boolean supports(String input) {
            return true;
        }

        @Override
        public CommandResult execute(String input, ToolContext context) {
            throw new UnsupportedOperationException("自检不真的执行");
        }
    }

    /** 卡在 execute() 里不返回，让任务停在「运行中」——给「加了就开跑」当靶子 */
    private static final class BlockingTool implements Tool {

        private final CountDownLatch released = new CountDownLatch(1);

        @Override
        public ToolDescriptor descriptor() {
            return ToolDescriptor.of("blocking", "自检假工具", "卡住", 0);
        }

        @Override
        public boolean supports(String input) {
            return true;
        }

        @Override
        public CommandResult execute(String input, ToolContext context) {
            try {
                // 中断也放行：关窗那条路会打断 worker，别把它永远挂在这儿
                released.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return CommandResult.notLaunched("自检：没有真的执行");
        }

        void release() {
            released.countDown();
        }
    }

    private static final TaskQueue.Sink SINK = new TaskQueue.Sink() {
        @Override
        public void log(String line) {
        }

        @Override
        public void rowChanged() {
        }
    };

    // ------------------------------------------------------------------ 线程与查找辅助

    private static <T> T fx(Callable<T> action) {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        try {
            return task.get(15, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(cause);
        } catch (TimeoutException e) {
            throw new RuntimeException("FX 线程任务超时", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private static Throwable onFx(Runnable action) {
        try {
            fx(() -> {
                action.run();
                return null;
            });
            return null;
        } catch (RuntimeException e) {
            return e.getCause() != null ? e.getCause() : e;
        }
    }

    private static String awaitFx(Callable<String> probe, Predicate<String> done, long timeoutMs)
            throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String value = fx(probe);
        while (!done.test(value) && System.currentTimeMillis() < deadline) {
            Thread.sleep(30);
            value = fx(probe);
        }
        return value;
    }

    private static <T extends Node> List<T> findNodes(Node root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collectNodes(root, type, found);
        return found;
    }

    private static <T extends Node> void collectNodes(Node node, Class<T> type, List<T> found) {
        if (node == null) {
            return;
        }
        if (type.isInstance(node)) {
            found.add(type.cast(node));
        }
        if (node instanceof ScrollPane scroll && scroll.getContent() != null) {
            collectNodes(scroll.getContent(), type, found);
        }
        if (node instanceof SplitPane split) {
            for (Node item : split.getItems()) {
                collectNodes(item, type, found);
            }
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectNodes(child, type, found);
            }
        }
    }

    private static Node findById(Node root, String id) {
        if (root == null) {
            return null;
        }
        if (id.equals(root.getId())) {
            return root;
        }
        if (root instanceof ScrollPane scroll && scroll.getContent() != null) {
            Node found = findById(scroll.getContent(), id);
            if (found != null) {
                return found;
            }
        }
        if (root instanceof SplitPane split) {
            for (Node item : split.getItems()) {
                Node found = findById(item, id);
                if (found != null) {
                    return found;
                }
            }
        }
        if (root instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node found = findById(child, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Button findButton(Node root, String text) {
        for (Button button : findNodes(root, Button.class)) {
            if (text.equals(button.getText())) {
                return button;
            }
        }
        throw new IllegalStateException("没找到「" + text + "」按钮");
    }

    private static List<String> buttonTexts(Node root) {
        return findNodes(root, Button.class).stream().map(Button::getText).collect(Collectors.toList());
    }

    private static List<String> buttonIds(Node root) {
        return findNodes(root, Button.class).stream().map(Button::getId).collect(Collectors.toList());
    }

    private static boolean hasDropHandlers(Node node) {
        return node != null && node.getOnDragOver() != null && node.getOnDragDropped() != null;
    }

    private static boolean allNodesHaveDrop(Node node) {
        if (!hasDropHandlers(node)) {
            return false;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                if (!allNodesHaveDrop(child)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String plainPath(Path path) {
        return path.toAbsolutePath().toString().replace('\\', '/');
    }

    private static String describe(Throwable error) {
        return error == null ? "" : "：" + error;
    }

    private static void deleteRecursively(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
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

    private static void near(String what, double actual, double expected) {
        ok(what + "（期望 " + expected + "，实际 " + actual + "）",
                Math.abs(actual - expected) < 0.001);
    }
}
