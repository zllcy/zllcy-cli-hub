package com.zllcy.task;

import com.zllcy.config.Config;
import com.zllcy.process.CmdExecutorUtil;
import com.zllcy.process.CommandListener;
import com.zllcy.process.CommandResult;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolContext;
import com.zllcy.tool.ToolRouter;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 工具任务队列：单线程串行消费，一次跑一个任务——并发会让带宽互抢、日志交错、取消语义复杂一个数量级。
 * <p>
 * 不依赖任何界面类型，可以脱离界面单独验证状态机；输入交给 {@link ToolRouter} 决定用哪个工具。
 *
 * @author zllcy
 */
public final class TaskQueue {

    /**
     * 队列往界面投事件的出口。日志和「表格需要刷新」必须走同一个出口，
     * 否则刷新会插到还没冲刷的日志前面，界面出现「表格已显示失败、日志还在滚进度」的错序。
     */
    public interface Sink {

        void log(String line);

        void rowChanged();
    }

    /**
     * 路由与配置必须成对替换：工具实例是拿某份配置建出来的，ToolContext 也要拿到同一份，
     * 否则会出现「工具按新配置、上下文按旧配置」的错位。整体换一个不可变引用即可原子切换。
     */
    private record Runtime(ToolRouter router, Config config) {
    }

    private volatile Runtime runtime;
    private final Sink sink;
    private final BlockingQueue<ToolTask> queue = new LinkedBlockingQueue<>();
    private final AtomicInteger counter = new AtomicInteger();

    /**
     * 杀进程树的单线程池：{@link CmdExecutorUtil#killTree} 要遍历整棵后代树逐个下手，不能占着
     * 界面线程做（调用点 {@link #cancel} 就在按钮监听器里）。daemon，关窗时没落完的一刀也不会吊住 JVM。
     */
    private final ExecutorService killer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "task-killer");
        thread.setDaemon(true);
        return thread;
    });

    private volatile Thread worker;
    private volatile ToolTask running;

    public TaskQueue(ToolRouter router, Config config, Sink sink) {
        this.runtime = new Runtime(Objects.requireNonNull(router, "router"),
                Objects.requireNonNull(config, "config"));
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    /**
     * 换一份路由和配置。正在跑的任务已拿到自己的工具，不受影响；排队中的任务轮到时用新配置。
     */
    public void setRouter(ToolRouter router, Config config) {
        this.runtime = new Runtime(Objects.requireNonNull(router, "router"),
                Objects.requireNonNull(config, "config"));
    }

    /**
     * 只入队，<b>不</b>启动 worker：何时开跑由调用方决定（界面在加完后立刻 start）。
     * 自检依赖这一点先把场景摆好再放行，否则每条断言都要和 worker 抢时序。
     */
    public ToolTask add(String rawInput) {
        Tool tool = runtime.router().route(rawInput);
        String input = tool == null ? rawInput.trim() : tool.normalizeInput(rawInput);
        String toolName = tool == null ? "未匹配" : tool.name();
        ToolTask task = new ToolTask(counter.incrementAndGet(), input, toolName);
        queue.add(task);
        sink.rowChanged();
        return task;
    }

    /** 启动消费线程。重复调用无效果 */
    public synchronized void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runLoop, "task-worker");
        // daemon：worker 没来得及退出也不会吊住 JVM；子进程由关窗流程和 shutdown hook 显式杀
        worker.setDaemon(true);
        worker.start();
    }

    /** 还有没跑完的任务（含排队中的） */
    public boolean isBusy() {
        return running != null || !queue.isEmpty();
    }

    /**
     * 取消一个任务。
     *
     * @return 是否接受；已结束的任务返回 false
     */
    public boolean cancel(ToolTask task) {
        TaskState state = task.state();

        if (state == TaskState.QUEUED) {
            // 先标状态再摘队列：worker 若正好在这两句之间 take 走它，
            // runLoop 的复查会看到状态已不是 QUEUED 而跳过
            task.markCanceled();
            queue.remove(task);
            sink.log("----- #" + task.seq() + " 已取消（还没开始）-----");
            sink.rowChanged();
            return true;
        }

        if (state == TaskState.RUNNING) {
            task.requestCancel();
            Process process = task.process();
            // process 为 null 说明进程还没起来（或已经结束）；没起来的情况由 onStarted
            // 复查 cancelRequested 补上这一刀，不会漏杀
            if (process != null) {
                // 用上面抓进局部变量的 process，不能改成在 lambda 里现读 task.process()：
                // 这一刀排在 killer 线程上稍后执行，届时任务可能已重试、task.process() 已是新进程
                killer.execute(() -> CmdExecutorUtil.killTree(process));
            }
            sink.rowChanged();
            return true;
        }

        return false;
    }

    /**
     * 把已结束的任务重新排到队尾，只有失败和已取消的能重试。
     * <p>
     * 和 {@link #cancel} 一样是「查了再改」，靠调用方（界面线程上的按钮监听器）单线程串行才成立。
     */
    public boolean retry(ToolTask task) {
        TaskState state = task.state();
        if (state != TaskState.FAILED && state != TaskState.CANCELED) {
            return false;
        }
        // 失败原因只在 markQueued 清掉 message 之前读得到
        String reason = task.message();
        // 先标状态再入队（同 cancel）：反过来 worker 会 take 到状态仍是 FAILED 的任务，
        // runLoop 的复查会 continue 丢掉它，那一行就永远停在「排队中」
        task.markQueued();
        // 日志也要赶在入队前投出：入队后 worker 可能立刻 take 并先打出「开始」，
        // 同一出口先进先出，晚投的这行会排到「开始」之后
        sink.log("----- #" + task.seq() + " 重新排队（上次：" + reason + "）-----");
        queue.add(task);
        sink.rowChanged();
        return true;
    }

    /** 取消所有未完成的任务，返回取消掉的个数 */
    public int cancelAll() {
        // 先摘干净再逐个取消：边遍历 queue 边 remove 会抛 ConcurrentModificationException
        List<ToolTask> queued = new ArrayList<>();
        queue.drainTo(queued);
        for (ToolTask task : queued) {
            task.markCanceled();
        }

        int count = queued.size();
        ToolTask current = running;
        if (current != null && cancel(current)) {
            count++;
        }
        sink.rowChanged();
        return count;
    }

    /**
     * 同步杀掉正在跑的进程。给关窗流程和 shutdown hook 用：那时 JVM 正在关闭，
     * 线程池可能已经没了，只能当场杀完。
     */
    public void killRunningNow() {
        ToolTask current = running;
        if (current == null) {
            return;
        }
        current.requestCancel();
        CmdExecutorUtil.killTree(current.process());
    }

    public void shutdownNow() {
        cancelAll();
        killRunningNow();
        Thread thread = worker;
        if (thread != null) {
            thread.interrupt();
        }
        killer.shutdownNow();
    }

    private void runLoop() {
        try {
            while (true) {
                ToolTask task = queue.take();
                // take 和 execute 之间用户可能点了取消，这里必须再查一次状态
                if (task.state() != TaskState.QUEUED) {
                    continue;
                }
                execute(task);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void execute(ToolTask task) {
        running = task;
        task.markRunning();
        sink.log("===== #" + task.seq() + " 开始（" + task.tool() + "）: " + task.input() + " =====");
        sink.rowChanged();

        CommandResult result;
        Runtime current = runtime;
        Tool tool = current.router().route(task.input());
        if (tool == null) {
            result = CommandResult.notLaunched("没有工具能处理这个输入");
        } else {
            try {
                ToolContext context = new ToolContext(current.config(), listenerFor(task));
                result = tool.execute(task.input(), context);
            } catch (RuntimeException e) {
                // 工具内部抛异常也不能让 worker 线程死掉，否则整个队列永远停摆
                result = CommandResult.notLaunched("内部错误: " + e);
            }
        }
        task.setProcess(null);

        // 终态在这里定，不看退出码：被强杀的进程退出码是垃圾值（Windows 上通常是 1），
        // 用它判断成败会把「已取消」显示成「失败」
        if (task.isCancelRequested()) {
            task.markCanceled();
            sink.log("----- #" + task.seq() + " 已取消 -----");
        } else if (result.ok()) {
            task.markSucceeded();
            sink.log("----- #" + task.seq() + " 完成 -----");
        } else {
            task.markFailed(result.describe() + " - " + result.reason());
            sink.log("----- #" + task.seq() + " 失败（" + result.describe() + "）- "
                    + result.reason() + " -----");
        }

        running = null;
        sink.rowChanged();
    }

    private CommandListener listenerFor(ToolTask task) {
        return new CommandListener() {

            @Override
            public void onOutput(String line) {
                sink.log(line);
            }

            @Override
            public void onProgress(double fraction) {
                task.setProgress(fraction);
                sink.rowChanged();
            }

            @Override
            public void onStarted(Process process) {
                task.setProcess(process);
                // 堵住「进程已起、界面线程还没拿到 Process 就点了取消」的窗口：
                // 那一刻 task.process() 仍是 null，cancel() 是空操作，这里补上
                if (task.isCancelRequested()) {
                    CmdExecutorUtil.killTree(process);
                }
            }
        };
    }
}
