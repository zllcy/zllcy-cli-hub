package com.zllcy.config;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * 配置快照，构造后状态不再变，交给各个工具共用。
 * <p>
 * 它只知道怎么解释配置值（文本、路径、字符集），不硬编码具体工具的键：
 * 工具按自己的键来读，新增工具不需要改这个类。「从哪读、怎么写」在 {@link ConfigStore}，
 * 配置项定义在 {@link SettingsSchema}。
 *
 * @author zllcy
 */
public final class Config {

    private static final Charset DEFAULT_OUTPUT_CHARSET = StandardCharsets.UTF_8;

    private final Properties props;
    private final SettingsSchema schema;
    private final Map<String, Charset> charsets;
    private final List<String> warnings;

    /**
     * 用给定属性和配置项定义构造。字符集项在构造时统一校验，坏值退回 UTF-8 并攒进
     * {@link #warnings()}，由加载方送到用户看得见的地方。
     */
    public Config(Properties props, SettingsSchema schema) {
        Objects.requireNonNull(props, "props");
        Objects.requireNonNull(schema, "schema");

        Properties copy = new Properties();
        copy.putAll(props);
        this.props = copy;
        this.schema = schema;

        List<String> warnings = new ArrayList<>();
        Map<String, Charset> resolved = new HashMap<>();
        for (SettingField field : schema.fields()) {
            if (field.kind() != SettingKind.CHARSET) {
                continue;
            }
            String value = text(field.key());
            if (value == null || value.isEmpty()) {
                resolved.put(field.key(), DEFAULT_OUTPUT_CHARSET);
                continue;
            }
            try {
                resolved.put(field.key(), Charset.forName(value));
            } catch (IllegalArgumentException e) {
                warnings.add("[警告] " + field.key() + " 的值 " + value
                        + " 不是有效字符集，改用 " + DEFAULT_OUTPUT_CHARSET.name());
                resolved.put(field.key(), DEFAULT_OUTPUT_CHARSET);
            }
        }
        this.charsets = Map.copyOf(resolved);
        this.warnings = List.copyOf(warnings);
    }

    public static Config load(ConfigStore store) {
        return new Config(store.effective(), store.schema());
    }

    /**
     * 加载时攒下来的问题（目前只有字符集配错）。这里不打印：Config 不知道自己在哪个线程上被建，
     * 由加载方负责送到用户看得见的地方（界面会写进日志区）。
     */
    public List<String> warnings() {
        return warnings;
    }

    /** 原始文本值，已 trim；未配置返回 null */
    public String text(String key) {
        String value = props.getProperty(key);
        return value == null ? null : value.trim();
    }

    /** 文本值，空或未配置时返回 fallback */
    public String textOr(String key, String fallback) {
        String value = text(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    /**
     * 路径值：空或未配置返回 null（表示关闭这一项）。普通配置项的相对路径按启动目录解析；
     * 受管文件项（如 cookies）的相对路径按用户数据目录 {@code ~/.zllcy-cli-hub} 解析。
     */
    public Path path(String key) {
        String value = text(key);
        if (value == null || value.isEmpty()) {
            return null;
        }
        SettingField field = schema.field(key);
        if (field != null && field.isManaged()) {
            return AppPaths.resolveHome(value);
        }
        return Paths.get(value).toAbsolutePath().normalize();
    }

    /**
     * 字符集值：在 schema 里声明为 {@link SettingKind#CHARSET} 的键返回构造时校验过的结果
     * （坏值已退回 UTF-8）；未声明的键按普通值现解析，空则返回 UTF-8。
     */
    public Charset charset(String key) {
        Charset resolved = charsets.get(key);
        if (resolved != null) {
            return resolved;
        }
        String value = text(key);
        if (value == null || value.isEmpty()) {
            return DEFAULT_OUTPUT_CHARSET;
        }
        try {
            return Charset.forName(value);
        } catch (IllegalArgumentException e) {
            return DEFAULT_OUTPUT_CHARSET;
        }
    }
}
