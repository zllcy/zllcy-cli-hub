package com.zllcy.tool;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * 内置外部工具在程序启动目录下的固定位置。
 * <p>
 * 每个工具在 {@code bin/} 下占一个独立目录（如 {@code bin/tdl/}、{@code bin/ffmpeg/}），
 * 可执行文件及其附带文件都待在自己的目录里。这些文件由界面右上角「更新工具」自动下载/更新，
 * 不通过配置项暴露，避免用户改错路径后工具无法启动。相对路径按程序启动目录解析。
 *
 * @author zllcy
 */
public final class ToolPaths {

    public static final Path BIN_DIR = Paths.get("bin");
    public static final Path TDL_DIR = BIN_DIR.resolve("tdl");
    public static final Path YTDLP_DIR = BIN_DIR.resolve("yt-dlp");
    public static final Path DENO_DIR = BIN_DIR.resolve("deno");
    public static final Path FFMPEG_DIR = BIN_DIR.resolve("ffmpeg");
    public static final Path TDL = TDL_DIR.resolve("tdl.exe");
    public static final Path YTDLP = YTDLP_DIR.resolve("yt-dlp.exe");
    public static final Path DENO = DENO_DIR.resolve("deno.exe");

    private ToolPaths() {
    }

    /** 相对路径按程序启动目录解析成绝对路径 */
    public static Path resolve(Path path) {
        Objects.requireNonNull(path, "path");
        return path.toAbsolutePath().normalize();
    }
}
