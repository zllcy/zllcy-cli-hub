package com.zllcy.tool;

import com.zllcy.config.Config;
import com.zllcy.process.CommandListener;

import java.util.Objects;

/**
 * 一次工具执行拿到的上下文：当前配置快照与输出/进度/进程回调。
 *
 * @author zllcy
 */
public final class ToolContext {

    private final Config config;
    private final CommandListener listener;

    public ToolContext(Config config, CommandListener listener) {
        this.config = Objects.requireNonNull(config, "config");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public Config config() {
        return config;
    }

    public CommandListener listener() {
        return listener;
    }

    /** 往输出通道写一行提示（和子进程输出走同一条路，顺序有保证） */
    public void log(String line) {
        listener.onOutput(line);
    }
}
