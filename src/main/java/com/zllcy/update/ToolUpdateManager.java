package com.zllcy.update;

import com.zllcy.config.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 汇总所有工具声明的更新器，统一检查并执行更新。
 * <p>
 * 单个工具检查失败只记为该项 FAILED，不影响其它工具继续检查/更新。
 *
 * @author zllcy
 */
public final class ToolUpdateManager {

    private final List<ToolUpdater> updaters;
    private final Map<String, ToolUpdater> byId;
    private final UpdateEnvironment env;

    public ToolUpdateManager(List<ToolUpdater> updaters) {
        this(updaters, UpdateEnvironment.standard());
    }

    public ToolUpdateManager(List<ToolUpdater> updaters, UpdateEnvironment env) {
        this.updaters = List.copyOf(Objects.requireNonNull(updaters, "updaters"));
        this.env = Objects.requireNonNull(env, "env");
        Set<String> ids = new HashSet<>();
        Map<String, ToolUpdater> map = new LinkedHashMap<>();
        for (ToolUpdater updater : this.updaters) {
            if (!ids.add(updater.id())) {
                throw new IllegalStateException("工具更新器 id 重复: " + updater.id());
            }
            map.put(updater.id(), updater);
        }
        this.byId = Map.copyOf(map);
    }

    public List<ToolUpdater> updaters() {
        return updaters;
    }

    /** 逐个检查，不抛异常；每项失败原因收进对应的 FAILED 状态 */
    public List<UpdateStatus> checkAll(Config config) {
        List<UpdateStatus> results = new ArrayList<>();
        for (ToolUpdater updater : updaters) {
            try {
                results.add(updater.check(config, env));
            } catch (Exception e) {
                results.add(UpdateStatus.failed(updater.id(), updater.name(), describe(e)));
            }
        }
        return List.copyOf(results);
    }

    /** 按检查结果安装更新；失败抛出带原因的 Exception */
    public void update(UpdateStatus status, Config config, Consumer<String> log) throws Exception {
        Objects.requireNonNull(status, "status");
        ToolUpdater updater = byId.get(status.id());
        if (updater == null) {
            throw new IOException("未知工具更新器: " + status.id());
        }
        if (!status.updateAvailable()) {
            throw new IOException(status.name() + " 没有可用更新");
        }
        updater.install(status, config, env, log == null ? line -> { } : log);
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message;
    }
}
