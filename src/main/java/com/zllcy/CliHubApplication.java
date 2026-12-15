package com.zllcy;

import com.zllcy.ui.MainWindow;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

/**
 * JavaFX 图形界面的应用类。实际主类见 {@link CliHubLauncher}。
 *
 * @author zllcy
 */
public final class CliHubApplication extends Application {

    private MainWindow window;

    @Override
    public void start(Stage stage) {
        AppContext context;
        try {
            context = AppContext.standard();
        } catch (RuntimeException e) {
            // 配置或工具注册表加载失败：在 FX 线程上用对话框说清楚，而不是抛一串堆栈
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("启动失败");
            alert.setHeaderText("配置加载失败");
            alert.setContentText(String.valueOf(e.getMessage()));
            alert.showAndWait();
            Platform.exit();
            return;
        }

        window = new MainWindow(stage, context);
        registerKillHook(window);
        window.show();
    }

    @Override
    public void stop() {
        if (window != null) {
            window.killChildrenNow();
        }
    }

    /**
     * 安全网：从 IDEA 点 Stop 或控制台 Ctrl+C 时 JVM 直接退出，走不到关窗流程；
     * 没有这个 hook，yt-dlp / ffmpeg 会变成孤儿进程继续跑。
     */
    private static void registerKillHook(MainWindow window) {
        try {
            Runtime.getRuntime().addShutdownHook(
                    new Thread(window::killChildrenNow, "kill-tool-children"));
        } catch (IllegalStateException e) {
            // JVM 已在关闭，加不进去就算了
        }
    }
}
