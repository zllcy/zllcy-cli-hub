package com.zllcy.config;

import java.util.List;
import java.util.Objects;

/**
 * 配置对话框里的一个分组；同时决定本地覆盖文件的写入顺序。
 *
 * @author zllcy
 */
public record SettingSection(String title, List<SettingField> fields) {

    public SettingSection {
        Objects.requireNonNull(title, "title");
        fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
    }

    public static SettingSection of(String title, SettingField... fields) {
        return new SettingSection(title, List.of(fields));
    }
}
