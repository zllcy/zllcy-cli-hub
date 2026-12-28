package com.zllcy.ui;

import javafx.scene.control.Labeled;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/** 16px 线性图标，跟随按钮文字颜色。 */
enum UiIcon {
    ADD("M8 2V14 M2 8H14"),
    CLOSE("M3 3L13 13 M13 3L3 13"),
    STOP("M8 1A7 7 0 1 0 8 15A7 7 0 1 0 8 1 M3 3L13 13"),
    RETRY("M1.5 2V6H5.5 M2 6A6.2 6.2 0 1 1 2 10"),
    UPDATE("M8 1V10 M4 6L8 10L12 6 M1.5 10V14H14.5V10"),
    SETTINGS("M1 4H4 M8 4H15 M1 12H8 M12 12H15 M4 4a2 2 0 1 0 4 0a2 2 0 1 0 -4 0 M8 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"),
    SAVE("M1.5 8L6 12.5L14.5 3.5"),
    FOLDER("M1 13.5V2.5H6L8 4.5H15V13.5Z M1 7H15"),
    TERMINAL("M1 3L6 8L1 13 M8 13H15");

    private final String path;

    UiIcon(String path) {
        this.path = path;
    }

    void apply(Labeled label) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.setFill(null);
        icon.setStrokeWidth(1.6);
        icon.setStrokeLineCap(StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(StrokeLineJoin.ROUND);
        icon.strokeProperty().bind(label.textFillProperty());
        icon.setMouseTransparent(true);
        label.setGraphic(icon);
        label.setGraphicTextGap(8);
    }
}
