package com.zllcy;

import com.zllcy.config.Config;
import com.zllcy.config.ConfigStore;
import com.zllcy.config.SettingsSchema;
import com.zllcy.tool.ToolRegistry;
import com.zllcy.tool.ToolRouter;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * 应用启动时装配好的核心对象：工具注册表、配置定义、配置读写、当前配置快照和工具路由。
 * 图形界面启动时装配一次；测试可以注入自己的 {@link ToolRegistry} 或临时配置文件。
 *
 * @author zllcy
 */
public final class AppContext {

    private static final String LOCAL_CONFIG = "config.properties";

    private final ToolRegistry registry;
    private final ConfigStore store;
    private Config config;
    private ToolRouter router;

    public AppContext(ToolRegistry registry, ConfigStore store) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.store = Objects.requireNonNull(store, "store");
        reload();
    }

    /** 正式启动：ServiceLoader 发现工具，读写工作目录下的 config.properties */
    public static AppContext standard() {
        ToolRegistry registry = ToolRegistry.load();
        SettingsSchema schema = SettingsSchema.of(registry.settings());
        ConfigStore store = new ConfigStore(Paths.get(LOCAL_CONFIG), schema);
        return new AppContext(registry, store);
    }

    /** 自检用：指定工具注册表和覆盖文件位置 */
    public static AppContext create(ToolRegistry registry, Path localConfigFile) {
        SettingsSchema schema = SettingsSchema.of(registry.settings());
        return new AppContext(registry, new ConfigStore(localConfigFile, schema));
    }

    public ToolRegistry registry() {
        return registry;
    }

    public ConfigStore store() {
        return store;
    }

    public Config config() {
        return config;
    }

    public ToolRouter router() {
        return router;
    }

    /**
     * 从 store 重新读取配置并重建工具路由（配置对话框保存后调用）。
     * 重新读文件而不是在内存里拼：各处都从文件重新解释，不会出现两份状态。
     */
    public Config reload() {
        Config loaded = Config.load(store);
        this.config = loaded;
        this.router = registry.createRouter(loaded);
        return loaded;
    }
}
