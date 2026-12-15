package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolProvider;

import java.util.List;

/**
 * 注册 yt-dlp 工具及其配置项（可执行文件、JS 运行时、ffmpeg、cookies、输出编码）。
 *
 * @author zllcy
 */
public final class YtdlpToolProvider implements ToolProvider {

    private static final List<SettingSection> SETTINGS = List.of(
            SettingSection.of("yt-dlp",
                    SettingField.managedFile("ytdlp.path", "yt-dlp.exe",
                            "其它站点都落到它；拖进框里或点框选择＝更新 bin/ 下这份",
                            "bin/yt-dlp.exe", "yt-dlp.exe"),
                    SettingField.managedFile("ytdlp.deno", "deno.exe",
                            "下 YouTube 需要。留空 = 不加 --js-runtimes；拖进框里或点框选择＝更新 bin/ 下这份",
                            "bin/deno.exe", "deno.exe"),
                    SettingField.managedDir("ytdlp.ffmpeg", "ffmpeg 目录",
                            "合并音视频、嵌封面。留空 = 不加 --ffmpeg-location；拖进框里＝更新 bin/ffmpeg/",
                            "bin/ffmpeg", "ffmpeg 文件夹", "ffmpeg.exe", "ffprobe.exe"),
                    SettingField.charset("ytdlp.charset", "yt-dlp 输出编码",
                            "中文乱码时改成 GBK")),
            SettingSection.of("yt-dlp Cookies",
                    SettingField.managedFile("ytdlp.cookies.youtube", "YouTube cookies",
                            "留空或文件不存在 = 不带 cookies；拖进框里或点框选择，会复制到 cookies/ 下",
                            "cookies/cookies-youtube.txt", "cookies.txt"),
                    SettingField.managedFile("ytdlp.cookies.bilibili", "B 站 cookies",
                            "留空或文件不存在 = 不带 cookies；拖进框里或点框选择，会复制到 cookies/ 下",
                            "cookies/cookies-bilibili.txt", "cookies.txt")));

    @Override
    public List<SettingSection> settings() {
        return SETTINGS;
    }

    @Override
    public List<Tool> create(Config config) {
        return List.of(new YtdlpTool(config));
    }
}
