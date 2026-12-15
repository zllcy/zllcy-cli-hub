package com.zllcy.ui;

import com.zllcy.task.TaskState;
import com.zllcy.task.ToolTask;

/**
 * 任务在表格里的显示规则。独立成纯函数，界面单元格和自检共用同一套判断。
 *
 * @author zllcy
 */
public final class TaskVisuals {

    /** 进度单元格要画的内容 */
    public record ProgressDisplay(double progress, boolean indeterminate, String text) {
    }

    private TaskVisuals() {
    }

    /** 状态列文字：点了取消但进程还没死透时显示「取消中…」 */
    public static String stateText(ToolTask task) {
        if (task.isCancelRequested() && task.state() == TaskState.RUNNING) {
            return "取消中…";
        }
        return task.state().label();
    }

    /**
     * 进度规则：
     * <ul>
     *   <li>已完成：100%，哪怕全程没有百分比（tdl）也不用跑马灯</li>
     *   <li>运行中且有百分比：确定进度条</li>
     *   <li>运行中但解析不出百分比：不确定进度条（跑马灯）</li>
     *   <li>排队中 / 失败 / 已取消：空条——排队中也跑马灯的话，看着像已经在跑了</li>
     * </ul>
     */
    public static ProgressDisplay progress(ToolTask task) {
        TaskState state = task.state();
        double fraction = task.progress();
        if (state == TaskState.SUCCEEDED) {
            return new ProgressDisplay(1.0, false, "100%");
        }
        if (state == TaskState.RUNNING && fraction >= 0) {
            double clamped = Math.min(1.0, fraction);
            return new ProgressDisplay(clamped, false, Math.round(fraction * 100) + "%");
        }
        if (state == TaskState.RUNNING) {
            return new ProgressDisplay(0.0, true, "");
        }
        return new ProgressDisplay(0.0, false, "");
    }
}
