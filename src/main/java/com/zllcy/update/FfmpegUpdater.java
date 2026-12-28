package com.zllcy.update;

import com.zllcy.config.AppPaths;
import com.zllcy.config.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * ffmpeg 更新：从 gyan.dev 的 release 构建更新安装目录里的 ffmpeg 相关文件。
 * <p>
 * 不引入 7z 解压依赖，选 essentials 的 zip 包；把包内 {@code bin/} 目录整体解压到
 * 目标目录（如用户目录 {@code ~/.zllcy-cli-hub/tools/ffmpeg}）。
 *
 * @author zllcy
 */
public final class FfmpegUpdater implements ToolUpdater {

    public static final String RELEASE_VERSION_URL =
            "https://www.gyan.dev/ffmpeg/builds/release-version";
    public static final String DOWNLOAD_URL =
            "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip";

    private static final List<String> REQUIRED = List.of("ffmpeg.exe", "ffprobe.exe");

    private final Path dir;

    /** @param dir ffmpeg 安装目录（相对路径按用户数据目录 ~/.zllcy-cli-hub 解析） */
    public FfmpegUpdater(Path dir) {
        this.dir = Objects.requireNonNull(dir, "dir");
    }

    /** 实际安装目录：相对路径在每次使用时按当前用户数据目录解析 */
    private Path dirPath() {
        return AppPaths.resolveHome(dir);
    }

    @Override
    public String id() {
        return "ffmpeg";
    }

    @Override
    public String name() {
        return "ffmpeg";
    }

    @Override
    public UpdateStatus check(Config config, UpdateEnvironment env) throws Exception {
        Path resolvedDir = dirPath();
        Path ffmpeg = resolvedDir.resolve("ffmpeg.exe");
        Path ffprobe = resolvedDir.resolve("ffprobe.exe");
        boolean missing = Files.notExists(ffmpeg);
        boolean complete = !missing && !Files.notExists(ffprobe);
        if ((!missing && !Files.isRegularFile(ffmpeg)) || (complete && !Files.isRegularFile(ffprobe))) {
            throw new IOException("无法访问 ffmpeg 安装文件，请检查目录权限：" + resolvedDir);
        }
        String currentVersion = missing ? "" : readInstalledVersion(ffmpeg, env, complete);

        String rawLatest = env.transport().getText(RELEASE_VERSION_URL, config);
        String latest = latestFromText(rawLatest);
        if (latest.isEmpty()) {
            throw new IOException("ffmpeg 版本接口没有返回版本号");
        }
        if (!complete || VersionCompare.isNewer(currentVersion, latest)) {
            String message = !complete ? "ffmpeg.exe 或 ffprobe.exe 不完整，将重新下载" : "";
            return UpdateStatus.available(id(), name(), currentVersion, latest,
                    DOWNLOAD_URL, message);
        }
        return UpdateStatus.upToDate(id(), name(), currentVersion, latest);
    }

    @Override
    public void install(UpdateStatus status, Config config, UpdateEnvironment env, Consumer<String> log)
            throws Exception {
        if (status == null || !status.updateAvailable()) {
            throw new IOException("ffmpeg 没有可用的更新");
        }
        Path resolvedDir = dirPath();
        Path tempDir = Files.createTempDirectory("zllcy-cli-hub-update-");
        try {
            Path zip = tempDir.resolve("ffmpeg-release-essentials.zip");
            UpdateFiles.download(env.transport(), DOWNLOAD_URL, config, zip, name(), log);
            String prefix = UpdateFiles.findDirectoryPrefix(zip, REQUIRED);
            log.accept("[更新] 正在解压 ffmpeg 到 " + resolvedDir);
            try {
                UpdateFiles.extractDirectory(zip, resolvedDir, prefix);
            } catch (IOException e) {
                throw new IOException("无法解压到 " + resolvedDir + "：" + e.getMessage()
                        + "（若 ffmpeg 正在运行，请先结束相关任务后重试）", e);
            }
            if (!Files.isRegularFile(resolvedDir.resolve("ffmpeg.exe"))
                    || !Files.isRegularFile(resolvedDir.resolve("ffprobe.exe"))) {
                throw new IOException("解压完成，但 " + resolvedDir + " 里缺少 ffmpeg.exe 或 ffprobe.exe");
            }
            log.accept("[更新] ffmpeg 已更新到 " + status.latestVersion());
        } finally {
            UpdateFiles.deleteTree(tempDir);
        }
    }

    private String readInstalledVersion(Path ffmpeg, UpdateEnvironment env, boolean complete)
            throws IOException, InterruptedException {
        for (int attempt = 0; ; attempt++) {
            try {
                List<String> lines = env.versions().run(ffmpeg, List.of("-nostdin", "-version"));
                String parsed = VersionParsers.firstMatch(lines, "ffmpeg version\\s+([^\\s-]+)", 1);
                if (parsed == null) throw new IOException("未识别版本输出");
                return VersionCompare.normalize(parsed);
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                if (!complete) return "版本未知";
                if (attempt > 0) {
                    throw new IOException("已找到 ffmpeg，重试后仍无法读取版本：" + e.getMessage(), e);
                }
                Thread.sleep(300);
            }
        }
    }

    static String latestFromText(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String first = trimmed.split("\\s+")[0];
        return VersionCompare.normalize(first);
    }
}
