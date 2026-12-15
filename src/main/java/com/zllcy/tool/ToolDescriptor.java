package com.zllcy.tool;

import java.util.Objects;

/**
 * 工具的元数据。
 *
 * @param id          稳定且唯一的工具标识（日志/排查用）
 * @param name        界面显示的工具名
 * @param description 一句话说明，供文档或界面展示
 * @param order       路由优先级：数字越小越先被询问；兜底工具放最后
 * @author zllcy
 */
public record ToolDescriptor(String id, String name, String description, int order) {

    public ToolDescriptor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        description = description == null ? "" : description;
    }

    public static ToolDescriptor of(String id, String name, String description, int order) {
        return new ToolDescriptor(id, name, description, order);
    }
}
