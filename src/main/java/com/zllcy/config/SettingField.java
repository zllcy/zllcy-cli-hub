package com.zllcy.config;

import java.util.Objects;

/**
 * 一个配置项的定义。工具在 {@link com.zllcy.tool.ToolProvider#settings()} 里返回这些定义，
 * 配置对话框会按分组自动生成表单；{@link #managed()} 非空时这一行显示为上传框，
 * 而不是普通输入框。
 *
 * @param key     真正的配置键（与 config.properties 里的键一致）
 * @param label   界面标签
 * @param hint    标签下方的说明
 * @param kind    控件类型
 * @param managed 受管文件规则；null 表示普通配置项
 * @author zllcy
 */
public record SettingField(String key, String label, String hint, SettingKind kind, ManagedSpec managed) {

    public SettingField {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(label, "label");
        hint = hint == null ? "" : hint;
        Objects.requireNonNull(kind, "kind");
        if (managed != null && kind != SettingKind.FILE && kind != SettingKind.DIR) {
            throw new IllegalArgumentException("只有 FILE / DIR 类型的配置项可以设置 managed: " + key);
        }
    }

    public boolean isManaged() {
        return managed != null;
    }

    public static SettingField text(String key, String label, String hint) {
        return new SettingField(key, label, hint, SettingKind.TEXT, null);
    }

    public static SettingField file(String key, String label, String hint) {
        return new SettingField(key, label, hint, SettingKind.FILE, null);
    }

    public static SettingField dir(String key, String label, String hint) {
        return new SettingField(key, label, hint, SettingKind.DIR, null);
    }

    public static SettingField charset(String key, String label, String hint) {
        return new SettingField(key, label, hint, SettingKind.CHARSET, null);
    }

    /** 受管的单文件项：界面是上传框，拖入或选择文件会复制到 {@code path} */
    public static SettingField managedFile(String key, String label, String hint,
                                           String path, String what) {
        return new SettingField(key, label, hint, SettingKind.FILE, ManagedSpec.file(path, what));
    }

    /** 受管的目录型项：一次上传需凑齐 {@code contents} 里的文件，复制到目录 {@code path} */
    public static SettingField managedDir(String key, String label, String hint,
                                          String path, String what, String... contents) {
        return new SettingField(key, label, hint, SettingKind.DIR,
                ManagedSpec.directory(path, what, contents));
    }
}
