package com.zllcy.tool;

import com.zllcy.config.Config;
import com.zllcy.config.SettingSection;
import com.zllcy.update.ToolUpdater;

import java.util.List;

/**
 * 工具插件入口：声明工具自己的配置项，并用当前配置创建工具实例。
 * <p>
 * 新增工具时：实现一个 {@code Tool}（通常继承 {@link AbstractCliTool}）和一个本接口，
 * 然后把实现类全名写进 {@code src/main/resources/META-INF/services/com.zllcy.tool.ToolProvider}。
 * {@link ToolRegistry#load()} 会用 {@link java.util.ServiceLoader} 自动发现。
 * <p>
 * {@link #settings()} 只描述配置项（不依赖配置值），供配置对话框和写盘顺序使用；
 * 默认值通过 {@code SettingField.withDefault(...)} 在代码里声明，不依赖资源模板。
 *
 * @author zllcy
 */
public interface ToolProvider {

    /** 本工具在配置对话框里占用的分组；没有独有配置就返回空列表 */
    List<SettingSection> settings();

    /** 用给定配置快照创建工具；一般返回单元素列表，也可一次提供多个工具 */
    List<Tool> create(Config config);

    /**
     * 声明本工具支持自动检查/下载更新的组件（如主程序、依赖的 JS 运行时、ffmpeg）。
     * 不声明就返回空列表，主界面的「更新工具」会自动汇总所有 provider 的更新器。
     */
    default List<ToolUpdater> updaters() {
        return List.of();
    }
}
