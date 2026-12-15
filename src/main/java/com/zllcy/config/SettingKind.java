package com.zllcy.config;

/**
 * 配置项在界面上的控件类型。工具通过 {@link SettingField} 声明自己的配置项，
 * 配置对话框据此生成表单，核心代码不需要为每个工具单独写界面。
 *
 * @author zllcy
 */
public enum SettingKind {

    /** 普通文本 */
    TEXT,

    /** 文件路径 */
    FILE,

    /** 目录路径 */
    DIR,

    /** 字符集名，可编辑下拉框 */
    CHARSET
}
