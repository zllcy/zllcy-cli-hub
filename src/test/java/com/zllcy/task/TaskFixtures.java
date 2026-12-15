package com.zllcy.task;

/**
 * 测试辅助：{@link ToolTask} 的状态迁移是包内可见的（只该由 TaskQueue 调），
 * 界面自检需要摆出特定状态的任务，通过这里访问，不把生产代码的约束放开。
 *
 * @author zllcy
 */
public final class TaskFixtures {

    private TaskFixtures() {
    }

    public static ToolTask task(int seq, String input, String tool) {
        return new ToolTask(seq, input, tool);
    }

    public static void markRunning(ToolTask task) {
        task.markRunning();
    }

    public static void markSucceeded(ToolTask task) {
        task.markSucceeded();
    }

    public static void markFailed(ToolTask task, String reason) {
        task.markFailed(reason);
    }

    public static void markCanceled(ToolTask task) {
        task.markCanceled();
    }

    public static void markQueued(ToolTask task) {
        task.markQueued();
    }
}
