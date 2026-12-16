package com.zllcy.config;

import java.nio.file.Path;

/**
 * 应用系统配置的本地存放位置，统一放在用户目录下，升级或替换程序目录不会丢失。
 * 开发或自检时可通过系统属性 {@code zllcy.home} 覆盖。
 *
 * @author zllcy
 */
public final class AppPaths {

    private static final String HOME_PROPERTY = "zllcy.home";
    private static final String HOME_DIR = ".zllcy-cli-hub";
    private static final String CONFIG_FILE = "config.json";
    private static final String COOKIES_DIR = "cookies";

    private AppPaths() {
    }

    /** 用户目录下的应用数据根目录；系统属性 zllcy.home 非空时优先使用它 */
    public static Path home() {
        String override = System.getProperty(HOME_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Path.of(override).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("user.home"), HOME_DIR);
    }

    /** 系统配置覆盖文件：~/.zllcy-cli-hub/config.json */
    public static Path configFile() {
        return home().resolve(CONFIG_FILE);
    }

    /** 用户目录下的 cookies 目录：~/.zllcy-cli-hub/cookies */
    public static Path cookiesDir() {
        return home().resolve(COOKIES_DIR);
    }

    /**
     * 解析用户数据目录下的路径：绝对路径原样规整，相对路径以 {@link #home()} 为基准。
     * 受管文件（cookies 等）的配置值与上传目标都用这个规则。
     */
    public static Path resolveHome(String value) {
        Path path = Path.of(value);
        return (path.isAbsolute() ? path : home().resolve(path)).normalize();
    }
}
