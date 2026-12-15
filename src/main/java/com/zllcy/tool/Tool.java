package com.zllcy.tool;

import com.zllcy.process.CommandResult;

/**
 * 一个可以用在任务队列里的命令行工具。
 * <p>
 * 新增工具时的扩展点：实现本接口（多数命令行工具直接继承 {@link AbstractCliTool}），
 * 再提供一个 {@link ToolProvider} 把它和配置项注册进去即可，界面、队列、配置对话框都会自动接入。
 *
 * @author zllcy
 */
public interface Tool {

    ToolDescriptor descriptor();

    default String name() {
        return descriptor().name();
    }

    /** 能否处理这个输入；{@link ToolRouter} 按优先顺序找第一个认领的工具 */
    boolean supports(String input);

    /** 把用户输入规整成真正要处理的文本（如补全 URL 协议头）。默认只做 trim */
    default String normalizeInput(String raw) {
        return raw == null ? "" : raw.trim();
    }

    /**
     * 阻塞执行一次任务，在 worker 线程上被调用。
     * <p>
     * 输出、进度和进程句柄通过 {@code context.listener()} 回调；返回结果决定任务成败。
     */
    CommandResult execute(String input, ToolContext context);
}
