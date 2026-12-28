package com.zllcy.ui;

import com.zllcy.task.ToolTask;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务列表：序号、输入、工具、状态、进度、说明。
 *
 * @author zllcy
 */
public final class TaskTable extends TableView<ToolTask> {

    public TaskTable() {
        setId("tasks");
        setItems(FXCollections.observableArrayList());
        setPlaceholder(new Label("暂无任务"));
        getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<ToolTask, Integer> seqColumn = new TableColumn<>("#");
        seqColumn.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue().seq()));
        seqColumn.setPrefWidth(46);
        seqColumn.setSortable(false);

        TableColumn<ToolTask, String> inputColumn = new TableColumn<>("输入");
        inputColumn.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().input()));
        inputColumn.setCellFactory(column -> new InputCell());
        inputColumn.setPrefWidth(400);
        inputColumn.setSortable(false);

        TableColumn<ToolTask, String> toolColumn = new TableColumn<>("工具");
        toolColumn.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().tool()));
        toolColumn.setCellFactory(column -> new ToolCell());
        toolColumn.setPrefWidth(78);
        toolColumn.setSortable(false);

        TableColumn<ToolTask, String> stateColumn = new TableColumn<>("状态");
        stateColumn.setCellValueFactory(
                data -> new ReadOnlyStringWrapper(TaskVisuals.stateText(data.getValue())));
        stateColumn.setCellFactory(column -> new StateCell());
        stateColumn.setPrefWidth(88);
        stateColumn.setSortable(false);

        TableColumn<ToolTask, ToolTask> progressColumn = new TableColumn<>("进度");
        progressColumn.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue()));
        progressColumn.setCellFactory(column -> new ProgressCell());
        progressColumn.setPrefWidth(170);
        progressColumn.setSortable(false);

        TableColumn<ToolTask, String> messageColumn = new TableColumn<>("说明");
        messageColumn.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().message()));
        messageColumn.setCellFactory(column -> new MessageCell());
        messageColumn.setPrefWidth(240);
        messageColumn.setSortable(false);

        getColumns().addAll(seqColumn, inputColumn, toolColumn, stateColumn, progressColumn, messageColumn);
    }

    /** 只翻转显示顺序，实际入队顺序仍按输入排列。 */
    public void addBatch(List<ToolTask> tasks) {
        if (tasks.isEmpty()) return;
        getItems().addAll(0, tasks.reversed());
        scrollTo(0);
    }

    /** 整体刷新：任务数通常不多，不值得为「只刷一行」维护行号映射 */
    public void refreshAll() {
        refresh();
    }

    /** 当前选中的任务（过滤掉 JavaFX 选中模型里可能出现的 null） */
    public List<ToolTask> selectedTasks() {
        List<ToolTask> selected = new ArrayList<>();
        for (ToolTask task : getSelectionModel().getSelectedItems()) {
            if (task != null) {
                selected.add(task);
            }
        }
        return selected;
    }

    /** 输入单元格：等宽字体，长地址悬停可看全 */
    private static final class InputCell extends TableCell<ToolTask, String> {

        InputCell() {
            getStyleClass().add("input-cell");
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null || item.isEmpty()) {
                setText(null);
                setTooltip(null);
            } else {
                setText(item);
                setTooltip(new Tooltip(item));
            }
        }
    }

    /** 工具单元格：等宽小徽标 */
    private static final class ToolCell extends TableCell<ToolTask, String> {

        private final Label chip = new Label();

        ToolCell() {
            chip.getStyleClass().add("tool-chip");
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setAlignment(Pos.CENTER_LEFT);
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null || item.isEmpty()) {
                setGraphic(null);
                return;
            }
            chip.setText(item);
            setGraphic(chip);
        }
    }

    /** 状态单元格：不同状态用不同颜色的胶囊标签区分 */
    private static final class StateCell extends TableCell<ToolTask, String> {

        private final Label pill = new Label();

        StateCell() {
            pill.getStyleClass().add("state-pill");
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setAlignment(Pos.CENTER_LEFT);
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            ToolTask task = getTableRow() == null ? null : getTableRow().getItem();
            pill.getStyleClass().removeAll("state-queued", "state-running", "state-canceling",
                    "state-succeeded", "state-failed", "state-canceled");
            pill.getStyleClass().add(tone(task, item));
            pill.setText(item);
            setGraphic(pill);
        }

        private static String tone(ToolTask task, String text) {
            if (task != null) {
                return switch (task.state()) {
                    case QUEUED -> "state-queued";
                    case RUNNING -> task.isCancelRequested() ? "state-canceling" : "state-running";
                    case SUCCEEDED -> "state-succeeded";
                    case FAILED -> "state-failed";
                    case CANCELED -> "state-canceled";
                };
            }
            // 行还没绑上任务对象时按文字兜底
            return switch (text) {
                case "运行中" -> "state-running";
                case "取消中…" -> "state-canceling";
                case "已完成" -> "state-succeeded";
                case "失败" -> "state-failed";
                case "已取消" -> "state-canceled";
                default -> "state-queued";
            };
        }
    }

    /** 进度单元格：进度条 + 百分比文字（不确定进度时只显示跑马灯） */
    private static final class ProgressCell extends TableCell<ToolTask, ToolTask> {

        private final ProgressBar bar = new ProgressBar(0);
        private final Label text = new Label();
        private final HBox box = new HBox(8, bar, text);

        ProgressCell() {
            bar.setPrefWidth(100);
            bar.setMaxWidth(Double.MAX_VALUE);
            bar.setMinWidth(40);
            bar.getStyleClass().add("task-progress");
            HBox.setHgrow(bar, Priority.ALWAYS);
            text.getStyleClass().add("progress-text");
            text.setMinWidth(38);
            text.setAlignment(Pos.CENTER_RIGHT);
            box.setAlignment(Pos.CENTER_LEFT);
            box.setMaxWidth(Double.MAX_VALUE);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setAlignment(Pos.CENTER_LEFT);
        }

        @Override
        protected void updateItem(ToolTask task, boolean empty) {
            super.updateItem(task, empty);
            if (empty || task == null) {
                setGraphic(null);
                return;
            }
            TaskVisuals.ProgressDisplay display = TaskVisuals.progress(task);
            if (display.indeterminate()) {
                bar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
                text.setText("");
            } else {
                bar.setProgress(display.progress());
                text.setText(display.text());
            }
            setGraphic(box);
        }
    }

    /** 说明单元格：失败原因可能很长，完整内容放悬浮提示 */
    private static final class MessageCell extends TableCell<ToolTask, String> {

        MessageCell() {
            getStyleClass().add("message-cell");
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null || item.isEmpty()) {
                setText(null);
                setTooltip(null);
            } else {
                setText(item);
                setTooltip(new Tooltip(item));
            }
        }
    }
}
