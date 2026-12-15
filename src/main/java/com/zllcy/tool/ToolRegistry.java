package com.zllcy.tool;

import com.zllcy.config.Config;
import com.zllcy.config.SettingSection;
import com.zllcy.update.ToolUpdater;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;

/**
 * 所有已注册工具的目录。
 * <p>
 * {@link #load()} 通过 {@link ServiceLoader} 读取
 * {@code META-INF/services/com.zllcy.tool.ToolProvider}，新增工具只需登记一行，
 * 不需要改这里或界面代码。测试可以用 {@link #of} 注入假 provider。
 *
 * @author zllcy
 */
public final class ToolRegistry {

    private final List<ToolProvider> providers;

    private ToolRegistry(List<ToolProvider> providers) {
        this.providers = List.copyOf(Objects.requireNonNull(providers, "providers"));
    }

    /** 从 classpath 发现所有 {@link ToolProvider} 实现 */
    public static ToolRegistry load() {
        List<ToolProvider> providers = new ArrayList<>();
        Iterator<ToolProvider> iterator = ServiceLoader.load(ToolProvider.class).iterator();
        while (iterator.hasNext()) {
            providers.add(iterator.next());
        }
        return new ToolRegistry(providers);
    }

    public static ToolRegistry of(ToolProvider... providers) {
        return new ToolRegistry(List.of(providers));
    }

    public static ToolRegistry of(List<ToolProvider> providers) {
        return new ToolRegistry(providers);
    }

    public List<ToolProvider> providers() {
        return providers;
    }

    /** 汇总所有工具声明的配置分组，用于构造 {@link com.zllcy.config.SettingsSchema} */
    public List<SettingSection> settings() {
        List<SettingSection> sections = new ArrayList<>();
        for (ToolProvider provider : providers) {
            sections.addAll(provider.settings());
        }
        return List.copyOf(sections);
    }

    /** 汇总所有工具声明的更新器，交给主界面/更新管理器；更新器 id 重复由更新管理器检查 */
    public List<ToolUpdater> updaters() {
        List<ToolUpdater> all = new ArrayList<>();
        for (ToolProvider provider : providers) {
            List<ToolUpdater> declared = provider.updaters();
            if (declared != null) {
                all.addAll(declared);
            }
        }
        return List.copyOf(all);
    }

    /**
     * 用给定配置实例化全部工具，按 {@link ToolDescriptor#order()} 升序排好。
     * 同 order 时保持 provider 注册顺序（List.sort 是稳定排序）。
     */
    public ToolRouter createRouter(Config config) {
        Objects.requireNonNull(config, "config");
        List<Tool> tools = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (ToolProvider provider : providers) {
            for (Tool tool : provider.create(config)) {
                String id = tool.descriptor().id();
                if (!ids.add(id)) {
                    throw new IllegalStateException("工具 id 重复: " + id
                            + "（检查 META-INF/services/" + ToolProvider.class.getName() + " 里的 provider）");
                }
                tools.add(tool);
            }
        }
        if (tools.isEmpty()) {
            throw new IllegalStateException("没有发现任何工具：检查 META-INF/services/"
                    + ToolProvider.class.getName());
        }
        tools.sort(Comparator.comparingInt(tool -> tool.descriptor().order()));
        return new ToolRouter(tools);
    }
}
