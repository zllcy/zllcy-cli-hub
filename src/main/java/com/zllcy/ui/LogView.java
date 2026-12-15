package com.zllcy.ui;

import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TextArea;

/**
 * 日志区：只保留最后若干行，剥掉 ANSI 颜色转义，用户没往上翻时自动滚到底部。
 *
 * @author zllcy
 */
public final class LogView extends TextArea {

    /** 只保留最后这么多行：yt-dlp 一个视频的输出能上万行，不封顶迟早吃光内存 */
    private static final int MAX_LINES = 2000;

    /** ANSI 颜色转义；fatih/color（tdl 用的）在非 TTY 下自动关色，但别的工具可能发 */
    private static final String ANSI_ESCAPE = "\u001B\\[[;\\d]*[ -/]*[@-~]";

    /** 距底部多少像素内算「贴着底」；超过这个阈值就不再自动滚动 */
    private static final int AUTOSCROLL_SLACK = 40;

    public LogView() {
        setId("log");
        setEditable(false);
        setWrapText(false);
        getStyleClass().add("log-area");
    }

    public void append(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        // 必须在插入之前判断：插入之后滚动条已经跟着动了，就分不清用户本来在哪
        boolean stickToBottom = isAtBottom();

        appendText(sanitize(text));
        trimToMaxLines();

        if (stickToBottom) {
            positionCaret(getLength());
            setScrollTop(Double.MAX_VALUE);
        }
    }

    /** 裸 \r 在日志区里不是换行，直接删掉；ANSI 转义也一并剥掉 */
    private static String sanitize(String text) {
        return text.replace("\r", "").replaceAll(ANSI_ESCAPE, "");
    }

    /** 从头部删多余的行；不整段 setText 重建，避免丢掉滚动位置和选中的文本 */
    private void trimToMaxLines() {
        String content = getText();
        int lineCount = 1;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                lineCount++;
            }
        }
        if (lineCount <= MAX_LINES) {
            return;
        }
        int excess = lineCount - MAX_LINES;
        int cut = 0;
        int newlines = 0;
        while (cut < content.length() && newlines < excess) {
            if (content.charAt(cut) == '\n') {
                newlines++;
            }
            cut++;
        }
        if (cut > 0) {
            deleteText(0, cut);
        }
    }

    private boolean isAtBottom() {
        for (Node node : lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL) {
                return bar.getValue() + bar.getVisibleAmount() >= bar.getMax() - AUTOSCROLL_SLACK;
            }
        }
        // 还没布局出滚动条：当作贴底，首次输出自动跟到底部
        return true;
    }
}
