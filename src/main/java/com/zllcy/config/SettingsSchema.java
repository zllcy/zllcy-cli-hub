package com.zllcy.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 全部配置项的定义：内置通用项 + 各工具通过 {@link com.zllcy.tool.ToolProvider} 声明的项。
 * <p>
 * 配置对话框、{@link Config} 的字符集校验、{@link ConfigStore} 的写盘顺序都从这里取键，
 * 新增工具时只要在 provider 里声明设置，不用改核心代码。
 *
 * @author zllcy
 */
public final class SettingsSchema {

    /** 与具体工具无关的通用配置项 */
    public static final List<SettingSection> GLOBAL_SECTIONS = List.of(
            SettingSection.of("网络",
                    SettingField.text("proxy.url", "代理地址",
                                    "留空不使用代理，例：socks5://localhost:7897")
                            .withDefault("socks5://localhost:7897")),
            SettingSection.of("通用",
                    SettingField.dir("download.dir", "下载目录",
                            "默认 ~/Downloads/zllcy-cli-hub"),
                    SettingField.text("output.template", "文件名模板",
                                    "变量：%(title)s 标题、%(id)s ID、%(ext)s 扩展名")
                            .withDefault("%(title)s [%(id)s].%(ext)s")));

    private final List<SettingSection> sections;
    private final List<SettingField> fields;
    private final List<String> keys;
    private final Map<String, SettingField> fieldByKey;

    private SettingsSchema(List<SettingSection> sections) {
        this.sections = List.copyOf(sections);
        List<SettingField> all = new ArrayList<>();
        Map<String, SettingField> byKey = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (SettingSection section : this.sections) {
            for (SettingField field : section.fields()) {
                if (!seen.add(field.key())) {
                    throw new IllegalStateException("配置键重复声明: " + field.key());
                }
                all.add(field);
                byKey.put(field.key(), field);
            }
        }
        this.fields = List.copyOf(all);
        this.keys = List.copyOf(all.stream().map(SettingField::key).toList());
        this.fieldByKey = Collections.unmodifiableMap(byKey);
    }

    /** 组合通用分组与工具分组 */
    public static SettingsSchema of(List<SettingSection> toolSections) {
        Objects.requireNonNull(toolSections, "toolSections");
        List<SettingSection> all = new ArrayList<>(GLOBAL_SECTIONS);
        all.addAll(toolSections);
        return new SettingsSchema(all);
    }

    public List<SettingSection> sections() {
        return sections;
    }

    public List<SettingField> fields() {
        return fields;
    }

    public List<String> keys() {
        return keys;
    }

    /** 按配置键取定义；未知键返回 null */
    public SettingField field(String key) {
        return fieldByKey.get(key);
    }
}
