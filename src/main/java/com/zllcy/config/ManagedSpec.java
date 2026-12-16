package com.zllcy.config;

import java.util.List;
import java.util.Objects;

/**
 * 一个受管文件项的落地规则：配置文件里存的是 {@code path}（相对用户数据目录 {@code ~/.zllcy-cli-hub}），
 * 界面上的上传框会把用户选中的文件复制到这里。
 * <p>
 * {@code contents} 非空表示目标是目录，一次上传要凑齐清单里的文件（如 ffmpeg + ffprobe）；
 * 为空表示目标是单个文件。
 *
 * @param path     相对用户数据目录的落地路径
 * @param what     提示语里的称呼（拖进来的东西叫什么）
 * @param contents 目录型项要安装的文件名清单；单文件项为空
 * @author zllcy
 */
public record ManagedSpec(String path, String what, List<String> contents) {

    public ManagedSpec {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(what, "what");
        contents = contents == null ? List.of() : List.copyOf(contents);
    }

    public static ManagedSpec file(String path, String what) {
        return new ManagedSpec(path, what, List.of());
    }

    public static ManagedSpec directory(String path, String what, String... contents) {
        return new ManagedSpec(path, what, List.of(contents));
    }

    /** 目标是目录，还是一次只收一个文件 */
    public boolean directory() {
        return !contents.isEmpty();
    }
}
