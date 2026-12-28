package com.zllcy.update;

import com.zllcy.config.Config;
import com.zllcy.config.SettingSection;
import com.zllcy.config.SettingsSchema;
import com.zllcy.tool.ToolRegistry;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 工具自检更新的自检：全程用假网络和假版本探针，不访问外网、不碰真实 tools/。
 *
 * @author zllcy
 */
public final class UpdateCheck {

    private static final String TDL_API = "https://api.github.com/repos/iyear/tdl/releases/latest";
    private static final String TDL_URL =
            "https://github.com/iyear/tdl/releases/download/v0.20.4/tdl_Windows_64bit.zip";
    private static final String YTDLP_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest";
    private static final String YTDLP_URL =
            "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp.exe";
    private static final String DENO_API = "https://api.github.com/repos/denoland/deno/releases/latest";
    private static final String DENO_URL =
            "https://github.com/denoland/deno/releases/download/v2.9.9/deno-x86_64-pc-windows-msvc.zip";

    private static int passed;
    private static int failed;

    private UpdateCheck() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--probe-output")) {
            System.out.println("ffmpeg version 9.1");
            for (int i = 0; i < 4096; i++) System.out.println("x".repeat(256));
            if (System.in.read() != -1) System.exit(2);
            return;
        }
        Path java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        List<String> output = new ProcessVersionProbe().run(java, List.of("-cp",
                System.getProperty("java.class.path"), UpdateCheck.class.getName(), "--probe-output"));
        ok("版本进程大量输出并等待输入结束时仍能完成", output.size() == 40
                && output.getFirst().equals("ffmpeg version 9.1"));
        checkVersionCompare();
        checkVersionParsers();
        checkReleaseJsonExtraction();
        checkProxyParsing();
        checkRegistryUpdaters();
        checkRelativeTargets();
        checkZipExtraction();
        checkEndToEndUpdate();
        checkFailureIsolation();
        checkManagerGuards();

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void checkVersionCompare() {
        System.out.println("[版本号比较]");
        ok("2026.08.19 比 2026.12.12 旧", VersionCompare.isNewer("2026.08.19", "2026.12.12"));
        ok("版本相同不算更新", !VersionCompare.isNewer("2026.12.12", "2026.12.12"));
        ok("v 前缀不影响比较", VersionCompare.isNewer("v0.18.5", "0.20.4"));
        ok("多段数字按数值而不是字符串比较", VersionCompare.isNewer("0.9.9", "0.10.0"));
        ok("少一段按 0 补齐", VersionCompare.compare("1.2", "1.2.0") == 0);
        ok("本地未安装（空版本）视为可更新", VersionCompare.isNewer("", "1.0"));
        ok("最新版本为空不算可更新", !VersionCompare.isNewer("1.0", ""));
        ok("预发布后缀不参与比较", !VersionCompare.isNewer("1.2.3-beta", "1.2.3"));
        ok("normalize 去掉空白与 v", "1.2.3".equals(VersionCompare.normalize(" v1.2.3 ")));
        ok("normalize 允许 null", "".equals(VersionCompare.normalize(null)));
    }

    private static void checkVersionParsers() {
        System.out.println("[版本输出解析]");
        is("yt-dlp 取第一条非空行",
                VersionParsers.firstLine(List.of("", " 2026.12.12 ", "extra")), "2026.12.12");
        is("tdl 取 Version: 后面的值",
                VersionParsers.afterPrefix(List.of("Build: x", "Version: 0.18.5", "Commit: abc"),
                        "Version:"), "0.18.5");
        is("deno 用正则取版本",
                VersionParsers.firstMatch(
                        List.of("deno 2.9.7 (stable, release, x86_64-pc-windows-msvc)"),
                        "deno\\s+(\\S+)", 1), "2.9.7");
        is("ffmpeg 版本文本接口只取第一段",
                FfmpegUpdater.latestFromText(" 9.1 \nnext"), "9.1");
        is("ffmpeg 版本文本为空返回空串", FfmpegUpdater.latestFromText("  \n"), "");
    }

    private static void checkReleaseJsonExtraction() {
        System.out.println("[GitHub release JSON 提取]");
        String json = "{\"tag_name\":\"v0.20.4\",\"name\":\"Release v0.20.4\",\"assets\":["
                + "{\"name\":\"tdl_Linux_64bit.zip\",\"browser_download_url\":\"https://example.com/linux.zip\"},"
                + "{\"name\":\"tdl_Windows_64bit.zip\",\"uploader\":{\"login\":\"bot\",\"id\":1},"
                + "\"browser_download_url\":\"https://github.com/iyear/tdl/releases/download/v0.20.4/tdl_Windows_64bit.zip\"},"
                + "{\"name\":\"tdl_checksums.txt\",\"browser_download_url\":\"https://example.com/checksums.txt\"}"
                + "]}";
        is("提取 tag_name", GitHubReleaseUpdater.extractTag(json), "v0.20.4");
        is("按资产名精确提取下载地址（不会串到相邻资产）",
                GitHubReleaseUpdater.extractAssetUrl(json, "tdl_Windows_64bit.zip"), TDL_URL);
        is("最后一个资产也能提取",
                GitHubReleaseUpdater.extractAssetUrl(json, "tdl_checksums.txt"),
                "https://example.com/checksums.txt");
        ok("不存在的资产返回 null",
                GitHubReleaseUpdater.extractAssetUrl(json, "missing.zip") == null);
        ok("缺少 tag_name 返回 null", GitHubReleaseUpdater.extractTag("{}") == null);
    }

    private static void checkProxyParsing() {
        System.out.println("[代理配置解析]");
        ok("留空走直连", HttpUpdateTransport.proxyFor(proxyConfig("")) == Proxy.NO_PROXY);
        Proxy socks = HttpUpdateTransport.proxyFor(proxyConfig("socks5://localhost:7897"));
        ok("socks5 解析为 SOCKS 代理",
                socks.type() == Proxy.Type.SOCKS
                        && ((InetSocketAddress) socks.address()).getPort() == 7897);
        Proxy http = HttpUpdateTransport.proxyFor(proxyConfig("http://127.0.0.1:8080"));
        ok("http 解析为 HTTP 代理",
                http.type() == Proxy.Type.HTTP
                        && ((InetSocketAddress) http.address()).getPort() == 8080);
        Proxy defaultPort = HttpUpdateTransport.proxyFor(proxyConfig("socks://127.0.0.1"));
        ok("socks 没写端口时默认 1080",
                defaultPort.type() == Proxy.Type.SOCKS
                        && ((InetSocketAddress) defaultPort.address()).getPort() == 1080);
        ok("解析不了的地址退回直连而不是抛异常",
                HttpUpdateTransport.proxyFor(proxyConfig("not a valid url")) == Proxy.NO_PROXY);
    }

    private static void checkRegistryUpdaters() {
        System.out.println("[工具声明的更新器]");
        ToolRegistry registry = ToolRegistry.load();
        List<ToolUpdater> updaters = registry.updaters();
        is("内置 provider 共声明四个更新器（tdl / yt-dlp / deno / ffmpeg）",
                updaters.stream().map(ToolUpdater::id).toList(),
                List.of("tdl", "yt-dlp", "deno", "ffmpeg"));
        is("更新器显示名称正确",
                updaters.stream().map(ToolUpdater::name).toList(),
                List.of("tdl", "yt-dlp", "deno", "ffmpeg"));
        ToolRegistry custom = ToolRegistry.of(new com.zllcy.tool.ToolProvider() {
            @Override
            public List<SettingSection> settings() {
                return List.of();
            }

            @Override
            public List<com.zllcy.tool.Tool> create(Config config) {
                return List.of();
            }
        });
        ok("没有声明更新器的 provider 默认返回空列表", custom.updaters().isEmpty());
    }

    private static void checkRelativeTargets() throws Exception {
        System.out.println("[更新目标按用户目录解析]");
        Path root = Files.createTempDirectory("zllcy-cli-hub-update-home");
        String previous = System.getProperty("zllcy.home");
        try {
            System.setProperty("zllcy.home", root.toString());
            Config config = config(new LinkedHashMap<>());
            FakeTransport transport = new FakeTransport();
            transport.texts.put(TDL_API, releaseJson("v0.20.4", "tdl_Linux_64bit.zip",
                    "https://example.com/tdl-linux.zip", "tdl_Windows_64bit.zip", TDL_URL));
            transport.downloads.put(TDL_URL, zip(Map.of(
                    "tdl.exe", "Version: 0.20.4\n".getBytes(StandardCharsets.UTF_8))));
            UpdateEnvironment env = new UpdateEnvironment(transport, new FileContentProbe());

            GitHubReleaseUpdater tdl = new GitHubReleaseUpdater("tdl", "tdl",
                    Paths.get("tools", "tdl", "tdl.exe"),
                    "iyear/tdl", "tdl_Windows_64bit.zip", List.of("version"),
                    lines -> VersionParsers.afterPrefix(lines, "Version:"));
            tdl.install(tdl.check(config, env), config, env, line -> {
            });
            Path expectedTdl = root.resolve("tools").resolve("tdl").resolve("tdl.exe");
            ok("GitHub 更新器的相对目标落到用户目录 tools/ 下",
                    Files.isRegularFile(expectedTdl)
                            && Files.readString(expectedTdl).startsWith("Version: 0.20.4"));

            transport.texts.put(FfmpegUpdater.RELEASE_VERSION_URL, "9.1\n");
            transport.downloads.put(FfmpegUpdater.DOWNLOAD_URL, zip(Map.of(
                    "ffmpeg-9.1-essentials_build/bin/ffmpeg.exe",
                    "ffmpeg version 9.1\n".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.1-essentials_build/bin/ffprobe.exe",
                    "ffprobe version 9.1\n".getBytes(StandardCharsets.UTF_8))));
            FfmpegUpdater ffmpeg = new FfmpegUpdater(Paths.get("tools", "ffmpeg"));
            ffmpeg.install(ffmpeg.check(config, env), config, env, line -> {
            });
            Path expectedFfmpeg = root.resolve("tools").resolve("ffmpeg").resolve("ffmpeg.exe");
            ok("ffmpeg 更新器的相对目标落到用户目录 tools/ 下",
                    Files.isRegularFile(expectedFfmpeg)
                            && Files.isRegularFile(expectedFfmpeg.resolveSibling("ffprobe.exe")));
        } finally {
            if (previous == null) {
                System.clearProperty("zllcy.home");
            } else {
                System.setProperty("zllcy.home", previous);
            }
            deleteTree(root);
        }
    }

    private static void checkZipExtraction() throws Exception {
        System.out.println("[zip 直接解压]");
        Path root = Files.createTempDirectory("zllcy-cli-hub-update-zip");
        try {
            Path zip = root.resolve("a.zip");
            Files.write(zip, zip(Map.of(
                    "demo.exe", "good".getBytes(StandardCharsets.UTF_8),
                    "docs/README.md", "docs".getBytes(StandardCharsets.UTF_8),
                    "nested/a.txt", "a".getBytes(StandardCharsets.UTF_8))));
            Path target = root.resolve("x/y");
            UpdateFiles.extractAll(zip, target);
            is("整包解压主文件", Files.readString(target.resolve("demo.exe")), "good");
            ok("压缩包内其它文件一并解压并保留目录结构",
                    Files.readString(target.resolve("docs/README.md")).equals("docs")
                            && Files.readString(target.resolve("nested/a.txt")).equals("a"));

            Path bad = root.resolve("bad.zip");
            Files.write(bad, zip(Map.of("../escape/evil.txt", "evil".getBytes(StandardCharsets.UTF_8))));
            String badMessage = "";
            try {
                UpdateFiles.extractAll(bad, root.resolve("p/q"));
            } catch (IOException e) {
                badMessage = e.getMessage();
            }
            ok("拒绝压缩包路径穿越",
                    badMessage.contains("非法路径")
                            && Files.notExists(root.resolve("escape"))
                            && Files.notExists(root.resolve("p/escape")));

            Path ff = root.resolve("ff.zip");
            Files.write(ff, zip(Map.of(
                    "ffmpeg-9.9/bin/ffmpeg.exe", "ff".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.9/bin/ffprobe.exe", "fp".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.9/LICENSE", "lic".getBytes(StandardCharsets.UTF_8))));
            String prefix = UpdateFiles.findDirectoryPrefix(ff, List.of("ffmpeg.exe", "ffprobe.exe"));
            is("找到 bin 目录前缀", prefix, "ffmpeg-9.9/bin/");
            Path ffOut = root.resolve("ff-out");
            UpdateFiles.extractDirectory(ff, ffOut, prefix);
            ok("该目录下的文件全部直接解压，目录外文件不落地",
                    Files.readString(ffOut.resolve("ffmpeg.exe")).equals("ff")
                            && Files.readString(ffOut.resolve("ffprobe.exe")).equals("fp")
                            && Files.notExists(ffOut.resolve("LICENSE")));

            String missingMessage = "";
            try {
                UpdateFiles.findDirectoryPrefix(ff, List.of("ffmpeg.exe", "missing.exe"));
            } catch (IOException e) {
                missingMessage = e.getMessage();
            }
            ok("压缩包缺少要求的文件时明确报错", missingMessage.contains("missing.exe"));

            Path different = root.resolve("diff.zip");
            Files.write(different, zip(Map.of(
                    "a/ffmpeg.exe", new byte[]{1},
                    "b/ffprobe.exe", new byte[]{1})));
            String diffMessage = "";
            try {
                UpdateFiles.findDirectoryPrefix(different, List.of("ffmpeg.exe", "ffprobe.exe"));
            } catch (IOException e) {
                diffMessage = e.getMessage();
            }
            ok("两个文件不在同一目录时明确报错", diffMessage.contains("不在同一目录"));

            is("大小格式化 B", UpdateFiles.formatSize(512), "512 B");
            is("大小格式化 KB", UpdateFiles.formatSize(1024), "1.0 KB");
            is("大小格式化 MB", UpdateFiles.formatSize(1024L * 1024), "1.0 MB");
        } finally {
            deleteTree(root);
        }
    }

    private static void checkEndToEndUpdate() throws Exception {
        System.out.println("[检查与更新全流程（假网络）]");
        Path root = Files.createTempDirectory("zllcy-cli-hub-update-e2e");
        try {
            Path toolsDir = root.resolve("tools");
            Path tdlDir = toolsDir.resolve("tdl");
            Path ytdlpDir = toolsDir.resolve("yt-dlp");
            Path denoDir = toolsDir.resolve("deno");
            Path ffmpegDir = toolsDir.resolve("ffmpeg");
            Path tdlFile = tdlDir.resolve("tdl.exe");
            Path ytdlpFile = ytdlpDir.resolve("yt-dlp.exe");
            Path denoFile = denoDir.resolve("deno.exe");
            Files.createDirectories(ytdlpDir);
            Files.createDirectories(denoDir);
            Files.createDirectories(ffmpegDir);
            Files.writeString(ytdlpFile, "2026.08.19");
            Files.writeString(denoFile, "deno 2.9.7 (stable, release, x86_64-pc-windows-msvc)\n");
            Files.writeString(ffmpegDir.resolve("ffmpeg.exe"),
                    "ffmpeg version 7.0.2-full_build-www.gyan.dev Copyright (c) 2000-2023\n");
            // 故意不建 ffprobe.exe，验证目录不完整时也会判定需要更新

            // 更新目标路径固定由更新器持有，不读任何配置项（空配置即可工作）
            Config config = config(new LinkedHashMap<>());
            ok("空配置也不能改变更新目标（路径不再来自配置）",
                    config.path("tdl.path") == null && config.path("ytdlp.path") == null
                            && config.path("ytdlp.deno") == null && config.path("ytdlp.ffmpeg") == null);

            FakeTransport transport = new FakeTransport();
            transport.texts.put(TDL_API, releaseJson("v0.20.4", "tdl_Linux_64bit.zip",
                    "https://example.com/tdl-linux.zip", "tdl_Windows_64bit.zip", TDL_URL));
            transport.texts.put(YTDLP_API, releaseJson("2026.12.12", "yt-dlp.tar.gz",
                    "https://example.com/yt-dlp.tar.gz", "yt-dlp.exe", YTDLP_URL));
            transport.texts.put(DENO_API, releaseJson("v2.9.9", "deno-x86_64-unknown-linux-gnu.zip",
                    "https://example.com/deno-linux.zip", "deno-x86_64-pc-windows-msvc.zip", DENO_URL));
            transport.texts.put(FfmpegUpdater.RELEASE_VERSION_URL, "9.1\n");
            transport.downloads.put(TDL_URL, zip(Map.of(
                    "tdl.exe", "Version: 0.20.4\n".getBytes(StandardCharsets.UTF_8),
                    "README.md", "readme".getBytes(StandardCharsets.UTF_8))));
            transport.downloads.put(YTDLP_URL, "2026.12.12".getBytes(StandardCharsets.UTF_8));
            transport.downloads.put(DENO_URL, zip(Map.of(
                    "deno.exe", "deno 2.9.9 (stable, release, x86_64-pc-windows-msvc)\n".getBytes(StandardCharsets.UTF_8),
                    "LICENSE", "mit".getBytes(StandardCharsets.UTF_8))));
            transport.downloads.put(FfmpegUpdater.DOWNLOAD_URL, zip(Map.of(
                    "ffmpeg-9.1-essentials_build/bin/ffmpeg.exe",
                    "ffmpeg version 9.1-essentials_build-www.gyan.dev Copyright\n".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.1-essentials_build/bin/ffprobe.exe",
                    "ffprobe version 9.1-essentials_build-www.gyan.dev Copyright\n".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.1-essentials_build/bin/ffplay.exe",
                    "ffplay version 9.1-essentials_build-www.gyan.dev Copyright\n".getBytes(StandardCharsets.UTF_8),
                    "ffmpeg-9.1-essentials_build/LICENSE", "gpl".getBytes(StandardCharsets.UTF_8))));

            FileContentProbe probe = new FileContentProbe();
            ToolUpdateManager manager = new ToolUpdateManager(
                    updaters(tdlFile, ytdlpFile, denoFile, ffmpegDir),
                    new UpdateEnvironment(transport, probe));

            List<UpdateStatus> statuses = manager.checkAll(config);
            is("四项检查都返回", statuses.size(), 4);
            UpdateStatus tdl = byId(statuses, "tdl");
            UpdateStatus ytdlp = byId(statuses, "yt-dlp");
            UpdateStatus deno = byId(statuses, "deno");
            UpdateStatus ffmpeg = byId(statuses, "ffmpeg");
            ok("tdl 未安装 → 可更新且当前版本为空", tdl.updateAvailable()
                    && tdl.currentVersion().isEmpty() && "未安装".equals(tdl.currentLabel())
                    && "0.20.4".equals(tdl.latestVersion()));
            ok("yt-dlp 旧版本 → 可更新", ytdlp.updateAvailable()
                    && "2026.08.19".equals(ytdlp.currentVersion())
                    && "2026.12.12".equals(ytdlp.latestVersion())
                    && YTDLP_URL.equals(ytdlp.downloadUrl()));
            ok("deno 旧版本 → 可更新", deno.updateAvailable()
                    && "2.9.7".equals(deno.currentVersion())
                    && "2.9.9".equals(deno.latestVersion()));
            ok("ffmpeg 缺 ffprobe 时不完整 → 可更新", ffmpeg.updateAvailable()
                    && "7.0.2".equals(ffmpeg.currentVersion())
                    && "9.1".equals(ffmpeg.latestVersion())
                    && ffmpeg.message().contains("不完整")
                    && FfmpegUpdater.DOWNLOAD_URL.equals(ffmpeg.downloadUrl()));

            List<String> logs = new ArrayList<>();
            for (UpdateStatus status : statuses) {
                manager.update(status, config, logs::add);
            }
            String allLogs = String.join("\n", logs);
            ok("日志里有下载进度与完成提示",
                    allLogs.contains("下载进度 100%") && allLogs.contains("下载完成")
                            && allLogs.contains("已更新到 0.20.4") && allLogs.contains("已更新到 9.1"));
            ok("tdl zip 整包直接解压到自己的 tools/tdl 目录",
                    Files.readString(tdlFile).equals("Version: 0.20.4\n")
                            && Files.readString(tdlDir.resolve("README.md")).equals("readme")
                            && Files.notExists(toolsDir.resolve("tdl.exe"))
                            && Files.notExists(toolsDir.resolve("README.md")));
            ok("yt-dlp 单文件资产放进自己的 tools/yt-dlp 目录",
                    Files.readString(ytdlpFile).equals("2026.12.12")
                            && Files.notExists(toolsDir.resolve("yt-dlp.exe")));
            ok("deno zip 整包直接解压到自己的 tools/deno 目录",
                    Files.readString(denoFile).startsWith("deno 2.9.9")
                            && Files.readString(denoDir.resolve("LICENSE")).equals("mit")
                            && Files.notExists(toolsDir.resolve("deno.exe"))
                            && Files.notExists(toolsDir.resolve("LICENSE")));
            ok("ffmpeg 包内 bin 目录整体直接解压，目录外 LICENSE 不落地",
                    Files.readString(ffmpegDir.resolve("ffmpeg.exe")).contains("version 9.1")
                            && Files.readString(ffmpegDir.resolve("ffprobe.exe")).contains("version 9.1")
                            && Files.readString(ffmpegDir.resolve("ffplay.exe")).contains("version 9.1")
                            && Files.notExists(ffmpegDir.resolve("LICENSE"))
                            && Files.notExists(ffmpegDir.resolve("ffmpeg-9.1-essentials_build")));
            is("ffmpeg 目录为包内 bin 的全部文件", listNames(ffmpegDir),
                    List.of("ffmpeg.exe", "ffplay.exe", "ffprobe.exe"));
            is("tools 下每个工具一个目录", listNames(toolsDir),
                    List.of("deno", "ffmpeg", "tdl", "yt-dlp"));
            is("tdl 目录包含整包解压出的文件", listNames(tdlDir),
                    List.of("README.md", "tdl.exe"));
            is("deno 目录包含整包解压出的文件", listNames(denoDir),
                    List.of("LICENSE", "deno.exe"));

            List<UpdateStatus> after = manager.checkAll(config);
            is("更新后再检查全部为最新",
                    after.stream().map(UpdateStatus::state).distinct().toList(),
                    List.of(UpdateStatus.State.UP_TO_DATE));
            is("tdl 本地版本读回 0.20.4", byId(after, "tdl").currentVersion(), "0.20.4");
            is("deno 本地版本读回 2.9.9", byId(after, "deno").currentVersion(), "2.9.9");
            is("ffmpeg 本地版本读回 9.1", byId(after, "ffmpeg").currentVersion(), "9.1");

            var attempts = new java.util.concurrent.atomic.AtomicInteger();
            var retryEnv = new UpdateEnvironment(transport, (exe, args) -> {
                if (attempts.incrementAndGet() == 1) throw new IOException("首次启动超时");
                return probe.run(exe, args);
            });
            UpdateStatus retry = new FfmpegUpdater(ffmpegDir).check(config, retryEnv);
            ok("ffmpeg 首次读取超时后重试成功", attempts.get() == 2
                    && retry.state() == UpdateStatus.State.UP_TO_DATE && "9.1".equals(retry.currentVersion()));
            for (String output : List.of("BROKEN", "unknown output")) {
                Files.writeString(ffmpegDir.resolve("ffmpeg.exe"), output);
                UpdateStatus unreadable = byId(manager.checkAll(config), "ffmpeg");
                ok("ffmpeg 读取失败不提示重装：" + output, unreadable.failed()
                        && !unreadable.updateAvailable() && unreadable.message().contains("无法读取版本"));
            }
            Files.writeString(ffmpegDir.resolve("ffmpeg.exe"), "ffmpeg version 9.1");

            // 本地版本命令失败（文件损坏or被杀软拦住）时按未安装处理，允许重新下载覆盖
            Files.writeString(ytdlpFile, "BROKEN");
            UpdateStatus broken = manager.checkAll(config).stream()
                    .filter(s -> s.id().equals("yt-dlp")).findFirst().orElseThrow();
            ok("读取本地版本失败 → 按未安装处理并可更新",
                    broken.updateAvailable() && broken.currentVersion().isEmpty());
        } finally {
            deleteTree(root);
        }
    }

    private static void checkFailureIsolation() throws Exception {
        System.out.println("[单项失败隔离]");
        Path root = Files.createTempDirectory("zllcy-cli-hub-update-fail");
        try {
            Path toolsDir = root.resolve("tools");
            Path tdlFile = toolsDir.resolve("tdl").resolve("tdl.exe");
            Path ytdlpFile = toolsDir.resolve("yt-dlp").resolve("yt-dlp.exe");
            Path denoFile = toolsDir.resolve("deno").resolve("deno.exe");
            Path ffmpegDir = toolsDir.resolve("ffmpeg");
            Config config = config(new LinkedHashMap<>());

            FakeTransport transport = new FakeTransport();
            transport.texts.put(TDL_API, releaseJson("v0.20.4", "tdl_Linux_64bit.zip",
                    "https://example.com/tdl-linux.zip", "tdl_Windows_64bit.zip", TDL_URL));
            // yt-dlp 的 release 里没有 yt-dlp.exe 资产
            transport.texts.put(YTDLP_API, releaseJson("2026.12.12", "yt-dlp.tar.gz",
                    "https://example.com/yt-dlp.tar.gz", "yt-dlp_linux", "https://example.com/yt-dlp_linux"));
            transport.texts.put(DENO_API, releaseJson("v2.9.9", "deno-x86_64-unknown-linux-gnu.zip",
                    "https://example.com/deno-linux.zip", "deno-x86_64-pc-windows-msvc.zip", DENO_URL));
            transport.texts.put(FfmpegUpdater.RELEASE_VERSION_URL, "9.1\n");

            ToolUpdateManager manager = new ToolUpdateManager(
                    updaters(tdlFile, ytdlpFile, denoFile, ffmpegDir),
                    new UpdateEnvironment(transport, new FileContentProbe()));
            List<UpdateStatus> statuses = manager.checkAll(config);
            is("单项失败不影响其余项返回", statuses.size(), 4);
            UpdateStatus ytdlp = byId(statuses, "yt-dlp");
            ok("缺少资产记为 FAILED 并说明原因",
                    ytdlp.failed() && ytdlp.message().contains("yt-dlp.exe"));
            ok("同一轮里其它工具仍正常得到结果",
                    byId(statuses, "tdl").updateAvailable()
                            && byId(statuses, "deno").updateAvailable()
                            && byId(statuses, "ffmpeg").updateAvailable());

            FakeTransport networkFail = new FakeTransport();
            List<UpdateStatus> failed = new ToolUpdateManager(
                    updaters(tdlFile, ytdlpFile, denoFile, ffmpegDir),
                    new UpdateEnvironment(networkFail, new FileContentProbe())).checkAll(config);
            ok("网络错误也记为 FAILED 而不是抛出",
                    byId(failed, "tdl").failed()
                            && byId(failed, "tdl").message().contains("HTTP 404"));
        } finally {
            deleteTree(root);
        }
    }

    private static List<ToolUpdater> updaters(Path tdl, Path ytdlp, Path deno, Path ffmpeg) {
        return List.of(
                new GitHubReleaseUpdater("tdl", "tdl", tdl,
                        "iyear/tdl", "tdl_Windows_64bit.zip", List.of("version"),
                        lines -> VersionParsers.afterPrefix(lines, "Version:")),
                new GitHubReleaseUpdater("yt-dlp", "yt-dlp", ytdlp,
                        "yt-dlp/yt-dlp", "yt-dlp.exe", List.of("--version"),
                        VersionParsers::firstLine),
                new GitHubReleaseUpdater("deno", "deno", deno,
                        "denoland/deno", "deno-x86_64-pc-windows-msvc.zip", List.of("--version"),
                        lines -> VersionParsers.firstMatch(lines, "deno\\s+(\\S+)", 1)),
                new FfmpegUpdater(ffmpeg));
    }

    private static void checkManagerGuards() throws Exception {
        System.out.println("[更新管理器校验]");
        UpdateEnvironment env = new UpdateEnvironment(new FakeTransport(), new FileContentProbe());
        ToolUpdater ok = stubUpdater("ok", "OK", UpdateStatus.upToDate("ok", "OK", "1", "1"));
        ToolUpdater boom = new ToolUpdater() {
            @Override
            public String id() {
                return "boom";
            }

            @Override
            public String name() {
                return "Boom";
            }

            @Override
            public UpdateStatus check(Config config, UpdateEnvironment environment) {
                throw new IllegalStateException("检查炸了");
            }

            @Override
            public void install(UpdateStatus status, Config config, UpdateEnvironment environment,
                                Consumer<String> log) {
            }
        };

        boolean duplicateThrown = false;
        try {
            new ToolUpdateManager(List.of(ok, ok), env);
        } catch (IllegalStateException e) {
            duplicateThrown = e.getMessage().contains("ok");
        }
        ok("更新器 id 重复时拒绝创建", duplicateThrown);

        ToolUpdateManager manager = new ToolUpdateManager(List.of(boom, ok), env);
        List<UpdateStatus> statuses = manager.checkAll(config(new LinkedHashMap<>()));
        ok("单项检查抛异常被收进 FAILED，后续项继续执行",
                statuses.size() == 2 && statuses.get(0).failed()
                        && "检查炸了".equals(statuses.get(0).message())
                        && statuses.get(1).state() == UpdateStatus.State.UP_TO_DATE);

        String unknown = "";
        try {
            manager.update(UpdateStatus.available("missing", "Missing", "", "2",
                    "https://example.com", ""), config(new LinkedHashMap<>()), line -> {
            });
        } catch (IOException e) {
            unknown = e.getMessage();
        }
        ok("更新未知工具时明确报错", unknown.contains("missing"));

        String notAvailable = "";
        try {
            manager.update(statuses.get(1), config(new LinkedHashMap<>()), line -> {
            });
        } catch (IOException e) {
            notAvailable = e.getMessage();
        }
        ok("对没有更新的状态执行更新会被拒绝", notAvailable.contains("没有可用更新"));
    }

    // ------------------------------------------------------------------ 辅助

    private static ToolUpdater stubUpdater(String id, String name, UpdateStatus result) {
        return new ToolUpdater() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String name() {
                return name;
            }

            @Override
            public UpdateStatus check(Config config, UpdateEnvironment env) {
                return result;
            }

            @Override
            public void install(UpdateStatus status, Config config, UpdateEnvironment env,
                                Consumer<String> log) {
            }
        };
    }

    private static UpdateStatus byId(List<UpdateStatus> statuses, String id) {
        return statuses.stream().filter(s -> s.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("缺少检查结果: " + id));
    }

    private static Config proxyConfig(String proxy) {
        Properties props = new Properties();
        props.setProperty("proxy.url", proxy);
        return new Config(props, SettingsSchema.of(List.of()));
    }

    private static Config config(Map<String, String> values) {
        Properties props = new Properties();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            props.setProperty(entry.getKey(), entry.getValue());
        }
        return new Config(props, SettingsSchema.of(List.of()));
    }

    private static String releaseJson(String tag, String otherName, String otherUrl,
                                      String assetName, String assetUrl) {
        return "{\"tag_name\":\"" + tag + "\",\"name\":\"Release " + tag + "\",\"assets\":["
                + "{\"name\":\"" + otherName + "\",\"browser_download_url\":\"" + otherUrl + "\"},"
                + "{\"name\":\"" + assetName + "\",\"uploader\":{\"login\":\"bot\",\"id\":1},"
                + "\"browser_download_url\":\"" + assetUrl + "\"}]}";
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static List<String> listNames(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.map(p -> p.getFileName().toString()).sorted().collect(Collectors.toList());
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static final class FakeTransport implements UpdateTransport {
        final Map<String, String> texts = new HashMap<>();
        final Map<String, byte[]> downloads = new HashMap<>();
        final List<String> calls = new ArrayList<>();

        @Override
        public String getText(String url, Config config) throws IOException {
            calls.add("GET " + url);
            String text = texts.get(url);
            if (text == null) {
                throw new IOException("HTTP 404：" + url);
            }
            return text;
        }

        @Override
        public void download(String url, Config config, Path target, DownloadProgress progress)
                throws IOException {
            calls.add("DOWNLOAD " + url);
            byte[] data = downloads.get(url);
            if (data == null) {
                throw new IOException("HTTP 404：" + url);
            }
            Files.write(target, data);
            if (progress != null) {
                progress.onProgress(data.length / 2, (long) data.length);
                progress.onProgress(data.length, (long) data.length);
            }
        }
    }

    /** 把可执行文件内容当作版本命令输出：直接按行返回，省得在自检里真的起进程 */
    private static final class FileContentProbe implements VersionProbe {
        @Override
        public List<String> run(Path executable, List<String> args) throws Exception {
            String text = Files.readString(executable, StandardCharsets.UTF_8);
            if (text.startsWith("BROKEN")) {
                throw new IOException("模拟版本命令失败");
            }
            return List.of(text.split("\\R"));
        }
    }

    // ------------------------------------------------------------------ 断言

    private static void ok(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name);
        }
    }

    private static void is(String name, Object actual, Object expected) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            passed++;
            System.out.println("  PASS " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name + "：期望 [" + expected + "]，实际 [" + actual + "]");
        }
    }
}
