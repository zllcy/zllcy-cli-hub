package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.config.SettingField;
import com.zllcy.config.SettingSection;
import com.zllcy.tool.Tool;
import com.zllcy.tool.ToolPaths;
import com.zllcy.tool.ToolProvider;
import com.zllcy.update.GitHubReleaseUpdater;
import com.zllcy.update.ToolUpdater;
import com.zllcy.update.VersionParsers;

import java.util.List;

/**
 * 注册 tdl 工具及其配置项。可执行文件固定在用户目录 ~/.zllcy-cli-hub/tools/tdl/ 下，由「更新工具」维护。
 *
 * @author zllcy
 */
public final class TdlToolProvider implements ToolProvider {

    private static final List<SettingSection> SETTINGS = List.of(
            SettingSection.of("tdl",
                    SettingField.charset("tdl.charset", "tdl 输出编码",
                                    "一般保持 UTF-8")
                            .withDefault("UTF-8")));

    @Override
    public List<SettingSection> settings() {
        return SETTINGS;
    }

    private static final List<ToolUpdater> UPDATERS = List.of(
            new GitHubReleaseUpdater("tdl", "tdl", ToolPaths.TDL,
                    "iyear/tdl", "tdl_Windows_64bit.zip", List.of("version"),
                    lines -> VersionParsers.afterPrefix(lines, "Version:")));

    @Override
    public List<Tool> create(Config config) {
        return List.of(new TdlTool(config));
    }

    @Override
    public List<ToolUpdater> updaters() {
        return UPDATERS;
    }
}
