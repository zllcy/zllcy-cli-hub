package com.zllcy.update;

import com.zllcy.config.Config;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 更新检查与下载使用的网络访问接口。默认实现见 {@link HttpUpdateTransport}，
 * 测试可以替换成内存实现，避免访问外网。
 *
 * @author zllcy
 */
public interface UpdateTransport {

    /** 下载进度回调；total 小于 0 表示服务端没给 Content-Length */
    @FunctionalInterface
    interface DownloadProgress {
        void onProgress(long downloaded, long total);
    }

    /** 读取文本响应（GitHub API、版本文本接口等），跟随重定向 */
    String getText(String url, Config config) throws IOException;

    /** 把 url 下载到 target（覆盖写入），下载过程中回调进度 */
    void download(String url, Config config, Path target, DownloadProgress progress) throws IOException;
}
