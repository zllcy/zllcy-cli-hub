package com.zllcy.update;

import com.zllcy.process.CmdExecutorUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 启动版本查询命令，边运行边读取输出。
 *
 * @author zllcy
 */
public final class ProcessVersionProbe implements VersionProbe {

    private static final int TIMEOUT_SECONDS = 6;
    private static final int MAX_LINES = 40;

    @Override
    public List<String> run(Path executable, List<String> args) throws Exception {
        if (executable == null || !Files.isRegularFile(executable)) {
            throw new IOException("找不到可执行文件: " + executable);
        }
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.addAll(args);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        try {
            process.getOutputStream().close();
            FutureTask<List<String>> output = new FutureTask<>(() -> readOutput(process));
            Thread.startVirtualThread(output);
            int seconds = executable.getFileName().toString().equalsIgnoreCase("ffmpeg.exe") ? 20 : TIMEOUT_SECONDS;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) throw new TimeoutException();
            List<String> lines = output.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (process.exitValue() != 0) {
                throw new IOException("读取版本失败（退出码 " + process.exitValue() + "）"
                        + (lines.isEmpty() ? "" : "：" + lines.get(0)));
            }
            return lines;
        } catch (TimeoutException e) {
            throw new IOException("读取版本超时: " + executable.getFileName()
                    + (process.isAlive() ? "（进程未退出）" : "（输出流未关闭）"), e);
        } finally {
            if (process.isAlive()) {
                CmdExecutorUtil.killTree(process);
            }
        }
    }

    private static List<String> readOutput(Process process) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            // 只保留前 40 行，但必须读到 EOF，否则子进程可能因管道写满而无法退出。
            while ((line = reader.readLine()) != null) {
                if (lines.size() < MAX_LINES) lines.add(line);
            }
        }
        return lines;
    }
}
