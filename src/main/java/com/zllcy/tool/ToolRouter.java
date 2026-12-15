package com.zllcy.tool;

import java.util.List;
import java.util.Objects;

/**
 * 按输入挑工具：按顺序问每个工具 {@code supports()}，第一个认领的胜出。
 * 列表顺序由 {@link ToolRegistry} 按 {@link ToolDescriptor#order()} 排好。
 *
 * @author zllcy
 */
public final class ToolRouter {

    private final List<Tool> tools;

    public ToolRouter(List<Tool> tools) {
        this.tools = List.copyOf(Objects.requireNonNull(tools, "tools"));
        if (this.tools.isEmpty()) {
            throw new IllegalArgumentException("工具列表不能为空");
        }
    }

    /** 没有工具认领时返回 null（不再强制兜底，交给调用方报告「没有工具能处理」） */
    public Tool route(String input) {
        for (Tool tool : tools) {
            if (tool.supports(input)) {
                return tool;
            }
        }
        return null;
    }

    public List<Tool> tools() {
        return tools;
    }
}
