package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.process.ProgressParser;
import com.zllcy.tool.AbstractCliTool;
import com.zllcy.tool.ToolDescriptor;
import com.zllcy.tool.ToolPaths;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 通用站点下载工具，调用 yt-dlp。tdl 处理不了的都落到这里。
 *
 * @author zllcy
 */
public final class YtdlpTool extends AbstractCliTool {

    public static final ToolDescriptor DESCRIPTOR =
            ToolDescriptor.of("ytdlp", "yt-dlp", "通用站点视频下载（兜底）", Integer.MAX_VALUE);

    private static final String DEFAULT_TEMPLATE = "%(title)s [%(id)s].%(ext)s";

    public YtdlpTool(Config config) {
        super(DESCRIPTOR, config);
    }

    @Override
    public String normalizeInput(String raw) {
        return Urls.normalize(raw);
    }

    /** 兜底：恒为 true */
    @Override
    public boolean supports(String input) {
        return true;
    }

    @Override
    protected Path executable() {
        return ToolPaths.resolve(ToolPaths.YTDLP);
    }

    @Override
    protected ProgressParser progressParser() {
        return ProgressParser.YTDLP;
    }

    @Override
    protected Charset charset() {
        return config.charset("ytdlp.charset");
    }

    @Override
    protected List<String> buildArgs(String input, Consumer<String> warn) {
        List<String> args = new ArrayList<>();

        // yt-dlp 默认按系统 ANSI 代码页往管道写（中文系统是 GBK）；指定成与 Java 端解码一致的字符集，
        // 两边才不会对不上，回退成 GBK 也只改配置
        args.add("--encoding");
        args.add(config.charset("ytdlp.charset").name());

        // 进度默认用 \r 回写同一行，而 readLine() 把 \r 也当行终止符，会读成一堆碎行
        args.add("--newline");

        Path deno = ToolPaths.resolve(ToolPaths.DENO);
        if (Files.isRegularFile(deno)) {
            opt(args, "--js-runtimes", "deno:" + deno);
        }
        Path ffmpeg = ToolPaths.resolve(ToolPaths.FFMPEG_DIR);
        if (Files.isDirectory(ffmpeg)) {
            opt(args, "--ffmpeg-location", ffmpeg);
        }
        opt(args, "--proxy", config.text("proxy.url"));
        // 站点不匹配或文件不存在时都不加这个参数：裸的 --cookies 会让 yt-dlp 直接报错中止
        //（文件不在时 cookieFor 会走 warn 提示）
        opt(args, "--cookies", cookieFor(Urls.hostOf(input), warn));

        // bv*+ba/b 而非 bestvideo+bestaudio：后者要求站点有独立音视频流，
        // 只有单文件格式的站点会直接报 Requested format is not available
        args.add("-f");
        args.add("bv*+ba/b");
        args.add("--merge-output-format");
        args.add("mp4");
        args.add("--embed-thumbnail");
        args.add("--write-thumbnail");

        opt(args, "-P", outputDir());
        args.add("-o");
        args.add(config.textOr("output.template", DEFAULT_TEMPLATE));

        args.add(input);
        return args;
    }

    /**
     * 该站点用哪个 cookies 文件；没配置或文件不存在时返回 null（不带 cookies 继续下载）。
     *
     * @param warn 文件配了却不在时说话的口子。走调用方通道而不是自己打印——本方法在 worker 线程上被调，
     *             <b>不许抛异常</b>：抛上去会被兜成「内部错误」判失败
     */
    public Path cookieFor(String host, Consumer<String> warn) {
        Path file = cookiesOf(host);
        if (file == null) {
            return null;
        }
        if (!Files.isRegularFile(file)) {
            warn.accept("[提示] cookies 文件不存在，本次不带 cookies: " + file);
            return null;
        }
        return file;
    }

    private Path cookiesOf(String host) {
        if (host == null) {
            return null;
        }
        if (hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be")
                || hostMatches(host, "youtube-nocookie.com")) {
            return config.path("ytdlp.cookies.youtube");
        }
        if (hostMatches(host, "bilibili.com") || hostMatches(host, "b23.tv")) {
            return config.path("ytdlp.cookies.bilibili");
        }
        return null;
    }

    /** 按主机名匹配；{@code input.contains(...)} 会把路径或查询参数里带 "youtube" 的也算上 */
    private static boolean hostMatches(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private Path outputDir() {
        Path configured = config.path("download.dir");
        return configured != null ? configured
                : Paths.get(System.getProperty("user.home"), "Downloads", "zllcy-cli-hub");
    }
}
