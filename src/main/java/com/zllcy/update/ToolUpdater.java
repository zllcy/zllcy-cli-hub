package com.zllcy.update;

import com.zllcy.config.Config;

import java.util.function.Consumer;

/**
 * 一个可自动更新工具的描述与执行器。工具在 {@link com.zllcy.tool.ToolProvider#updaters()}
 * 里声明，界面和 {@link ToolUpdateManager} 会自动接入。
 *
 * @author zllcy
 */
public interface ToolUpdater {

    /** 唯一标识，如 yt-dlp */
    String id();

    /** 界面显示名称 */
    String name();

    /** 检查本地版本与最新版本；出错时抛出异常，由管理器收进 FAILED */
    UpdateStatus check(Config config, UpdateEnvironment env) throws Exception;

    /** 下载并安装 status 对应的最新版本；下载/解压进度通过 log 输出 */
    void install(UpdateStatus status, Config config, UpdateEnvironment env, Consumer<String> log)
            throws Exception;
}
