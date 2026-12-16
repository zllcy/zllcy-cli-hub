package com.zllcy.update;

import com.zllcy.config.AppPaths;
import com.zllcy.config.Config;
import com.zllcy.config.ManagedFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 GitHub Releases 最新版本更新一个受管工具。
 * <p>
 * 单文件资产（如 yt-dlp.exe）下载后直接原子替换；zip 资产（如 tdl、deno）整包解压到
 * 目标可执行文件所在目录（如用户目录 {@code ~/.zllcy-cli-hub/tools/tdl/}、{@code tools/deno/}），
 * 不单独挑文件。每个工具一个独立目录，压缩包里的附带文件也留在该工具目录内。
 *
 * @author zllcy
 */
public final class GitHubReleaseUpdater implements ToolUpdater {

    /** 从本地版本命令输出中解析版本号 */
    @FunctionalInterface
    public interface VersionParser {
        String parse(List<String> outputLines);
    }

    private static final Pattern TAG_PATTERN =
            Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern URL_PATTERN =
            Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"");

    private final String id;
    private final String name;
    private final Path target;
    private final String repo;
    private final String assetName;
    private final List<String> versionArgs;
    private final VersionParser parser;

    /**
     * @param id          更新器 id
     * @param name        显示名
     * @param target      工具可执行文件的安装路径（相对路径按用户数据目录 ~/.zllcy-cli-hub 解析）
     * @param repo        GitHub 仓库 owner/repo
     * @param assetName   最新 release 里对应的资产文件名（.exe 或 .zip）
     * @param versionArgs 读取本地版本的参数（如 --version / version）
     * @param parser      从版本命令输出中解析版本号
     */
    public GitHubReleaseUpdater(String id, String name, Path target,
                                String repo, String assetName, List<String> versionArgs,
                                VersionParser parser) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.target = Objects.requireNonNull(target, "target");
        this.repo = Objects.requireNonNull(repo, "repo");
        this.assetName = Objects.requireNonNull(assetName, "assetName");
        this.versionArgs = List.copyOf(Objects.requireNonNull(versionArgs, "versionArgs"));
        this.parser = Objects.requireNonNull(parser, "parser");
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String name() {
        return name;
    }

    String releaseApiUrl() {
        return "https://api.github.com/repos/" + repo + "/releases/latest";
    }

    /** 实际安装位置：相对路径在每次使用时按当前用户数据目录解析 */
    private Path targetPath() {
        return AppPaths.resolveHome(target);
    }

    @Override
    public UpdateStatus check(Config config, UpdateEnvironment env) throws Exception {
        String current = readInstalledVersion(targetPath(), env);
        String json = env.transport().getText(releaseApiUrl(), config);
        String tag = extractTag(json);
        if (tag == null || tag.isBlank()) {
            throw new IOException("最新发布信息里缺少 tag_name");
        }
        String latest = VersionCompare.normalize(tag);
        String url = extractAssetUrl(json, assetName);
        if (url == null || url.isBlank()) {
            throw new IOException("最新版本 " + tag + " 没有找到资产 " + assetName);
        }
        String currentVersion = current == null ? "" : current;
        if (currentVersion.isEmpty() || VersionCompare.isNewer(currentVersion, latest)) {
            return UpdateStatus.available(id, name, currentVersion, latest, url,
                    currentVersion.isEmpty() ? "本地未检测到已安装版本，将下载最新版本" : "");
        }
        return UpdateStatus.upToDate(id, name, currentVersion, latest);
    }

    @Override
    public void install(UpdateStatus status, Config config, UpdateEnvironment env, Consumer<String> log)
            throws Exception {
        if (status == null || !status.updateAvailable()) {
            throw new IOException(name + " 没有可用的更新");
        }
        if (status.downloadUrl().isBlank()) {
            throw new IOException(name + " 更新缺少下载地址");
        }
        Path resolvedTarget = targetPath();
        Path tempDir = Files.createTempDirectory("zllcy-cli-hub-update-");
        try {
            Path downloaded = tempDir.resolve(safeFileName(assetName));
            UpdateFiles.download(env.transport(), status.downloadUrl(), config, downloaded, name, log);
            if (assetName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                Path destination = resolvedTarget.getParent();
                if (destination == null) {
                    throw new IOException("目标路径没有上级目录，无法解压：" + resolvedTarget);
                }
                log.accept("[更新] 正在解压 " + name + " 到 " + destination);
                try {
                    UpdateFiles.extractAll(downloaded, destination);
                } catch (IOException e) {
                    throw new IOException("无法解压到 " + destination + "：" + e.getMessage()
                            + "（若 " + name + " 正在运行，请先结束相关任务后重试）", e);
                }
                if (!Files.isRegularFile(resolvedTarget)) {
                    throw new IOException("压缩包已解压到 " + destination + "，但没有找到 "
                            + resolvedTarget.getFileName());
                }
            } else {
                installFile(downloaded, resolvedTarget, log);
            }
            log.accept("[更新] " + name + " 已更新到 " + status.latestVersion());
        } finally {
            UpdateFiles.deleteTree(tempDir);
        }
    }

    private void installFile(Path source, Path target, Consumer<String> log) throws IOException {
        log.accept("[更新] 正在安装 " + name + " 到 " + target);
        try {
            ManagedFiles.install(source, target);
        } catch (IOException e) {
            throw new IOException("无法替换 " + target + "：" + e.getMessage()
                    + "（若 " + name + " 正在运行，请先结束相关任务后重试）", e);
        }
    }

    private String readInstalledVersion(Path target, UpdateEnvironment env) {
        if (!Files.isRegularFile(target)) {
            return null;
        }
        try {
            List<String> lines = env.versions().run(target, versionArgs);
            String parsed = parser.parse(lines);
            if (parsed == null || parsed.isBlank()) {
                return null;
            }
            return VersionCompare.normalize(parsed);
        } catch (Exception e) {
            // 文件损坏、被杀软拦截或执行不起来时按「未检测到版本」处理，让用户能直接重下覆盖
            return null;
        }
    }

    static String extractTag(String json) {
        Matcher matcher = TAG_PATTERN.matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * 在 release JSON 的 assets 数组里按 name 找到对应资产的 browser_download_url。
     * <p>
     * 不引入 JSON 库：拿着 name 的位置，只看下一个 name 之前的那一段里的 URL，避免串到别的资产。
     */
    static String extractAssetUrl(String json, String assetName) {
        Pattern namePattern = Pattern.compile("\"name\"\\s*:\\s*\"" + Pattern.quote(assetName) + "\"");
        Matcher nameMatcher = namePattern.matcher(json);
        if (!nameMatcher.find()) {
            return null;
        }
        int assetStart = nameMatcher.start();
        Matcher anyName = Pattern.compile("\"name\"\\s*:\\s*\"").matcher(json);
        int nextName = -1;
        if (anyName.find(assetStart + 1)) {
            nextName = anyName.start();
        }
        String chunk = nextName > 0 ? json.substring(assetStart, nextName) : json.substring(assetStart);
        Matcher urlMatcher = URL_PATTERN.matcher(chunk);
        if (!urlMatcher.find()) {
            return null;
        }
        return urlMatcher.group(1).replace("\\/", "/");
    }

    private static String safeFileName(String raw) {
        String cleaned = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "download.bin" : cleaned;
    }
}
