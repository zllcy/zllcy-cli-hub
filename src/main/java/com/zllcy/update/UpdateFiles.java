package com.zllcy.update;

import com.zllcy.config.Config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 更新流程共用的小工具：带进度节流的下载、把压缩包直接解压到目标目录、清理临时目录。
 *
 * @author zllcy
 */
final class UpdateFiles {

    private UpdateFiles() {
    }

    /** 下载到 target，按时间和百分比节流刷进度日志，避免大文件把日志区刷爆 */
    static void download(UpdateTransport transport, String url, Config config, Path target,
                         String name, Consumer<String> log) throws IOException {
        log.accept("[更新] 正在下载 " + name + "：" + url);
        long[] lastLog = {System.currentTimeMillis()};
        transport.download(url, config, target, (downloaded, total) -> {
            long now = System.currentTimeMillis();
            boolean finished = total > 0 && downloaded >= total;
            if (!finished && now - lastLog[0] < 800) {
                return;
            }
            lastLog[0] = now;
            if (total > 0) {
                int percent = (int) Math.min(100L, downloaded * 100L / total);
                log.accept("[更新] " + name + " 下载进度 " + percent + "%（"
                        + formatSize(downloaded) + " / " + formatSize(total) + "）");
            } else {
                log.accept("[更新] " + name + " 已下载 " + formatSize(downloaded));
            }
        });
        log.accept("[更新] " + name + " 下载完成（" + formatSize(Files.size(target)) + "）");
    }

    /**
     * 把整个 zip 直接解压到 targetDir，保留压缩包内的目录结构。
     * <p>
     * 会校验每个 entry 的落地路径仍在 targetDir 下，防止压缩包里的 {@code ../} 写到外面。
     */
    static void extractAll(Path zip, Path targetDir) throws IOException {
        Path root = prepareRoot(targetDir);
        try (ZipFile zipFile = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                writeEntry(zipFile, entry, root, entry.getName().replace('\\', '/'));
            }
        }
    }

    /**
     * 只解压压缩包里某个目录下的全部文件，并把该目录当作目标根（例如 gyan ffmpeg 包里的
     * {@code ffmpeg-x.y-essentials_build/bin/} 整体解压到 ~/.zllcy-cli-hub/tools/ffmpeg）。
     */
    static void extractDirectory(Path zip, Path targetDir, String entryPrefix) throws IOException {
        Path root = prepareRoot(targetDir);
        try (ZipFile zipFile = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                if (!name.startsWith(entryPrefix)) {
                    continue;
                }
                String relative = name.substring(entryPrefix.length());
                if (relative.isEmpty()) {
                    continue;
                }
                writeEntry(zipFile, entry, root, relative);
            }
        }
    }

    /**
     * 找出同时包含 required 里所有文件名的那个目录前缀（以 / 结尾；压缩包根目录返回空串）。
     * 不求值、不解压，只读 zip 目录。
     */
    static String findDirectoryPrefix(Path zip, List<String> required) throws IOException {
        Map<String, String> located = new LinkedHashMap<>();
        try (ZipFile zipFile = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String path = entry.getName().replace('\\', '/');
                String base = baseName(path);
                for (String name : required) {
                    if (!located.containsKey(name) && base.equalsIgnoreCase(name)) {
                        int slash = path.lastIndexOf('/');
                        located.put(name, slash < 0 ? "" : path.substring(0, slash + 1));
                    }
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (String name : required) {
            if (!located.containsKey(name)) {
                if (missing.length() > 0) {
                    missing.append('、');
                }
                missing.append(name);
            }
        }
        if (missing.length() > 0) {
            throw new IOException("压缩包里缺少 " + missing + "：" + zip.getFileName());
        }
        Set<String> prefixes = new LinkedHashSet<>(located.values());
        if (prefixes.size() > 1) {
            throw new IOException("压缩包里 " + String.join("、", required) + " 不在同一目录："
                    + zip.getFileName());
        }
        return prefixes.iterator().next();
    }

    private static Path prepareRoot(Path targetDir) throws IOException {
        if (Files.exists(targetDir) && !Files.isDirectory(targetDir)) {
            throw new IOException("目标位置被同名文件占着，先把它删掉：" + targetDir);
        }
        Path root = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(root);
        return root;
    }

    private static void writeEntry(ZipFile zip, ZipEntry entry, Path root, String relative)
            throws IOException {
        if (relative.startsWith("/") || relative.matches("^[A-Za-z]:.*")) {
            throw new IOException("压缩包包含非法路径：" + entry.getName());
        }
        Path output = root.resolve(relative).normalize();
        if (!output.startsWith(root) || output.equals(root)) {
            throw new IOException("压缩包包含非法路径：" + entry.getName());
        }
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (InputStream in = zip.getInputStream(entry);
             OutputStream out = Files.newOutputStream(output,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            in.transferTo(out);
        }
    }

    private static String baseName(String entryName) {
        String normalized = entryName.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响更新结果（系统临时目录迟早会回收）
                }
            });
        } catch (IOException ignored) {
            // 同上
        }
    }
}
