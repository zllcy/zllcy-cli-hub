package com.zllcy.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * 配置的读写（{@link Config} 是纯值对象，碰文件的事都在这里）。
 * <p>
 * 两层，后者覆盖前者：{@link SettingsSchema} 里通过 {@link SettingField#defaultValue()} 声明的内置默认值，
 * 叠一份用户目录下的系统配置文件（{@code ~/.zllcy-cli-hub/config.json}，可用 {@code -Dzllcy.home} 改根目录）；
 * 「配置」对话框改的是第二层，升级或替换程序目录不会丢。默认值定义在代码里，资源目录不放配置模板。
 * <p>
 * 文件统一为 JSON 对象：键就是配置项 key，值全部按字符串读写。
 *
 * @author zllcy
 */
public final class ConfigStore {

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final TypeReference<LinkedHashMap<String, String>> STRING_MAP =
            new TypeReference<>() {
            };

    /** 保存结果，调用方据此决定跟用户说什么 */
    public enum Outcome {
        /** 与现有文件内容完全相同，一个字节都没写 */
        UNCHANGED,
        /** 已写入 */
        WRITTEN
    }

    private final Path localFile;
    private final SettingsSchema schema;

    /**
     * 指定覆盖文件位置与配置项定义；自检用它指向临时目录，不碰用户目录下真正的系统配置。
     */
    public ConfigStore(Path localFile, SettingsSchema schema) {
        this.localFile = localFile.toAbsolutePath().normalize();
        this.schema = Objects.requireNonNull(schema, "schema");
    }

    /** 覆盖文件的绝对路径；对话框会显示它，让用户知道改的东西写到哪去了 */
    public Path localPath() {
        return localFile;
    }

    public SettingsSchema schema() {
        return schema;
    }

    /** schema 声明的内置默认值；下载目录为空时会按当前用户目录补上具体默认路径，界面直接显示它 */
    public Properties base() {
        Properties props = new Properties();
        for (SettingField field : schema.fields()) {
            props.setProperty(field.key(), field.defaultValue());
        }
        if (props.getProperty("download.dir", "").trim().isEmpty()) {
            props.setProperty("download.dir", defaultDownloadDir());
        }
        return props;
    }

    /** 当前用户的默认下载目录；用正斜杠，和配置文件里的路径写法一致 */
    static String defaultDownloadDir() {
        String home = System.getProperty("user.home", ".");
        return Paths.get(home, "Downloads", "zllcy-cli-hub")
                .toAbsolutePath().normalize().toString().replace('\\', '/');
    }

    /** 本地覆盖文件的内容；不存在就是空的，不算错误 */
    public Properties local() {
        Properties props = new Properties();
        if (!Files.isRegularFile(localFile)) {
            return props;
        }
        try {
            String text = stripBom(Files.readString(localFile, StandardCharsets.UTF_8));
            props.putAll(parseMap(text, localFile.toString()));
        } catch (IOException e) {
            throw new IllegalStateException("读取 " + localFile + " 失败: " + e.getMessage(), e);
        }
        return props;
    }

    /** 读取 JSON 配置对象；空文件视为没有配置项，格式不对时抛带路径的 IllegalStateException */
    private static Map<String, String> parseMap(String text, String source) {
        if (text.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = JSON.readValue(text, STRING_MAP);
            Map<String, String> result = new LinkedHashMap<>();
            if (parsed != null) {
                parsed.forEach((key, value) -> result.put(key, value == null ? "" : value));
            }
            return result;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("读取 " + source + " 失败: JSON 格式不正确（"
                    + e.getOriginalMessage() + "）", e);
        }
    }

    /** 去掉 UTF-8 BOM。记事本存 UTF-8 会带上它，部分 JSON 解析器会把它当成非法字符 */
    private static String stripBom(String text) {
        // 用码点而不是 Unicode 转义：转义在词法分析之前就被处理掉，注释里也躲不过
        return !text.isEmpty() && text.charAt(0) == (char) 0xFEFF
                ? text.substring(1) : text;
    }

    /** 真正生效的值：本地覆盖文件盖在内置默认值上面 */
    public Properties effective() {
        Properties merged = new Properties();
        merged.putAll(base());
        merged.putAll(local());
        return merged;
    }

    /**
     * 保存：每次点击保存都写入完整配置——schema 声明的全部配置项都落盘，
     * 不认识的键原样保留；文件内容没变就一个字节都不动。
     *
     * @param edited 完整的一份配置，空串表示这一项的值就是空串
     */
    public Outcome save(Properties edited) throws IOException {
        Properties local = local();
        Properties next = normalize(edited, local);
        if (next.equals(local)) {
            return Outcome.UNCHANGED;
        }
        writeAtomically(render(next));
        return Outcome.WRITTEN;
    }

    /**
     * 规整成「应该写进文件的样子」：认得的键全部写入，不认识的键原样保留。
     *
     * @param values    要写的值，<b>必须完整</b>（键表里的项一个不少）；缺项会被当成空值
     * @param carryOver 外来键从哪里搬，<b>必须是现有的本地文件</b>，不能是 {@code values}
     */
    private Properties normalize(Properties values, Properties carryOver) {
        Properties result = new Properties();
        List<String> known = schema.keys();

        for (String name : carryOver.stringPropertyNames()) {
            if (!known.contains(name)) {
                result.setProperty(name, carryOver.getProperty(name));
            }
        }

        for (String key : known) {
            result.setProperty(key, text(values, key));
        }
        return result;
    }

    /** 先写临时文件再改名：写到一半崩了，不会留下一个下次启动要读的残缺文件 */
    private void writeAtomically(String text) throws IOException {
        // 首次保存时用户目录下的 .zllcy-cli-hub 可能还不存在
        Path parent = localFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = localFile.resolveSibling(localFile.getFileName() + ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            try {
                Files.move(temp, localFile,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // 少数文件系统（部分网络盘）不支持原子改名，退化成普通覆盖
                Files.move(temp, localFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * 输出 JSON：先按 schema 的分组顺序写全部配置项，再按字典序写外来键；
     * JSON 负责转义反斜杠、引号和控制字符，Windows 路径原样存进去也读得回来。
     */
    private String render(Properties values) throws IOException {
        Map<String, String> ordered = new LinkedHashMap<>();
        for (SettingSection section : schema.sections()) {
            for (SettingField field : section.fields()) {
                if (values.containsKey(field.key())) {
                    ordered.put(field.key(), values.getProperty(field.key(), ""));
                }
            }
        }

        List<String> known = schema.keys();
        List<String> others = new ArrayList<>();
        for (String name : values.stringPropertyNames()) {
            if (!known.contains(name)) {
                others.add(name);
            }
        }
        if (!others.isEmpty()) {
            Collections.sort(others);
            for (String name : others) {
                ordered.put(name, values.getProperty(name, ""));
            }
        }
        return JSON.writeValueAsString(ordered) + "\n";
    }

    /** 与 Config 读取时的 trim 对齐：存进去什么样读出来什么样 */
    private static String text(Properties props, String key) {
        String value = props.getProperty(key);
        return value == null ? "" : value.trim();
    }
}
