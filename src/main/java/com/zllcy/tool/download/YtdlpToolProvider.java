package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolPaths;
import com.zllcy.tool.ToolProvider;
import com.zllcy.update.FfmpegUpdater;
import com.zllcy.update.GitHubReleaseUpdater;
import com.zllcy.update.ToolUpdater;
import com.zllcy.update.VersionParsers;

import java.util.List;

/**
 * 注册 yt-dlp 工具及其配置项（cookies、输出编码）。
 * 可执行文件、deno、ffmpeg 分别固定放在用户目录 ~/.zllcy-cli-hub/tools/yt-dlp/、
 * tools/deno/、tools/ffmpeg/ 下，由「更新工具」维护；cookies 复制到用户目录 ~/.zllcy-cli-hub/cookies/ 下。
 *
 * @author zllcy
 */
public final class YtdlpToolProvider implements ToolProvider {

    private static final List<SettingSection> SETTINGS = List.of(
            SettingSection.of("yt-dlp",
                    SettingField.charset("ytdlp.charset", "yt-dlp 输出编码",
                                    "中文乱码时改成 GBK")
                            .withDefault("UTF-8")),
            SettingSection.of("yt-dlp Cookies",
                    SettingField.managedFile("ytdlp.cookies.youtube", "YouTube cookies",
                                    "留空不使用 cookies",
                                    "cookies/cookies-youtube.txt", "cookies.txt")
                            .withDefault("cookies/cookies-youtube.txt"),
                    SettingField.managedFile("ytdlp.cookies.bilibili", "B 站 cookies",
                                    "留空不使用 cookies",
                                    "cookies/cookies-bilibili.txt", "cookies.txt")
                            .withDefault("cookies/cookies-bilibili.txt")));

    @Override
    public List<SettingSection> settings() {
        return SETTINGS;
    }

    private static final List<ToolUpdater> UPDATERS = List.of(
            new GitHubReleaseUpdater("yt-dlp", "yt-dlp", ToolPaths.YTDLP,
                    "yt-dlp/yt-dlp", "yt-dlp.exe", List.of("--version"),
                    VersionParsers::firstLine),
            new GitHubReleaseUpdater("deno", "deno", ToolPaths.DENO,
                    "denoland/deno", "deno-x86_64-pc-windows-msvc.zip", List.of("--version"),
                    lines -> VersionParsers.firstMatch(lines, "deno\\s+(\\S+)", 1)),
            new FfmpegUpdater(ToolPaths.FFMPEG_DIR));

    @Override
    public List<Tool> create(Config config) {
        return List.of(new YtdlpTool(config));
    }

    @Override
    public List<ToolUpdater> updaters() {
        return UPDATERS;
    }
}
