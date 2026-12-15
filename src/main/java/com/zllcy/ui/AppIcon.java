package com.zllcy.ui;

import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * 窗口图标。图片随程序放在资源里（{@code src/main/resources/icon.png}）。
 * <p>
 * 拆成几个尺寸交给系统挑；只给一张大图的话，小尺寸下由系统自己缩，会很糊。
 *
 * @author zllcy
 */
final class AppIcon {

    /** 资源文件名。没有这个文件就保持默认图标，不算错误 */
    private static final String RESOURCE = "/icon.png";

    /** 系统按场景和 DPI 挑，给齐这几种就够了 */
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private AppIcon() {
    }

    /** 给窗口装图标。资源缺失或读不动时什么都不做 */
    static void applyTo(Stage stage) {
        List<Image> images = load();
        if (!images.isEmpty()) {
            stage.getIcons().setAll(images);
        }
    }

    private static List<Image> load() {
        URL url = AppIcon.class.getResource(RESOURCE);
        if (url == null) {
            return List.of();
        }
        String external = url.toExternalForm();
        List<Image> images = new ArrayList<>();
        for (int size : SIZES) {
            Image image = new Image(external, size, size, true, true);
            if (!image.isError() && image.getWidth() > 0) {
                images.add(image);
            }
        }
        return images;
    }
}
