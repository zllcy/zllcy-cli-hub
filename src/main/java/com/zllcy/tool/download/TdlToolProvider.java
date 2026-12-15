package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolProvider;

import java.util.List;

/**
 * 注册 tdl 工具及其配置项。
 *
 * @author zllcy
 */
public final class TdlToolProvider implements ToolProvider {

    private static final List<SettingSection> SETTINGS = List.of(
            SettingSection.of("tdl",
                    SettingField.managedFile("tdl.path", "tdl.exe",
                            "下载 Telegram 链接用的可执行文件；拖进框里或点框选择＝更新 bin/ 下这份",
                            "bin/tdl.exe", "tdl.exe"),
                    SettingField.charset("tdl.charset", "tdl 输出编码",
                            "tdl 是 Go 程序，一般保持 UTF-8")));

    @Override
    public List<SettingSection> settings() {
        return SETTINGS;
    }

    @Override
    public List<Tool> create(Config config) {
        return List.of(new TdlTool(config));
    }
}
