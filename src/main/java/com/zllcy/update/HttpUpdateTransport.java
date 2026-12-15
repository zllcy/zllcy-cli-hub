package com.zllcy.update;

import com.zllcy.config.Config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/**
 * 基于 {@link HttpURLConnection} 的更新传输实现。
 * <p>
 * 手动跟随重定向（GitHub 下载会跳到另一个域名，gyan.dev 会 303 到带版本号的包），
 * 并按配置里的 {@code proxy.url} 走代理：支持 http/https 与 socks5。
 *
 * @author zllcy
 */
public final class HttpUpdateTransport implements UpdateTransport {

    private static final String USER_AGENT = "zllcy-cli-hub/1.0";
    private static final int MAX_REDIRECTS = 5;

    @Override
    public String getText(String url, Config config) throws IOException {
        HttpURLConnection connection = open(url, config, 10_000, 20_000);
        try (InputStream in = connection.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    @Override
    public void download(String url, Config config, Path target, DownloadProgress progress)
            throws IOException {
        HttpURLConnection connection = open(url, config, 15_000, 60_000);
        try (InputStream in = connection.getInputStream()) {
            long total = connection.getContentLengthLong();
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(target,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                byte[] buffer = new byte[64 * 1024];
                long downloaded = 0;
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    if (read == 0) {
                        continue;
                    }
                    out.write(buffer, 0, read);
                    downloaded += read;
                    if (progress != null) {
                        progress.onProgress(downloaded, total);
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String url, Config config, int connectTimeout,
                                          int readTimeout) throws IOException {
        String current = url;
        Proxy proxy = proxyFor(config);
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            HttpURLConnection connection = (HttpURLConnection) URI.create(current).toURL()
                    .openConnection(proxy);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(connectTimeout);
            connection.setReadTimeout(readTimeout);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            if (current.contains("api.github.com")) {
                connection.setRequestProperty("Accept", "application/vnd.github+json");
            }
            int code = connection.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("HTTP " + code + " 重定向缺少 Location：" + current);
                }
                current = URI.create(current).resolve(location).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                String detail = readError(connection);
                connection.disconnect();
                throw new IOException("HTTP " + code + (detail.isEmpty() ? "" : "：" + detail));
            }
            return connection;
        }
        throw new IOException("重定向次数过多：" + url);
    }

    private static String readError(HttpURLConnection connection) {
        InputStream error = connection.getErrorStream();
        if (error == null) {
            return "";
        }
        try (InputStream in = error) {
            byte[] bytes = in.readNBytes(300);
            return new String(bytes, StandardCharsets.UTF_8).replaceAll("\\s+", " ").trim();
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * 把配置里的代理地址转换成 {@link Proxy}；留空或解析不了就直连。
     * 包内可见便于自检，不真正发请求。
     */
    static Proxy proxyFor(Config config) {
        String raw = config.text("proxy.url");
        if (raw == null || raw.isBlank()) {
            return Proxy.NO_PROXY;
        }
        try {
            String normalized = raw.contains("://") ? raw : "http://" + raw;
            URI uri = URI.create(normalized);
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return Proxy.NO_PROXY;
            }
            String scheme = uri.getScheme() == null ? "http" : uri.getScheme().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            Proxy.Type type;
            if (scheme.startsWith("socks")) {
                type = Proxy.Type.SOCKS;
                if (port < 0) {
                    port = 1080;
                }
            } else if (scheme.equals("http") || scheme.equals("https")) {
                type = Proxy.Type.HTTP;
                if (port < 0) {
                    port = 80;
                }
            } else {
                return Proxy.NO_PROXY;
            }
            return new Proxy(type, new InetSocketAddress(host, port));
        } catch (RuntimeException e) {
            return Proxy.NO_PROXY;
        }
    }
}
