package com.zllcy.tool;

import com.zllcy.config.AppPaths;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * 内置外部工具在用户目录下的固定位置。
 * <p>
 * 每个工具在 {@code ~/.zllcy-cli-hub/tools/} 下占一个独立目录（如 {@code tools/tdl/}、{@code tools/ffmpeg/}），
 * 可执行文件及其附带文件都待在自己的目录里。这些文件由界面右上角「更新工具」自动下载/更新，
 * 不通过配置项暴露，避免用户改错路径后工具无法启动。相对路径按用户数据目录解析。
 *
 * @author zllcy
 */
public final class ToolPaths {

    public static final Path TOOLS_DIR = Paths.get("tools");
    public static final Path TDL_DIR = TOOLS_DIR.resolve("tdl");
    public static final Path YTDLP_DIR = TOOLS_DIR.resolve("yt-dlp");
    public static final Path DENO_DIR = TOOLS_DIR.resolve("deno");
    public static final Path FFMPEG_DIR = TOOLS_DIR.resolve("ffmpeg");
    public static final Path TDL = TDL_DIR.resolve("tdl.exe");
    public static final Path YTDLP = YTDLP_DIR.resolve("yt-dlp.exe");
    public static final Path DENO = DENO_DIR.resolve("deno.exe");

    private ToolPaths() {
    }

    /** 相对路径按用户数据目录 {@code ~/.zllcy-cli-hub} 解析成绝对路径 */
    public static Path resolve(Path path) {
        Objects.requireNonNull(path, "path");
        return AppPaths.resolveHome(path);
    }
}
