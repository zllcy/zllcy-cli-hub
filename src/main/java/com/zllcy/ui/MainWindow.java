package com.zllcy.ui;

import com.zllcy.AppContext;
import com.zllcy.AppVersion;
import com.zllcy.config.Config;
import com.zllcy.config.CookieImporter;
import com.zllcy.config.ConfigStore;
import com.zllcy.task.TaskQueue;
import com.zllcy.task.TaskState;
import com.zllcy.task.ToolTask;
import com.zllcy.update.ToolUpdateManager;
import com.zllcy.update.UpdateStatus;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 主窗口：顶部品牌栏 + 输入卡片，中间任务列表与终端输出卡片，底部状态栏。
 * <p>
 * 跨线程只有一条主线：<b>后台线程（worker、工具回调）只往 {@link #pending} 里塞事件，
 * FX 线程上由 {@link #flush()} 整批取走</b>。界面组件只在这一步动。
 *
 * @author zllcy
 */
public final class MainWindow {

    /** 投递到 FX 线程的「刷新表格」事件；和日志行（String）混在同一队列里以保证顺序 */
    private static final Object ROW_CHANGED = new Object();

    /** 积压超过这个数就丢日志行，防止后台狂刷吃光内存 */
    private static final int MAX_PENDING_EVENTS = 5000;

    private final Stage stage;
    private final AppContext context;
    private final ConfigStore store;
    private final TaskQueue queue;
    private final ToolUpdateManager updateManager;
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tool-update");
        thread.setDaemon(true);
        return thread;
    });

    private final TextArea input = new TextArea();
    private final TaskTable table = new TaskTable();
    private final LogView logView = new LogView();
    private final Label statusLabel = new Label();
    private final CookieImporter cookieImporter = new CookieImporter(this::post);
    private Button updateButton;
    private final AtomicBoolean updateBusy = new AtomicBoolean();
    private final AtomicBoolean autoCheckStarted = new AtomicBoolean();

    // 攒成一批再唤醒 FX 线程：否则「每行一次 runLater」会把事件队列打爆
    private final BlockingQueue<Object> pending = new LinkedBlockingQueue<>();
    private final AtomicBoolean flushScheduled = new AtomicBoolean();

    private final TaskQueue.Sink sink = new TaskQueue.Sink() {
        @Override
        public void log(String line) {
            post(line);
        }

        @Override
        public void rowChanged() {
            post(ROW_CHANGED);
        }
    };

    public MainWindow(Stage stage, AppContext context) {
        this.stage = stage;
        this.context = context;
        this.store = context.store();
        this.queue = new TaskQueue(context.router(), context.config(), sink);
        this.updateManager = new ToolUpdateManager(context.registry().updaters());
        reportConfigWarnings(context.config());

        BorderPane root = new BorderPane();
        root.getStyleClass().add("root-pane");
        root.setTop(buildHeader());

        VBox content = new VBox(12);
        content.getStyleClass().add("content-area");
        content.setPadding(new Insets(14, 18, 12, 18));
        SplitPane center = buildCenter();
        VBox.setVgrow(center, Priority.ALWAYS);
        content.getChildren().addAll(buildInputPanel(), center);
        root.setCenter(content);
        root.setBottom(buildStatusBar());

        Scene scene = new Scene(root, 1080, 760);
        URL css = MainWindow.class.getResource("/app.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        stage.setScene(scene);
        stage.setTitle("zllcy-cli-hub");
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        AppIcon.applyTo(stage);
        stage.setOnCloseRequest(this::onCloseRequest);
        updateStatus();
    }

    public void show() {
        stage.show();
        cookieImporter.configure(context.config());
        if (autoCheckStarted.compareAndSet(false, true) && !updateManager.updaters().isEmpty()) {
            Config snapshot = context.config();
            updateExecutor.submit(() -> handleAutoCheck(updateManager.checkAll(snapshot)));
        }
    }

    /** 关窗流程和 shutdown hook 共用：同步杀掉正在运行的进程树 */
    public void killChildrenNow() {
        cookieImporter.close();
        queue.killRunningNow();
        updateExecutor.shutdownNow();
    }

    private HBox buildHeader() {
        Node logo = brandLogo();
        Label title = new Label("zllcy-cli-hub");
        title.getStyleClass().add("app-title");
        Label subtitle = new Label("CLI TOOLBOX  ·  命令行工具集成");
        subtitle.getStyleClass().add("app-subtitle");
        VBox titles = new VBox(1, title, subtitle);

        HBox brand = new HBox(10);
        brand.setAlignment(Pos.CENTER_LEFT);
        if (logo != null) {
            brand.getChildren().add(logo);
        }
        brand.getChildren().add(titles);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        updateButton = button("更新工具", "updateToolsBtn", this::updateTools, "ghost-button");
        updateButton.setTooltip(new Tooltip("检测并更新 tdl / yt-dlp / deno / ffmpeg"));
        Button config = button("配置", "configBtn", this::openConfig, "ghost-button");
        UiIcon.UPDATE.apply(updateButton);
        UiIcon.SETTINGS.apply(config);
        HBox headerActions = new HBox(8, updateButton, config);
        headerActions.setAlignment(Pos.CENTER_RIGHT);

        HBox header = new HBox(12, brand, spacer, headerActions);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("app-header");
        header.setPadding(new Insets(12, 18, 12, 18));
        return header;
    }

    private static Node brandLogo() {
        URL url = MainWindow.class.getResource("/icon.png");
        if (url == null) {
            return null;
        }
        Image image = new Image(url.toExternalForm(), 34, 34, true, true);
        if (image.isError() || image.getWidth() <= 0) {
            return null;
        }
        ImageView view = new ImageView(image);
        view.setFitWidth(34);
        view.setFitHeight(34);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.getStyleClass().add("app-logo");
        return view;
    }

    private VBox buildInputPanel() {
        Label title = new Label("新建任务");
        title.getStyleClass().add("card-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label hint = new Label("多个地址用空格或换行分隔");
        hint.getStyleClass().add("card-meta");
        HBox heading = new HBox(8, title, spacer, hint);
        heading.setAlignment(Pos.CENTER_LEFT);

        input.setId("input");
        input.setPromptText("粘贴链接或命令…");
        input.setWrapText(true);
        input.setPrefRowCount(3);
        input.setMinHeight(72);
        input.setPrefHeight(76);
        input.getStyleClass().add("input-area");
        input.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() && event.getCode() == KeyCode.ENTER) {
                addTasks();
                event.consume();
            }
        });

        Button add = button("添加任务", "addBtn", this::addTasks, "primary-button");
        Button cancelSelected = button("取消选中", "cancelSelectedBtn",
                this::cancelSelected, "secondary-button");
        Button retry = button("重试", "retryBtn", this::retrySelected, "secondary-button");
        Button cancelAll = button("全部取消", "cancelAllBtn", this::cancelAll, "danger-button");

        UiIcon.ADD.apply(add);
        UiIcon.CLOSE.apply(cancelSelected);
        UiIcon.RETRY.apply(retry);
        UiIcon.STOP.apply(cancelAll);
        Label shortcut = new Label("Ctrl + Enter");
        shortcut.getStyleClass().add("shortcut");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox actions = new HBox(10, add, shortcut, gap, cancelSelected, retry, cancelAll);
        actions.getStyleClass().add("action-row");
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox panel = new VBox(10, heading, input, actions);
        panel.getStyleClass().addAll("card", "input-card");
        panel.setPadding(new Insets(14, 16, 14, 16));
        return panel;
    }

    private SplitPane buildCenter() {
        Label taskTitle = new Label("任务队列");
        taskTitle.getStyleClass().add("card-title");
        Region taskSpacer = new Region();
        HBox.setHgrow(taskSpacer, Priority.ALWAYS);
        Label taskHint = new Label("多选后可取消 / 重试");
        taskHint.getStyleClass().add("card-meta");
        HBox taskHeader = new HBox(8, taskTitle, taskSpacer, taskHint);
        taskHeader.setAlignment(Pos.CENTER_LEFT);
        taskHeader.getStyleClass().add("card-header");

        VBox.setVgrow(table, Priority.ALWAYS);
        VBox taskCard = new VBox(taskHeader, table);
        taskCard.getStyleClass().addAll("card", "task-card");

        Label logTitle = new Label("输出日志");
        logTitle.getStyleClass().add("terminal-title");
        UiIcon.TERMINAL.apply(logTitle);
        Region logSpacer = new Region();
        HBox.setHgrow(logSpacer, Priority.ALWAYS);
        Label live = new Label("● 实时输出");
        live.getStyleClass().add("terminal-status");
        HBox logHeader = new HBox(8, logTitle, logSpacer, live);
        logHeader.setAlignment(Pos.CENTER_LEFT);
        logHeader.getStyleClass().add("terminal-header");

        VBox.setVgrow(logView, Priority.ALWAYS);
        VBox logCard = new VBox(logHeader, logView);
        logCard.getStyleClass().add("terminal-card");

        SplitPane split = new SplitPane(taskCard, logCard);
        split.setOrientation(Orientation.VERTICAL);
        split.setDividerPositions(0.48);
        split.getStyleClass().add("main-split");
        return split;
    }

    private HBox buildStatusBar() {
        statusLabel.setId("status");
        statusLabel.getStyleClass().add("status-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label version = new Label("v" + AppVersion.VALUE);
        version.setId("version");
        version.getStyleClass().add("status-meta");
        HBox bar = new HBox(8, statusLabel, spacer, version);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("status-bar");
        bar.setPadding(new Insets(6, 18, 6, 18));
        return bar;
    }

    private static Button button(String text, String id, Runnable action, String styleClass) {
        Button button = new Button(text);
        button.setId(id);
        button.getStyleClass().add(styleClass);
        button.setOnAction(event -> action.run());
        return button;
    }

    void addTasks() {
        String text = input.getText() == null ? "" : input.getText().trim();
        if (text.isEmpty()) {
            return;
        }

        List<String> tokens = new ArrayList<>();
        for (String token : text.split("\\s+")) {
            if (!token.isBlank()) {
                tokens.add(token);
            }
        }
        if (tokens.isEmpty()) {
            return;
        }

        List<ToolTask> added = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            added.add(queue.add(token));
        }
        table.addBatch(added);
        input.clear();
        // 加了就开跑（界面上没有「开始」按钮）。漏掉这行，任务会永远停在「排队中」
        queue.start();
        post("已加入 " + tokens.size() + " 个地址，开跑");
    }

    void cancelSelected() {
        List<ToolTask> selected = table.selectedTasks();
        if (selected.isEmpty()) {
            post("先在列表里选中要取消的任务");
            return;
        }
        for (ToolTask task : selected) {
            queue.cancel(task);
        }
    }

    /**
     * 成功和跳过的个数都要报：只报成功数的话，选中「运行中」的行点下去毫无反应，像按钮坏了
     */
    void retrySelected() {
        List<ToolTask> selected = table.selectedTasks();
        if (selected.isEmpty()) {
            post("先在列表里选中要重试的任务");
            return;
        }
        int retried = 0;
        for (ToolTask task : selected) {
            if (queue.retry(task)) {
                retried++;
            }
        }
        int skipped = selected.size() - retried;
        if (retried == 0) {
            post("没有可重试的任务：只有已失败和已取消的能重试");
            return;
        }
        // 幂等；重新入队的任务不能指望 worker 恰好还醒着
        queue.start();
        post("已重新排队 " + retried + " 个任务"
                + (skipped > 0 ? "，跳过 " + skipped + " 个（只有已失败和已取消的能重试）" : ""));
    }

    void cancelAll() {
        int count = queue.cancelAll();
        post(count > 0 ? "已取消 " + count + " 个任务" : "没有可取消的任务");
    }

    /** 手动检查：确认后逐个下载安装；整个流程在独立的单线程里跑，不阻塞 FX 线程 */
    void updateTools() {
        if (!updateBusy.compareAndSet(false, true)) {
            post("[更新] 已有更新任务在进行中");
            return;
        }
        Config snapshot = context.config();
        updateButton.setDisable(true);
        updateButton.setText("检查中…");
        post("[更新] 正在检查工具更新…");
        updateExecutor.submit(() -> {
            List<UpdateStatus> statuses;
            try {
                statuses = updateManager.checkAll(snapshot);
            } catch (Throwable t) {
                post("[更新] 检查工具更新失败：" + describe(t));
                runOnFx(this::finishUpdateBusy);
                return;
            }
            runOnFx(() -> handleManualCheck(statuses, snapshot));
        });
    }

    private void handleAutoCheck(List<UpdateStatus> statuses) {
        List<UpdateStatus> available = new ArrayList<>();
        List<UpdateStatus> failed = new ArrayList<>();
        for (UpdateStatus status : statuses) {
            if (status.updateAvailable()) {
                available.add(status);
            } else if (status.failed()) {
                failed.add(status);
            }
        }
        if (!available.isEmpty()) {
            post("[更新] 检测到 " + available.size() + " 个工具可更新：");
            for (UpdateStatus status : available) {
                post("[更新]   " + status.name() + " " + status.currentLabel()
                        + " → " + status.latestVersion());
            }
            post("[更新] 点击右上角「更新工具」下载并安装");
        }
        for (UpdateStatus status : failed) {
            post("[更新] " + status.name() + " 检查更新失败：" + status.message());
        }
        if (available.isEmpty() && failed.isEmpty()) {
            post("[更新] 工具检查完成：全部已是最新版本");
        }
    }

    /** 只在 FX 线程上调用：展示检查结果，有更新时弹确认框 */
    private void handleManualCheck(List<UpdateStatus> statuses, Config snapshot) {
        List<UpdateStatus> available = new ArrayList<>();
        for (UpdateStatus status : statuses) {
            if (status.updateAvailable()) {
                available.add(status);
                post("[更新] " + status.name() + " 有更新：" + status.currentLabel()
                        + " → " + status.latestVersion());
            } else if (status.failed()) {
                post("[更新] " + status.name() + " 检查更新失败：" + status.message());
            } else if (status.skipped()) {
                post("[更新] " + status.name() + " 已跳过：" + status.message());
            } else {
                post("[更新] " + status.name() + " 已是最新：" + status.currentVersion());
            }
        }
        if (available.isEmpty()) {
            post("[更新] 没有可更新的工具");
            finishUpdateBusy();
            return;
        }

        StringBuilder message = new StringBuilder("发现 ")
                .append(available.size()).append(" 个工具可更新：\n\n");
        for (UpdateStatus status : available) {
            message.append("  ").append(status.name()).append("  ")
                    .append(status.currentLabel()).append(" → ")
                    .append(status.latestVersion()).append('\n');
        }
        message.append("\n更新会下载并替换到用户目录 .zllcy-cli-hub/tools/<工具>/ 下；正在运行或被占用的工具可能无法替换。\n是否立即下载并安装？");
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(stage);
        alert.setTitle("更新工具");
        alert.setHeaderText("发现 " + available.size() + " 个工具可更新");
        alert.setContentText(message.toString());
        ButtonType install = new ButtonType("立即更新", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(install, cancel);
        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isEmpty() || choice.get() != install) {
            post("[更新] 已取消工具更新");
            finishUpdateBusy();
            return;
        }
        updateButton.setText("更新中…");
        updateExecutor.submit(() -> runUpdates(available, snapshot));
    }

    private void runUpdates(List<UpdateStatus> available, Config snapshot) {
        int success = 0;
        List<String> failures = new ArrayList<>();
        post("[更新] 开始更新 " + available.size() + " 个工具…");
        for (UpdateStatus status : available) {
            try {
                updateManager.update(status, snapshot, this::post);
                success++;
            } catch (Exception e) {
                String reason = describe(e);
                failures.add(status.name() + "：" + reason);
                post("[更新] " + status.name() + " 更新失败：" + reason);
            }
        }
        post("[更新] 工具更新结束：成功 " + success + " 个"
                + (failures.isEmpty() ? "" : "，失败 " + failures.size() + " 个"));
        runOnFx(this::finishUpdateBusy);
    }

    /** 只在 FX 线程上调用 */
    private void finishUpdateBusy() {
        updateButton.setText("更新工具");
        updateButton.setDisable(false);
        updateBusy.set(false);
    }

    private void runOnFx(Runnable action) {
        try {
            Platform.runLater(action);
        } catch (IllegalStateException e) {
            // JavaFX 工具包正在关闭
        }
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    void openConfig() {
        ConfigDialog dialog = new ConfigDialog(stage, store);
        // 模态，这一行会一直阻塞到对话框关掉
        dialog.showAndWait();
        if (!dialog.saved()) {
            return;
        }

        try {
            // 重新读文件而不是在内存里拼：Config 不可变，各处都从文件重新解释，
            // 才不会有「界面显示的」和「实际生效的」两份状态；走 context 是不绕开注入的那个 store
            context.reload();
        } catch (RuntimeException e) {
            post("配置已经写进文件了，但重新加载失败：" + e.getMessage());
            return;
        }
        queue.setRouter(context.router(), context.config());
        cookieImporter.configure(context.config());
        // 先报问题再说结论：重新解释配置可能带出新的警告（比如刚把字符集手打成不存在的名字），
        // 反过来的话「已生效」和紧随其后的警告读着像两件事
        reportConfigWarnings(context.config());
        post("配置已生效。正在运行的任务不受影响，排在后面的任务会用新配置");
    }

    /**
     * 把 {@link Config#warnings()} 送进日志区（{@code Config} 不知道自己在哪个线程上，也不打印）。
     * 走普通日志那条路，积压过多时同样会被丢。
     */
    private void reportConfigWarnings(Config config) {
        for (String warning : config.warnings()) {
            post(warning);
        }
    }

    private void onCloseRequest(javafx.stage.WindowEvent event) {
        if (queue.isBusy()) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.initOwner(stage);
            alert.setTitle("确认退出");
            alert.setHeaderText(null);
            alert.setContentText("还有任务没跑完。退出会强制结束它们，确定吗？");
            ButtonType exit = new ButtonType("退出", ButtonBar.ButtonData.OK_DONE);
            ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(exit, cancel);
            Optional<ButtonType> choice = alert.showAndWait();
            if (choice.isEmpty() || choice.get() != exit) {
                event.consume();
                return;
            }
        }
        queue.shutdownNow();
        Platform.exit();
    }

    /** 任意线程可调：日志行入队，状态事件是 {@link #ROW_CHANGED} */
    private void post(Object event) {
        if (event != ROW_CHANGED && pending.size() > MAX_PENDING_EVENTS) {
            // 减压阀：只丢日志；状态刷新一条都不能丢，否则界面显示的是过期状态
            return;
        }
        pending.add(event);
        if (flushScheduled.compareAndSet(false, true)) {
            scheduleFlush();
        }
    }

    private void scheduleFlush() {
        try {
            Platform.runLater(this::flush);
        } catch (IllegalStateException e) {
            // JavaFX 工具包正在关闭，没人再消费事件了
        }
    }

    /** 只在 FX 线程上跑 */
    private void flush() {
        // 先复位再取：反过来，复位后新入队的事件会看到 flushScheduled 仍是 true 而不唤醒，
        // 那批事件要等下一条事件捎带，最坏情况永远不来
        flushScheduled.set(false);

        List<Object> batch = new ArrayList<>();
        pending.drainTo(batch);

        StringBuilder text = new StringBuilder();
        boolean rowChanged = false;
        for (Object event : batch) {
            if (event == ROW_CHANGED) {
                rowChanged = true;
            } else {
                text.append((String) event).append('\n');
            }
        }

        // 先灌文本再刷表格：日志是原因、状态是结果，否则表里已显示「失败」而失败原因还没进日志区
        if (text.length() > 0) {
            logView.append(text.toString());
        }
        if (rowChanged) {
            table.refreshAll();
            updateStatus();
        }

        // 补一次：生产者在上面 set(false) 之后、走到这里之前入队，会误判成「已经有 flush 在排队」
        if (!pending.isEmpty() && flushScheduled.compareAndSet(false, true)) {
            scheduleFlush();
        }
    }

    private void updateStatus() {
        int queued = 0;
        int running = 0;
        int done = 0;
        int failed = 0;
        int canceled = 0;
        for (ToolTask task : table.getItems()) {
            switch (task.state()) {
                case QUEUED:
                    queued++;
                    break;
                case RUNNING:
                    running++;
                    break;
                case SUCCEEDED:
                    done++;
                    break;
                case FAILED:
                    failed++;
                    break;
                default:
                    // 这一支是 CANCELED；以后加新状态会当场被算进「已取消」，别删
                    canceled++;
                    break;
            }
        }
        statusLabel.setText("排队 " + queued + " · 运行中 " + running + " · 完成 " + done
                + " · 失败 " + failed + " · 已取消 " + canceled);
    }

    Stage stage() {
        return stage;
    }

    TaskQueue queue() {
        return queue;
    }

    TaskTable table() {
        return table;
    }

    LogView logView() {
        return logView;
    }

    TextArea input() {
        return input;
    }

    Label statusLabel() {
        return statusLabel;
    }

    AppContext context() {
        return context;
    }

    /** 自检用：等 FX 线程把已投递的事件冲刷完 */
    void flushNow() {
        flush();
    }

    /** 自检用：状态栏文字 */
    String statusText() {
        return statusLabel.getText();
    }

    /** 自检用：任务状态计数（防止 TaskState 增加新值后界面漏算） */
    static int countState(Iterable<ToolTask> tasks, TaskState state) {
        int count = 0;
        for (ToolTask task : tasks) {
            if (task.state() == state) {
                count++;
            }
        }
        return count;
    }
}
