package com.zllcy.update;

import java.util.Objects;

/**
 * 更新检查/安装依赖的外部能力：网络传输与本地版本读取。
 *
 * @author zllcy
 */
public record UpdateEnvironment(UpdateTransport transport, VersionProbe versions) {

    public UpdateEnvironment {
        Objects.requireNonNull(transport, "transport");
        Objects.requireNonNull(versions, "versions");
    }

    /** 正式环境：真实 HTTP + 真实进程 */
    public static UpdateEnvironment standard() {
        return new UpdateEnvironment(new HttpUpdateTransport(), new ProcessVersionProbe());
    }
}
