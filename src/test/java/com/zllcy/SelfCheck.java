package com.zllcy;

import com.zllcy.config.Config;
import com.zllcy.config.SettingsSchema;
import com.zllcy.process.CmdExecutorUtil;
import com.zllcy.process.ProgressParser;
import com.zllcy.task.TaskQueue;
import com.zllcy.task.TaskState;
import com.zllcy.task.ToolTask;
import com.zllcy.tool.AbstractCliTool;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolDescriptor;
import com.zllcy.tool.ToolRouter;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;

/**
 * 自检。不引测试框架（项目一贯的零依赖），直接 {@code java com.zllcy.SelfCheck} 跑。
 * 重点盖三样不易察觉的回归：进度解析正则、杀进程树的真实效果、队列的取消语义。
 * 全程用本地假工具，不碰网络，不写任何文件。
 *
 * @author zllcy
 */
public final class SelfCheck {

    private static int passed;
    private static int failed;

    private SelfCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkProgressParser();
        checkKillTree();
        checkCancelQueuedTask();
        checkCancelRunningTask();
        checkFailureReported();
        checkProgressReachesTask();
        checkRetryFailedTask();
        checkRetryCanceledTask();
        checkRetryRefused();

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void checkProgressParser() {
        System.out.println("[进度解析]");
        // 真实下载输出的样本
        near("45.3%", ProgressParser.YTDLP.parse(
                "[download]  45.3% of    5.16MiB at  746.36KiB/s ETA 00:07"), 0.453);
        near("100%", ProgressParser.YTDLP.parse(
                "[download] 100% of    5.16MiB in 00:00:03 at 1.56MiB/s"), 1.0);
        near("0.1%", ProgressParser.YTDLP.parse(
                "[download]   0.1% of    5.16MiB at  746.36KiB/s ETA 00:07"), 0.001);

        // 这几条必须用 near 而不是 is：parse 返回 double，装箱成 Double，
        // 而 Double(-1.0).equals(Integer(-1)) 恒为 false，用 is 会假失败
        near("Destination 行不算进度", ProgressParser.YTDLP.parse(
                "[download] Destination: clip.f137.mp4"), -1);
        near("无关行不算进度", ProgressParser.YTDLP.parse("[Merger] Merging formats"), -1);
        near("畸形输入不抛异常", ProgressParser.YTDLP.parse("[download] 1.2.3% of x"), -1);
        near("tdl 不解析进度", ProgressParser.NONE.parse("[download] 50%"), -1);
    }

    /**
     * 杀进程树。只杀父进程的话孙进程会一直占着管道写端，readLine() 读不到 EOF，任务永远不结束；
     * 所以要带对照组，证明「不做」确实会坏。
     */
    private static void checkKillTree() throws Exception {
        System.out.println("[杀进程树]");

        // 对照组：只 destroyForcibly 父进程
        Process control = spawnWithGrandchild("8");
        BufferedReader controlReader = reader(control);
        Thread.sleep(1000);
        control.destroyForcibly();
        // 必须在 drain 之前查：drain 之所以能返回，正是因为孙进程已经死了，那之后查必然是 false
        ok("对照：孙进程在父进程被杀后仍然活着", control.toHandle().descendants()
                .anyMatch(ProcessHandle::isAlive));
        long elapsed = drain(controlReader);
        ok("对照：只杀父进程时读循环被孙进程挂住（实测 " + elapsed + "ms）", elapsed > 2000);

        // 实验组：killTree
        Process killed = spawnWithGrandchild("8");
        BufferedReader killedReader = reader(killed);
        Thread.sleep(1000);
        CmdExecutorUtil.killTree(killed);
        elapsed = drain(killedReader);
        ok("killTree 后读循环立刻结束（实测 " + elapsed + "ms）", elapsed < 1000);
        ok("killTree 后没有后代存活", killed.toHandle().descendants()
                .noneMatch(ProcessHandle::isAlive));
    }

    private static void checkCancelQueuedTask() throws Exception {
        System.out.println("[取消排队中的任务]");
        TaskQueue queue = newQueue("cmd", "/c", "exit", "0");
        ToolTask first = queue.add("https://example.com/1");
        ToolTask second = queue.add("https://example.com/2");
        ToolTask third = queue.add("https://example.com/3");

        ok("取消排队中的任务被接受", queue.cancel(second));
        queue.start();
        awaitIdle(queue);

        is("第 1 个正常完成", first.state(), TaskState.SUCCEEDED);
        is("第 2 个被取消且没被执行", second.state(), TaskState.CANCELED);
        is("第 3 个不受影响", third.state(), TaskState.SUCCEEDED);
    }

    /**
     * 取消正在跑的任务。关键断言：状态是「已取消」而不是「失败」（被强杀的进程退出码是垃圾值），
     * 且必须在几秒内结束（只杀父进程的话孙进程会把 readLine 挂住）。
     */
    private static void checkCancelRunningTask() throws Exception {
        System.out.println("[取消正在跑的任务]");
        TaskQueue queue = newQueue("cmd", "/c",
                "start /b ping -n 20 127.0.0.1 & ping -n 20 127.0.0.1");
        ToolTask task = queue.add("https://example.com/slow");

        queue.start();
        awaitState(task, TaskState.RUNNING, 5000);

        long start = System.currentTimeMillis();
        ok("取消正在跑的任务被接受", queue.cancel(task));
        awaitState(task, TaskState.CANCELED, 15000);
        long elapsed = System.currentTimeMillis() - start;

        is("取消后状态是已取消而不是失败", task.state(), TaskState.CANCELED);
        ok("取消后很快结束，没被孙进程挂住（实测 " + elapsed + "ms）", elapsed < 5000);
    }

    private static void checkFailureReported() throws Exception {
        System.out.println("[失败有原因]");
        TaskQueue queue = newQueue("cmd", "/c", "exit", "3");
        ToolTask task = queue.add("https://example.com/bad");

        queue.start();
        awaitIdle(queue);

        is("非零退出码判为失败", task.state(), TaskState.FAILED);
        ok("失败信息带上退出码：" + task.message(), task.message().contains("退出码 3"));
    }

    /** 进度要真的传到任务上：AbstractCliTool 那层包装漏转发的话，正则再对界面上也不动 */
    private static void checkProgressReachesTask() throws Exception {
        System.out.println("[进度转发到任务]");
        TaskQueue queue = newQueue(new FakeTool("fake", ProgressParser.YTDLP, "cmd", "/c",
                "echo [download]  45.3% of    5.16MiB at  746.36KiB/s ETA 00:07"));
        ToolTask task = queue.add("https://example.com/p");

        queue.start();
        awaitIdle(queue);

        near("输出里的百分比传到了任务上", task.progress(), 0.453);
        is("有进度的任务仍然是成功", task.state(), TaskState.SUCCEEDED);

        // 反方向：没有进度输出的工具（tdl）不能把进度改成 0——0 和「不知道」必须分得开，
        // 否则界面会把排队中的任务画成跑马灯
        TaskQueue quiet = newQueue(new FakeTool("quiet", ProgressParser.NONE, "cmd", "/c", "exit", "0"));
        ToolTask quietTask = quiet.add("https://t.me/x");
        quiet.start();
        awaitIdle(quiet);
        near("解析不出进度时保持 -1 不被改写成 0", quietTask.progress(), -1);
    }

    /** 失败 → 重试 → 成功。顺带钉住进度被清回未知、日志里带出了上一轮的失败原因 */
    private static void checkRetryFailedTask() throws Exception {
        System.out.println("[失败后重试]");
        ScriptedTool tool = new ScriptedTool(
                new String[]{"/c",
                        "echo [download]  45.3% of    5.16MiB at  746.36KiB/s ETA 00:07 & exit 3"},
                new String[]{"/c", "exit 0"});
        RecordingSink sink = new RecordingSink();
        TaskQueue queue = newQueue(tool, sink);
        ToolTask task = queue.add("https://example.com/flaky");

        queue.start();
        awaitFinished(task, 20000);
        is("第一轮失败", task.state(), TaskState.FAILED);
        near("前提：失败前收到过进度", task.progress(), 0.453);

        ok("重试被接受", queue.retry(task));
        awaitFinished(task, 20000);
        is("第二轮成功", task.state(), TaskState.SUCCEEDED);
        is("工具被调用了两次", tool.calls(), 2);
        near("重试把上一轮的进度清回未知", task.progress(), -1);
        ok("日志里带出了上一轮的失败原因" + sink.lines(), sink.lines().stream()
                .anyMatch(line -> line.contains("重新排队") && line.contains("退出码 3")));
    }

    /**
     * 跑着被取消 → 重试 → 跑完。钉的是「取消标记被清干净」：不清的话第二轮收尾会立刻又判成已取消，
     * 而它还是上一轮那一刀的直接依据。
     */
    private static void checkRetryCanceledTask() throws Exception {
        System.out.println("[取消后重试]");
        ScriptedTool tool = new ScriptedTool(
                new String[]{"/c", "start /b ping -n 20 127.0.0.1 & ping -n 20 127.0.0.1"},
                new String[]{"/c", "exit 0"});
        TaskQueue queue = newQueue(tool);
        ToolTask task = queue.add("https://example.com/slow-retry");

        queue.start();
        awaitState(task, TaskState.RUNNING, 5000);
        ok("取消正在跑的任务被接受", queue.cancel(task));
        awaitFinished(task, 15000);
        is("第一轮是已取消", task.state(), TaskState.CANCELED);
        ok("前提：取消标记还在", task.isCancelRequested());

        ok("取消过的任务照样能重试", queue.retry(task));
        ok("重试当场把取消标记清掉了", !task.isCancelRequested());
        awaitFinished(task, 20000);
        is("第二轮跑到成功，没被上一轮的取消带走", task.state(), TaskState.SUCCEEDED);
        is("工具被调用了两次", tool.calls(), 2);
    }

    /** 不该重试的两种情况。两条断言都兼作「拒绝时不能偷偷入队」的证明——入了队计数就会多 */
    private static void checkRetryRefused() throws Exception {
        System.out.println("[拒绝重试]");
        ScriptedTool tool = new ScriptedTool(new String[]{"/c", "exit 0"});
        TaskQueue queue = newQueue(tool);

        ToolTask queued = queue.add("https://example.com/queued");
        ok("排队中的任务拒绝重试", !queue.retry(queued));
        is("状态没被动过", queued.state(), TaskState.QUEUED);
        is("队列里还是只有一个任务", queue.cancelAll(), 1);

        ToolTask done = queue.add("https://example.com/done");
        queue.start();
        awaitFinished(done, 20000);
        is("前提：这条已经完成", done.state(), TaskState.SUCCEEDED);

        ok("已完成的任务拒绝重试", !queue.retry(done));
        awaitIdle(queue);
        is("拒绝之后没有偷偷再跑一遍", tool.calls(), 1);
    }

    /** 把 executable 和参数固定死，输入参数忽略 */
    private static class FakeTool extends AbstractCliTool {

        private final List<String> command;
        private final ProgressParser parser;

        FakeTool(String name, ProgressParser parser, String... command) {
            super(ToolDescriptor.of("fake-" + name, name, "自检假工具", 0), null);
            this.parser = parser;
            this.command = Arrays.asList(command);
        }

        @Override
        public boolean supports(String input) {
            return true;
        }

        @Override
        protected ProgressParser progressParser() {
            return parser;
        }

        @Override
        protected Path executable() {
            return Paths.get(command.get(0));
        }

        @Override
        protected String executableKey() {
            return "fake.path";
        }

        @Override
        protected Charset charset() {
            return StandardCharsets.UTF_8;
        }

        @Override
        protected List<String> buildArgs(String input, Consumer<String> warn) {
            return command.subList(1, command.size());
        }
    }

    /**
     * 第 N 次调用跑第 N 组命令，超出范围重复最后一组。计数器必须加在 {@link #buildArgs} 里而不是
     * {@link #executable}：execute() 开头先调 executable()，只有 buildArgs 是每次执行各调一次的。
     */
    private static final class ScriptedTool extends FakeTool {

        private final List<List<String>> runs;
        private volatile int calls;

        ScriptedTool(String[]... runs) {
            super("scripted", ProgressParser.YTDLP, "cmd");
            this.runs = new ArrayList<>();
            for (String[] run : runs) {
                this.runs.add(Arrays.asList(run));
            }
        }

        int calls() {
            return calls;
        }

        @Override
        protected List<String> buildArgs(String input, Consumer<String> warn) {
            List<String> run = runs.get(Math.min(calls, runs.size() - 1));
            calls++;
            return run;
        }
    }

    /** 把日志行收起来供断言用。worker 线程写、主线程读，读的时候拷一份出来 */
    private static final class RecordingSink implements TaskQueue.Sink {

        private final List<String> lines = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void log(String line) {
            lines.add(line);
            System.out.println("    | " + line);
        }

        @Override
        public void rowChanged() {
            // 自检里不需要刷新界面
        }

        List<String> lines() {
            synchronized (lines) {
                return new ArrayList<>(lines);
            }
        }
    }

    private static Config testConfig() {
        return new Config(new Properties(), SettingsSchema.of(List.of()));
    }

    private static TaskQueue newQueue(String... command) {
        return newQueue(new FakeTool("fake", ProgressParser.NONE, command));
    }

    private static TaskQueue newQueue(Tool tool) {
        return newQueue(tool, new TaskQueue.Sink() {
            @Override
            public void log(String line) {
                System.out.println("    | " + line);
            }

            @Override
            public void rowChanged() {
                // 自检里不需要刷新界面
            }
        });
    }

    private static TaskQueue newQueue(Tool tool, TaskQueue.Sink sink) {
        return new TaskQueue(new ToolRouter(List.of(tool)), testConfig(), sink);
    }

    /** 父进程活着，同时挂着一个孙进程——模拟 yt-dlp 带着 ffmpeg */
    private static Process spawnWithGrandchild(String pingCount) throws Exception {
        return new ProcessBuilder("cmd", "/c",
                "start /b ping -n " + pingCount + " 127.0.0.1"
                        + " & ping -n " + pingCount + " 127.0.0.1")
                .redirectErrorStream(true)
                .start();
    }

    private static BufferedReader reader(Process process) {
        return new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    }

    /** 把流读到 EOF，返回阻塞了多久 */
    private static long drain(BufferedReader reader) throws Exception {
        long start = System.currentTimeMillis();
        while (reader.readLine() != null) {
            // 读干净就行
        }
        return System.currentTimeMillis() - start;
    }

    private static void awaitIdle(TaskQueue queue) throws Exception {
        long deadline = System.currentTimeMillis() + 20000;
        while (queue.isBusy() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
    }

    private static void awaitState(ToolTask task, TaskState expected, long timeoutMs)
            throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (task.state() != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
    }

    /**
     * 等任务走到终态。不能用 {@link #awaitIdle} 代替：isBusy() 在 worker take 之后、running=task
     * 之前有一瞬间是 false，会提前返回，断言就变成莫名其妙的「期望 FAILED 实际 RUNNING」
     */
    private static void awaitFinished(ToolTask task, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!task.isFinished() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        if (!task.isFinished()) {
            ok("任务在 " + timeoutMs + "ms 内跑完（超时了，还停在 " + task.state() + "）", false);
        }
    }

    private static void ok(String what, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + what);
        } else {
            failed++;
            System.out.println("  FAIL  " + what);
        }
    }

    private static void is(String what, Object actual, Object expected) {
        ok(what + "（期望 " + expected + "，实际 " + actual + "）", expected.equals(actual));
    }

    private static void near(String what, double actual, double expected) {
        ok(what + "（期望 " + expected + "，实际 " + actual + "）",
                Math.abs(actual - expected) < 0.001);
    }
}
