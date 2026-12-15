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
import java.util.concurrent.TimeUnit;

/**
 * 真正启动本地可执行文件读取版本输出。只用于版本查询命令，超时 6 秒。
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
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                CmdExecutorUtil.killTree(process);
                throw new IOException("读取版本超时: " + executable.getFileName());
            }
            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null && lines.size() < MAX_LINES) {
                    lines.add(line);
                }
            }
            if (process.exitValue() != 0) {
                throw new IOException("读取版本失败（退出码 " + process.exitValue() + "）"
                        + (lines.isEmpty() ? "" : "：" + lines.get(0)));
            }
            return lines;
        } finally {
            if (process.isAlive()) {
                CmdExecutorUtil.killTree(process);
            }
        }
    }
}
