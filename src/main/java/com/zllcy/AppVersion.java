package com.zllcy;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * 应用版本号。唯一来源是 {@code pom.xml} 的 {@code <version>}，
 * 构建时由 Maven 资源过滤写入 {@code version.properties}，这里只负责读取。
 *
 * @author zllcy
 */
public final class AppVersion {

    /** 当前版本号，例如 {@code 1.0.0}；未经过 Maven 构建时回退为 {@code dev} */
    public static final String VALUE = load();

    private AppVersion() {
    }

    private static String load() {
        try (InputStream in = AppVersion.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String version = props.getProperty("app.version", "").trim();
                if (!version.isEmpty()) {
                    return version;
                }
            }
        } catch (IOException ignored) {
            // 读不到就按开发版本显示，不影响启动
        }
        return "dev";
    }
}
