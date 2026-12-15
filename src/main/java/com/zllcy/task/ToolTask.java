package com.zllcy.task;

/**
 * 队列里的一条任务。可变字段都用 volatile：worker 线程写，界面线程读。
 * <p>
 * 不可覆写 {@code equals}：{@link TaskQueue} 用 {@code Queue.remove(Object)} 取消排队中的任务，
 * 依赖身份比较。
 *
 * @author zllcy
 */
public final class ToolTask {

    private final int seq;
    private final String input;
    private final String tool;

    private volatile TaskState state = TaskState.QUEUED;

    /** 0.0 ~ 1.0；负数表示解析不出进度（如 tdl），界面显示不确定进度条 */
    private volatile double progress = -1;

    /** 失败原因等，显示在「说明」列 */
    private volatile String message = "";

    /** 是否点过取消。写：界面线程；读：worker 线程 */
    private volatile boolean cancelRequested;

    /** 当前子进程。写：worker 线程（onStarted）；读：界面线程（取消时杀进程） */
    private volatile Process process;

    ToolTask(int seq, String input, String tool) {
        this.seq = seq;
        this.input = input;
        this.tool = tool;
    }

    public int seq() {
        return seq;
    }

    /** 规整后的用户输入（如补全协议头的地址） */
    public String input() {
        return input;
    }

    public String tool() {
        return tool;
    }

    public TaskState state() {
        return state;
    }

    public double progress() {
        return progress;
    }

    public String message() {
        return message;
    }

    public boolean isFinished() {
        return state.isFinished();
    }

    /** 已请求取消，但进程未必退出；界面据此把「运行中」显示成「取消中…」 */
    public boolean isCancelRequested() {
        return cancelRequested;
    }

    public Process process() {
        return process;
    }

    public void requestCancel() {
        this.cancelRequested = true;
    }

    public void setProcess(Process process) {
        this.process = process;
    }

    public void setProgress(double progress) {
        this.progress = progress;
    }

    void markRunning() {
        this.state = TaskState.RUNNING;
    }

    void markSucceeded() {
        this.state = TaskState.SUCCEEDED;
        this.message = "";
    }

    void markFailed(String reason) {
        this.state = TaskState.FAILED;
        this.message = reason;
    }

    void markCanceled() {
        this.state = TaskState.CANCELED;
        this.message = "已取消";
    }

    /** 重试用：清掉上一次运行的残留，回到排队中。只有 TaskQueue 确认过状态后才能调用 */
    void markQueued() {
        this.state = TaskState.QUEUED;
        this.progress = -1;
        this.message = "";
        // 取消标记必须一起清，否则下一轮收尾又会判成「已取消」。
        // 安全：上一轮的 killTree 抓的是旧 Process 对象，碰不到这一轮起的进程
        this.cancelRequested = false;
    }
}
