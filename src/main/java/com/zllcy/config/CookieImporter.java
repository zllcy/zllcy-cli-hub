package com.zllcy.config;

import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static java.nio.file.StandardWatchEventKinds.*;

/** 将下载目录中的 Netscape 导出按站点写入受管文件。 */
public final class CookieImporter implements AutoCloseable {
    private static final Pattern DOWNLOAD = Pattern.compile("(?i)cookies(?: \\(\\d+\\))?\\.txt");
    private final Path downloads;
    private final Consumer<String> log;
    private Thread worker;

    public CookieImporter(Consumer<String> log) {
        this(log, System.getProperty("zllcy.home", "").isBlank()
                ? Path.of(System.getProperty("user.home"), "Downloads") : AppPaths.home().resolve("Downloads"));
    }

    CookieImporter(Consumer<String> log, Path downloads) {
        this.log = log;
        this.downloads = downloads;
    }

    public synchronized void configure(Config config) {
        close();
        worker = Thread.startVirtualThread(() -> watch(config));
    }

    @Override
    public synchronized void close() {
        if (worker != null) worker.interrupt();
        worker = null;
    }

    private void watch(Config config) {
        try (WatchService service = downloads.getFileSystem().newWatchService()) {
            downloads.register(service, ENTRY_CREATE, ENTRY_MODIFY);
            log.accept("[Cookies] 正在监听 " + downloads);
            Map<Path, Long> pending = new LinkedHashMap<>();
            // 浏览器可能连续发出创建、改名、写入事件，等文件稳定后按顺序导入。
            while (!Thread.currentThread().isInterrupted()) {
                WatchKey key = pending.isEmpty() ? service.take() : service.poll(250, TimeUnit.MILLISECONDS);
                if (key != null) {
                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == OVERFLOW) {
                            log.accept("[Cookies] 目录变化过多，请重新导出");
                        } else if (event.context() instanceof Path name && DOWNLOAD.matcher(name.toString()).matches()) {
                            Path file = downloads.resolve(name);
                            pending.remove(file);
                            pending.put(file, System.nanoTime());
                        }
                    }
                    if (!key.reset()) throw new IOException();
                }
                var it = pending.entrySet().iterator();
                while (it.hasNext()) {
                    var entry = it.next();
                    if (System.nanoTime() - entry.getValue() < TimeUnit.SECONDS.toNanos(1)) break;
                    it.remove();
                    try {
                        importFile(entry.getKey(), config);
                    } catch (IOException | IllegalArgumentException e) {
                        log.accept("[Cookies] 导入失败，请检查文件格式、大小及目录权限");
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            log.accept("[Cookies] 监听已停止，请检查目录并重新保存配置");
        }
    }

    void importFile(Path source, Config config) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.size(source) > 16 * 1024 * 1024) throw new IOException();
        List<String> lines = Files.readAllLines(source);
        if (lines.isEmpty() || !lines.getFirst().replaceFirst("^\uFEFF", "").startsWith("# Netscape HTTP Cookie File")) {
            throw new IOException();
        }
        Map<String, List<String>> sites = Map.of("youtube", new ArrayList<>(), "bilibili", new ArrayList<>());
        long now = Instant.now().getEpochSecond();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#") && !line.startsWith("#HttpOnly_")) continue;
            String[] fields = line.replaceFirst("^#HttpOnly_", "").split("\t", -1);
            String host = fields[0].toLowerCase(Locale.ROOT);
            for (var site : sites.entrySet()) {
                String domain = site.getKey() + ".com";
                if (!host.equals(domain) && !host.endsWith("." + domain)) continue;
                if (fields.length != 7 || !fields[1].matches("TRUE|FALSE") || !fields[2].startsWith("/")
                        || !fields[3].matches("TRUE|FALSE") || fields[5].isBlank()) throw new IOException();
                long expiry = fields[4].isEmpty() ? 0 : Long.parseLong(fields[4]);
                if (expiry == 0 || expiry > now) site.getValue().add(line);
            }
        }
        boolean updated = false;
        for (var site : sites.entrySet()) {
            String id = site.getKey();
            Path target = AppPaths.cookiesDir().resolve("cookies-" + id + ".txt");
            if (site.getValue().isEmpty() || !target.equals(config.path("ytdlp.cookies." + id))) continue;
            Files.createDirectories(target.getParent());
            Path temp = Files.createTempFile(target.getParent(), "import-", ".tmp");
            try {
                site.getValue().addFirst("# Netscape HTTP Cookie File");
                Files.write(temp, site.getValue());
                if (Thread.currentThread().isInterrupted()) return;
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                log.accept("[Cookies] 已更新 " + (id.equals("youtube") ? "YouTube" : "B 站"));
                updated = true;
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        if (!updated) log.accept("[Cookies] 没有可导入的站点记录，请检查导出内容和受管路径");
    }
}
