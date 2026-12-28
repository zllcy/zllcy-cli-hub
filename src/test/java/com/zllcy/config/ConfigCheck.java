package com.zllcy.config;

import com.zllcy.tool.ToolRegistry;
import com.zllcy.tool.download.YtdlpTool;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 配置存读的自检。全程在临时目录里跑，一个字节都不会碰用户目录下真正的系统配置。
 * <p>
 * 重点盖「存下去再读回来还是不是原来那个值」——这类 bug 过几天才以「路径怎么不对了」的形式出现。
 *
 * @author zllcy
 */
public final class ConfigCheck {

    private static int passed;
    private static int failed;

    private ConfigCheck() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("zllcy-cli-hub-check");
        String previousHome = System.getProperty("zllcy.home");
        System.setProperty("zllcy.home", root.resolve("home").toString());
        try {
            // 每个用例一个独立目录：共用一个文件的话，前一个用例写进去的值会被后一个读到
            checkSchemaDefaults(tempDir(root, "schema"));
            checkRoundTrip(tempDir(root, "roundtrip"));
            checkPathSurvivesIntoConfig(tempDir(root, "path"));
            checkFullConfigIsSaved(tempDir(root, "full"));
            checkUnchangedFileIsNotRewritten(tempDir(root, "unchanged"));
            checkForeignKeysSurvive(tempDir(root, "foreign"));
            checkSaveDefaultsWritesFile(tempDir(root, "defaults"));
            checkBomStripped(tempDir(root, "bom"));
            checkCharsetWarningIsCollected(tempDir(root, "charset-warn"));
            checkCookieWarningGoesToCallback(tempDir(root, "cookies"));
            checkManagedUpload(tempDir(root, "managed-upload"));
            checkFfmpegUpload(tempDir(root, "ffmpeg-upload"));
            checkWarningsNeverReachStdout(tempDir(root, "silent"));
            checkDuplicateKeysRejected(tempDir(root, "duplicate"));
            checkJsonFormat(tempDir(root, "json-format"));
            checkAppPaths(tempDir(root, "app-paths"));
            checkCookieImport(tempDir(root, "exports"));
        } catch (IllegalStateException e) {
            // 配置构造失败后面每条都跑不下去；补一条收尾，免得打出一堆堆栈
            System.out.println("  FAIL  后续检查无法继续：" + e.getMessage());
            failed++;
        } finally {
            if (previousHome == null) {
                System.clearProperty("zllcy.home");
            } else {
                System.setProperty("zllcy.home", previousHome);
            }
            deleteRecursively(root);
        }

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 默认值全部来自代码里的 schema，不依赖资源模板；每个 key 都必须能取到内置默认值 */
    private static void checkCookieImport(Path dir) throws Exception {
        ConfigStore store = store(dir);
        Config config = Config.load(store);
        var events = new java.util.concurrent.LinkedBlockingQueue<String>();
        String header = "# Netscape HTTP Cookie File\n";
        String row = "\tTRUE\t/\tTRUE\t0\ttest\tfake\n";
        Path youtube = config.path("ytdlp.cookies.youtube");
        Path bili = config.path("ytdlp.cookies.bilibili");
        Path downloads = Files.createDirectory(dir.resolve("Downloads"));
        Files.writeString(downloads.resolve("cookies.txt"), header + ".youtube.com" + row);
        try (var importer = new CookieImporter(events::add, downloads)) {
            importer.configure(config);
            is("只监听下载目录", events.poll(5, java.util.concurrent.TimeUnit.SECONDS),
                    "[Cookies] 正在监听 " + downloads);
            ok("启动不导入旧文件也不提示", events.poll(2, java.util.concurrent.TimeUnit.SECONDS) == null
                    && Files.notExists(youtube));
            Files.writeString(downloads.resolve("cookies.txt"), header + ".youtube.com" + row.replace("fake", "new"));
            String overwrite = events.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            ok("覆盖原导出文件触发更新", overwrite != null && overwrite.contains("已更新 YouTube")
                    && Files.readString(youtube).contains("new"));
            Files.writeString(downloads.resolve("cookies (1).txt"), header + ".youtube.com" + row
                    + ".bilibili.com" + row + ".evilyoutube.com" + row);
            for (int i = 0; i < 2; i++) {
                String status = events.poll(5, java.util.concurrent.TimeUnit.SECONDS);
                ok("导入通知", status != null && status.contains("已更新"));
            }
            is("仅保留 YouTube", Files.readString(youtube).replace("\r", ""), header + ".youtube.com" + row);
            String original = Files.readString(bili);
            is("仅保留 B 站", original.replace("\r", ""), header + ".bilibili.com" + row);
            Files.writeString(AppPaths.cookiesDir().resolve("cookies.txt"), header + ".bilibili.com" + row.replace("fake", "ignored"));
            ok("存储目录新文件不触发导入", events.poll(2, java.util.concurrent.TimeUnit.SECONDS) == null
                    && Files.readString(bili).equals(original));
            Path sample = Files.writeString(dir.resolve("sample.dat"), header + "#HttpOnly_.youtube.com" + row);
            importer.importFile(sample, config);
            ok("单站点更新", Files.readString(youtube).contains("#HttpOnly_"));
            try {
                importer.importFile(Files.writeString(sample, header + ".bilibili.com\tbad"), config);
                ok("拒绝损坏文件", false);
            } catch (IOException expected) {
                is("保留 B 站原文件", Files.readString(bili), original);
            }
        }
    }

    private static void checkSchemaDefaults(Path dir) {
        System.out.println("[schema 内置默认值]");
        ConfigStore store = store(dir);
        Properties base = store.base();
        SettingsSchema schema = store.schema();
        ok("默认值键表与 schema 完全一致",
                schema.keys().containsAll(base.keySet()) && base.keySet().containsAll(schema.keys()));
        ok("输出模板这一项在键表里", schema.keys().contains("output.template"));
        is("代理默认值", base.getProperty("proxy.url"), "socks5://localhost:7897");
        is("文件名模板默认值", base.getProperty("output.template"), "%(title)s [%(id)s].%(ext)s");
        is("tdl 默认编码", base.getProperty("tdl.charset"), "UTF-8");
        is("yt-dlp 默认编码", base.getProperty("ytdlp.charset"), "UTF-8");
        is("YouTube cookies 默认路径", base.getProperty("ytdlp.cookies.youtube"),
                "cookies/cookies-youtube.txt");
        is("B 站 cookies 默认路径", base.getProperty("ytdlp.cookies.bilibili"),
                "cookies/cookies-bilibili.txt");
        is("cookies 默认路径按用户目录解析",
                Config.load(store).path("ytdlp.cookies.youtube"),
                AppPaths.home().resolve("cookies").resolve("cookies-youtube.txt").normalize());
        is("默认下载目录直接填成当前用户的完整路径",
                base.getProperty("download.dir"), ConfigStore.defaultDownloadDir());
        ok("默认下载目录是绝对路径，使用正斜杠",
                Paths.get(base.getProperty("download.dir")).isAbsolute()
                        && !base.getProperty("download.dir").contains("\\"));
        ok("SettingField 可以链式声明默认值",
                SettingField.text("demo.key", "示例", "").withDefault("v").defaultValue().equals("v"));
        ok("未声明默认值时为 null 会规整成空串",
                new SettingField("demo.empty", "示例", "", SettingKind.TEXT, null, null)
                        .defaultValue().isEmpty());
        ok("可执行文件路径不再出现在配置键表和界面键表里",
                List.of("tdl.path", "ytdlp.path", "ytdlp.deno", "ytdlp.ffmpeg").stream()
                        .allMatch(key -> !base.containsKey(key) && schema.field(key) == null));
        ok("通用分组排在最前（代理、通用），后面跟各工具分组",
                schema.sections().get(0).title().equals("网络")
                        && schema.sections().get(1).title().equals("通用")
                        && schema.sections().size() > 2);
    }

    /** 存下去再读回来逐键比对；各种会被 Properties 转义规则咬到的值都过一遍 */
    private static void checkRoundTrip(Path dir) throws Exception {
        System.out.println("[存读往返]");
        ConfigStore store = store(dir);

        Properties edited = store.effective();
        edited.setProperty("proxy.url", "socks5://127.0.0.1:1080");
        edited.setProperty("output.template", "%(title)s [%(id)s] 中文.%(ext)s");
        edited.setProperty("download.dir", "C:/Users/27454/我的 下载/带 空格");
        edited.setProperty("tdl.charset", "GBK");
        store.save(edited);

        Properties readBack = store.effective();
        is("代理地址（含冒号）", readBack.getProperty("proxy.url"), "socks5://127.0.0.1:1080");
        is("文件名模板（含 % [ ] ( ) 和中文）", readBack.getProperty("output.template"),
                "%(title)s [%(id)s] 中文.%(ext)s");
        is("路径里的空格和中文", readBack.getProperty("download.dir"),
                "C:/Users/27454/我的 下载/带 空格");
        is("字符集", readBack.getProperty("tdl.charset"), "GBK");
    }

    /**
     * 反斜杠路径要一路走到 {@link Config} 的解释上：光比 Properties 字面量不够，
     * 这里走完整的「存盘 → 读回 → 解释成路径」。
     */
    private static void checkPathSurvivesIntoConfig(Path dir) throws Exception {
        System.out.println("[反斜杠路径不被吃掉]");
        ConfigStore store = store(dir);

        Properties edited = store.effective();
        // 用户真的会粘进来的形式（资源管理器里复制路径就是这个样子）
        edited.setProperty("download.dir", "C:\\Downloads\\我的 下载");
        store.save(edited);

        Config config = Config.load(store);
        is("download.dir 反斜杠原样保留", config.path("download.dir"),
                Paths.get("C:\\Downloads\\我的 下载"));
    }

    /** 每次点击保存都写入全部配置项，而不是只写与默认不同的项 */
    private static void checkFullConfigIsSaved(Path dir) throws Exception {
        System.out.println("[保存全部配置项]");
        ConfigStore store = store(dir);

        Properties edited = store.effective();
        edited.setProperty("proxy.url", "http://127.0.0.1:1080");
        is("返回已写入", store.save(edited), ConfigStore.Outcome.WRITTEN);

        Properties local = store.local();
        is("文件里写入了 schema 的全部项", local.keySet(), Set.copyOf(store.schema().keys()));
        is("改过的那一项是编辑后的值", local.getProperty("proxy.url"), "http://127.0.0.1:1080");
        is("没改的项按当前值一并写入", local.getProperty("output.template"),
                store.base().getProperty("output.template"));
        is("下载目录也写入完整的当前路径", local.getProperty("download.dir"),
                ConfigStore.defaultDownloadDir());
        String raw = Files.readString(store.localPath(), StandardCharsets.UTF_8);
        ok("写出的文件是标准 JSON 对象",
                raw.trim().startsWith("{") && raw.trim().endsWith("}"));
        ok("默认项也出现在文件里", raw.contains("download.dir") && raw.contains("ytdlp.charset"));
    }

    /** 内容没变就不该重写文件；往 JSON 末尾塞空白（仍合法）看它还在不在，不比 mtime——时间戳精度不可靠 */
    private static void checkUnchangedFileIsNotRewritten(Path dir) throws Exception {
        System.out.println("[没改动就不重写]");
        ConfigStore store = store(dir);

        Properties edited = store.effective();
        edited.setProperty("proxy.url", "http://127.0.0.1:1080");
        store.save(edited);

        String handwritten = "\n\n   ";
        Files.writeString(store.localPath(),
                Files.readString(store.localPath(), StandardCharsets.UTF_8) + handwritten,
                StandardCharsets.UTF_8);
        String before = Files.readString(store.localPath(), StandardCharsets.UTF_8);

        ConfigStore second = store(dir);
        Properties same = second.effective();
        is("原样再存一次返回「没有改动」", second.save(same), ConfigStore.Outcome.UNCHANGED);
        is("文件内容一个字节都没动", Files.readString(store.localPath(), StandardCharsets.UTF_8), before);
    }

    /**
     * 用户手写的、本工具不认识的键不能被悄悄删掉：保存时只写受管键的话，
     * 文件里那项 {@code my.key} 会随下一次保存消失。
     */
    private static void checkForeignKeysSurvive(Path dir) throws Exception {
        System.out.println("[不认识的键要留着]");
        ConfigStore store = store(dir);

        Properties edited = store.effective();
        edited.setProperty("proxy.url", "http://127.0.0.1:1080");
        store.save(edited);

        Files.writeString(store.localPath(),
                "{\n"
                        + "  \"proxy.url\" : \"http://127.0.0.1:1080\",\n"
                        + "  \"my.key\" : \"hello\"\n"
                        + "}\n",
                StandardCharsets.UTF_8);

        ConfigStore second = store(dir);
        Properties next = second.effective();
        next.setProperty("tdl.charset", "GBK");
        is("改了别的项之后返回已写入", second.save(next), ConfigStore.Outcome.WRITTEN);
        is("不认识的键还在", second.local().getProperty("my.key"), "hello");
        is("认识的键也还在", second.local().getProperty("proxy.url"), "http://127.0.0.1:1080");
        is("配置项被补全为全部写入", second.local().size(), second.schema().keys().size() + 1);
    }

    /** 所有项都是默认值时，点保存同样写出完整配置文件；删掉文件才回到默认 */
    private static void checkSaveDefaultsWritesFile(Path dir) throws Exception {
        System.out.println("[全默认也完整保存]");
        ConfigStore store = store(dir);
        ok("之前没有配置文件", store.local().isEmpty());

        Properties defaults = store.base();
        is("存一份全默认的 → 写入文件", store.save(defaults), ConfigStore.Outcome.WRITTEN);
        ok("文件已经生成", Files.isRegularFile(store.localPath()));
        is("文件里是全部配置项", store.local().size(), store.schema().keys().size());

        ConfigStore second = store(dir);
        is("原样再存一次返回「没有改动」", second.save(second.base()), ConfigStore.Outcome.UNCHANGED);

        // 外来键保留：手动留下一个不认识的键，保存后补全所有配置项且不丢它
        Files.writeString(store.localPath(), "{\n  \"my.key\" : \"hello\"\n}\n", StandardCharsets.UTF_8);
        ConfigStore third = store(dir);
        is("有外来键时保存默认值", third.save(third.base()), ConfigStore.Outcome.WRITTEN);
        is("外来键还在", third.local().getProperty("my.key"), "hello");
        is("配置项被完整补全", third.local().size(), third.schema().keys().size() + 1);
    }

    /** 记事本存 UTF-8 会带 BOM，不处理的话 JSON 可能解析失败 */
    private static void checkBomStripped(Path dir) throws Exception {
        System.out.println("[BOM]");
        Path file = dir.resolve("bom.json");
        Files.writeString(file, (char) 0xFEFF + "{\"tdl.charset\": \"GBK\"}",
                StandardCharsets.UTF_8);

        ConfigStore store = new ConfigStore(file, schema());
        is("BOM 被剥掉了，键名没被污染", store.local().getProperty("tdl.charset"), "GBK");
    }

    /** 字符集写错不能当场打印，得攒进 {@link Config#warnings()}：界面模式下构造 Config 时窗口还没建起来 */
    private static void checkCharsetWarningIsCollected(Path dir) throws Exception {
        System.out.println("[字符集写错要攒起来]");
        ConfigStore store = store(dir);
        Properties edited = store.effective();
        edited.setProperty("ytdlp.charset", "NOT-A-CHARSET");
        store.save(edited);

        Config config = Config.load(store);
        is("字符集退回默认的 UTF-8", config.charset("ytdlp.charset"), StandardCharsets.UTF_8);
        ok("攒下一条警告，且点明了是哪个键" + config.warnings(),
                config.warnings().size() == 1 && config.warnings().get(0).contains("ytdlp.charset"));
    }

    /**
     * cookies 文件配了却不在时，提示要走调用方给的口子：判断在 worker 线程上下载途中做，
     * 且模板里 bilibili 那条本来就指向不存在的文件——不能「构造时统一查一遍」。
     */
    private static void checkCookieWarningGoesToCallback(Path dir) throws Exception {
        System.out.println("[cookies 缺失走回调]");
        ConfigStore store = store(dir);
        Path missing = dir.resolve("没有这个文件.txt");

        Properties edited = store.effective();
        edited.setProperty("ytdlp.cookies.youtube", missing.toString());
        store.save(edited);
        YtdlpTool tool = new YtdlpTool(Config.load(store));

        List<String> said = new ArrayList<>();
        // 这两个「期望 null」不能走 is()：它拿 expected.equals(actual) 比，期望值传 null 会空指针
        ok("文件不存在时返回 null（不带 cookies 继续下）",
                tool.cookieFor("www.youtube.com", said::add) == null);
        ok("说了一句话，且带上具体是哪个文件" + said,
                said.size() == 1 && said.get(0).contains("没有这个文件"));

        // 反方向：没配 cookies 的站点本来就该保持安静
        ok("站点没配 cookies 时也返回 null", tool.cookieFor("example.com", said::add) == null);
        is("而且一句话都不说", said.size(), 1);

        // 文件真的在：既要用它，也不能吭声
        Path present = dir.resolve("cookies.txt");
        Files.writeString(present, "# netscape\n", StandardCharsets.UTF_8);
        Properties withFile = store.effective();
        withFile.setProperty("ytdlp.cookies.youtube", present.toString());
        store.save(withFile);

        YtdlpTool second = new YtdlpTool(Config.load(store));
        is("文件在就把它拿出来", second.cookieFor("www.youtube.com", said::add),
                present.toAbsolutePath().normalize());
        is("还是不吭声", said.size(), 1);
    }

    /**
     * 警告不能落到 stdout。断言放在恢复 stdout 之后：{@code ok()} 自己也要往控制台打，
     * 不恢复的话会被一起收走，这个用例既看不见结果又永远「通过」。
     */
    private static void checkWarningsNeverReachStdout(Path dir) throws Exception {
        System.out.println("[不再往标准输出跑]");
        ConfigStore store = store(dir);
        Properties edited = store.effective();
        edited.setProperty("ytdlp.charset", "NOT-A-CHARSET");
        edited.setProperty("ytdlp.cookies.youtube", dir.resolve("还是没有.txt").toString());
        store.save(edited);

        Config[] holder = new Config[1];
        String printed = captureStdout(() -> {
            holder[0] = Config.load(store);
            new YtdlpTool(holder[0]).cookieFor("www.youtube.com", line -> { });
        });

        // 先确认警告确实产生了，否则下面那条会因为「本来就什么都没发生」而假绿
        ok("前提：构造 Config 确实攒下了警告", !holder[0].warnings().isEmpty());
        is("构造 + 取 cookies 全程没往标准输出打东西", printed, "");
    }

    /**
     * 受管文件的落地规则由各工具通过 schema 声明；这里验声明的内容和 {@link ManagedFiles#install}
     * 的复制逻辑，只是目标换成临时目录——界面那边的目标要通过 AppPaths 解析，不能直接测。
     */
    private static void checkManagedUpload(Path dir) throws Exception {
        System.out.println("[受管文件上传]");
        SettingsSchema schema = schema();

        is("YouTube cookies 的落地路径", schema.field("ytdlp.cookies.youtube").managed().path(),
                "cookies/cookies-youtube.txt");
        is("B 站 cookies 的落地路径", schema.field("ytdlp.cookies.bilibili").managed().path(),
                "cookies/cookies-bilibili.txt");
        ok("可执行文件路径不再是配置项（固定由「更新工具」维护）",
                schema.field("tdl.path") == null
                        && schema.field("ytdlp.path") == null
                        && schema.field("ytdlp.deno") == null
                        && schema.field("ytdlp.ffmpeg") == null);
        ok("普通配置项不受管（也就是不会长出上传框）", !schema.field("proxy.url").isManaged());
        ok("没见过的配置键返回 null", schema.field("ytdlp.cookies.weibo") == null);
        // 相对路径按用户数据目录解析；两层是布局要求，可执行文件/凭据不摊在根目录
        Path managed = Paths.get(schema.field("ytdlp.cookies.youtube").managed().path());
        ok("落地路径是相对路径", !managed.isAbsolute());
        is("落在子目录里", managed.getNameCount(), 2);

        Path source = dir.resolve("www.youtube.com_cookies.txt");
        Path target = dir.resolve("cookies-youtube.txt");
        Files.writeString(source, "first", StandardCharsets.UTF_8);

        ManagedFiles.install(source, target);
        is("复制过去", Files.readString(target, StandardCharsets.UTF_8), "first");
        ok("源文件留在原处（只复制不搬走）", Files.isRegularFile(source));

        Files.writeString(source, "second", StandardCharsets.UTF_8);
        ManagedFiles.install(source, target);
        is("再传一次覆盖旧的", Files.readString(target, StandardCharsets.UTF_8), "second");

        // 源就是目标本身（这里用中间夹一段 .. 的另一种写法）；契约是不抛、内容原样
        ManagedFiles.install(Paths.get(dir.toString(), "sub", "..", "cookies-youtube.txt"), target);
        is("源就是目标时原样不动", Files.readString(target, StandardCharsets.UTF_8), "second");

        // 目标子目录还不存在（受管目录第一次上传就是这样）：得自己建，
        // 不然真实布局下每次上传都是 NoSuchFileException
        Path nested = dir.resolve("bin").resolve("yt-dlp.exe");
        ManagedFiles.install(source, nested);
        is("目标父目录不存在时自动建出来", Files.readString(nested, StandardCharsets.UTF_8), "second");

        Path bilibili = dir.resolve("cookies-bilibili.txt");
        String missing = ioFailure(() -> ManagedFiles.install(dir.resolve("没有这个文件.txt"), bilibili));
        ok("源文件不存在时抛 IOException（" + missing + "）", missing != null);
        String directory = ioFailure(() -> ManagedFiles.install(dir, bilibili));
        ok("源是目录时抛 IOException（" + directory + "）", directory != null);
        ok("被拒之后没留下目标文件", !Files.exists(bilibili));
    }

    /**
     * 目录型受管项（清单里的文件）：源可以是文件夹、可以是里面的某个 exe，还可以是套了一层的解压包。
     * 这几条路和几条拒绝都过一遍。fixture 都是几十字节的假文件，不碰真的 exe。
     */
    private static void checkFfmpegUpload(Path dir) throws Exception {
        System.out.println("[ffmpeg 目录型上传]");
        ManagedSpec entry = ManagedSpec.directory("bin/ffmpeg", "ffmpeg 文件夹",
                "ffmpeg.exe", "ffprobe.exe");
        ManagedSpec fileEntry = ManagedSpec.file("bin/yt-dlp.exe", "yt-dlp.exe");

        ok("这一项是目录型（清单里写着要装哪些文件）", entry.directory());
        is("清单就是要装的那两个", entry.contents(), List.of("ffmpeg.exe", "ffprobe.exe"));
        ok("单文件项没有清单，走的还是原来那条路", fileEntry.contents().isEmpty());

        Path flat = tempDir(dir, "flat");
        writeFixture(flat.resolve("ffmpeg.exe"), "new-ffmpeg");
        writeFixture(flat.resolve("ffprobe.exe"), "new-ffprobe");
        // 解压包里本来就有它；留着才能证明「不给它拷」这条断言有效
        writeFixture(flat.resolve("ffplay.exe"), "player");

        // present＝「现在就绪了没有」，只影响显示（配置里的值原样保存）；目录型还要清单里几个都齐
        ok("空值 = 没就绪", !ManagedFiles.present(fileEntry, ""));
        ok("指着一个不存在的文件 = 没就绪",
                !ManagedFiles.present(fileEntry, dir.resolve("sub-没这个.exe").toString()));
        ok("路径非法也是没就绪（不是崩）", !ManagedFiles.present(fileEntry, "坏\u0000路径"));
        ok("文件在 = 就绪", ManagedFiles.present(fileEntry, flat.resolve("ffmpeg.exe").toString()));

        ok("目录型的：清单齐了才算就绪", ManagedFiles.present(entry, flat.toString()));
        ok("目录型的：指着单个文件不算", !ManagedFiles.present(entry, flat.resolve("ffmpeg.exe").toString()));
        Path halfPresent = tempDir(dir, "present-half");
        writeFixture(halfPresent.resolve("ffmpeg.exe"), "only");
        ok("目录型的：缺一个就没就绪（框会显示成空，提醒重传）",
                !ManagedFiles.present(entry, halfPresent.toString()));

        Path target = dir.resolve("bin").resolve("ffmpeg");
        ManagedFiles.install(entry, flat, target);
        is("平铺目录：ffmpeg.exe 装进去了",
                Files.readString(target.resolve("ffmpeg.exe"), StandardCharsets.UTF_8), "new-ffmpeg");
        is("平铺目录：ffprobe.exe 也装进去了",
                Files.readString(target.resolve("ffprobe.exe"), StandardCharsets.UTF_8), "new-ffprobe");
        ok("ffplay.exe 不拷（yt-dlp 用不到它）", !Files.exists(target.resolve("ffplay.exe")));
        ok("没在目标目录里留下临时文件", !Files.exists(target.resolve("ffmpeg.exe.tmp")));

        writeFixture(flat.resolve("ffmpeg.exe"), "third-ffmpeg");
        writeFixture(flat.resolve("ffprobe.exe"), "third-ffprobe");
        ManagedFiles.install(entry, flat, target);
        is("再传一次：ffmpeg.exe 被覆盖",
                Files.readString(target.resolve("ffmpeg.exe"), StandardCharsets.UTF_8), "third-ffmpeg");
        is("再传一次：ffprobe.exe 也被覆盖（不是只换了头一个）",
                Files.readString(target.resolve("ffprobe.exe"), StandardCharsets.UTF_8), "third-ffprobe");

        // 源就是已经装好的那份（框里指着的目录本身）：逐个文件短路，不抛也不动内容
        ManagedFiles.install(entry, target, target);
        is("源就是目标时原样不动",
                Files.readString(target.resolve("ffmpeg.exe"), StandardCharsets.UTF_8), "third-ffmpeg");

        // 解压包套一层（gyan 这份就是 ffmpeg-7.0.2-full_build/bin/ 的形状）；旁边再放一个只有
        // ffmpeg.exe 的子目录（名字排前面），证明挑的是「两个都齐」的而不是碰上的第一个
        Path pkg = tempDir(dir, "pkg");
        writeFixture(pkg.resolve("a-half").resolve("ffmpeg.exe"), "half");
        Path innerBin = tempDir(pkg, "bin");
        writeFixture(innerBin.resolve("ffmpeg.exe"), "packed-ffmpeg");
        writeFixture(innerBin.resolve("ffprobe.exe"), "packed-ffprobe");

        Path nested = dir.resolve("nested").resolve("ffmpeg");
        ManagedFiles.install(entry, pkg, nested);
        is("套一层：从子目录里找到了 ffmpeg.exe",
                Files.readString(nested.resolve("ffmpeg.exe"), StandardCharsets.UTF_8), "packed-ffmpeg");
        ok("套一层：ffprobe.exe 也一起装了", Files.isRegularFile(nested.resolve("ffprobe.exe")));

        // 拖的是里面某一个文件：按它所在目录解析（这里走「文件 → 上级目录」那条）
        Path perFile = dir.resolve("per-file").resolve("ffmpeg");
        ManagedFiles.install(entry, innerBin.resolve("ffprobe.exe"), perFile);
        ok("拖单个 exe：按它所在目录把两个都装了",
                Files.isRegularFile(perFile.resolve("ffmpeg.exe"))
                        && Files.isRegularFile(perFile.resolve("ffprobe.exe")));

        // 缺 ffprobe.exe：拒绝且一个字节都不动——「装了一半」的目录平时看不出来，
        // 要到 yt-dlp 合并那一步才炸
        Path half = tempDir(dir, "only-ffmpeg");
        writeFixture(half.resolve("ffmpeg.exe"), "alone");
        Path occupiedTarget = dir.resolve("occupied-target").resolve("ffmpeg");
        Files.createDirectories(occupiedTarget);
        writeFixture(occupiedTarget.resolve("ffmpeg.exe"), "old");
        String missingProbe = ioFailure(() -> ManagedFiles.install(entry, half, occupiedTarget));
        ok("缺 ffprobe.exe 时拒绝，并说清缺的是哪个（" + missingProbe + "）",
                missingProbe != null && missingProbe.contains("ffprobe.exe"));
        is("被拒时旧的那份没被动过",
                Files.readString(occupiedTarget.resolve("ffmpeg.exe"), StandardCharsets.UTF_8), "old");
        ok("被拒时也没多出来一个新文件", !Files.exists(occupiedTarget.resolve("ffprobe.exe")));

        Path nowhere = dir.resolve("never-created").resolve("ffmpeg");
        String stillRefused = ioFailure(() -> ManagedFiles.install(entry, half, nowhere));
        ok("目标本来就不存在时，连目录都不给建出来",
                stillRefused != null && !Files.exists(dir.resolve("never-created")));

        Path empty = tempDir(dir, "empty");
        String nothing = ioFailure(() -> ManagedFiles.install(entry, empty, dir.resolve("x").resolve("ffmpeg")));
        ok("连 ffmpeg.exe 都没有时说清找的是什么（" + nothing + "）",
                nothing != null && nothing.contains("ffmpeg.exe"));

        // 目标被同名文件占着：拦住，别把文件当目录用
        Path occupied = dir.resolve("occupied");
        writeFixture(occupied, "not a directory");
        String taken = ioFailure(() -> ManagedFiles.install(entry, flat, occupied));
        ok("目标被同名文件占着时拒绝（" + taken + "）", taken != null);
        is("那个文件还是原样", Files.readString(occupied, StandardCharsets.UTF_8), "not a directory");

        // 分派入口：单文件项拿到的还是单文件那条路——写的是目标文件本身，不会把 tools/xxx 当目录建
        Path single = dir.resolve("single").resolve("yt-dlp.exe");
        ManagedFiles.install(fileEntry, flat.resolve("ffplay.exe"), single);
        is("单文件项仍走单文件那条", Files.readString(single, StandardCharsets.UTF_8), "player");
    }

    /** 两个工具声明了同一个配置键要在建 schema 时就炸，而不是界面里出现两行同键控件 */
    private static void checkDuplicateKeysRejected(Path dir) {
        System.out.println("[配置键不能重复]");
        List<SettingSection> sections = List.of(
                SettingSection.of("A", SettingField.text("dup.key", "a", "")),
                SettingSection.of("B", SettingField.text("dup.key", "b", "")));
        boolean thrown = false;
        try {
            SettingsSchema.of(sections);
        } catch (IllegalStateException e) {
            thrown = e.getMessage().contains("dup.key");
        }
        ok("同一配置键声明两次会被拒绝", thrown);

        SettingsSchema schema = schema();
        ok("受管项只能是 FILE / DIR 类型", schema.field("ytdlp.cookies.youtube").isManaged());
        boolean badManaged = false;
        try {
            new SettingField("bad.key", "坏", "", SettingKind.TEXT, ManagedSpec.file("bin/x", "x"));
        } catch (IllegalArgumentException e) {
            badManaged = true;
        }
        ok("TEXT 类型挂受管规则会被拒绝", badManaged);
    }

    /** 跑一段会抛 IOException 的动作，抛了返回异常消息，没抛返回 null */
    private interface IoAction {
        void run() throws IOException;
    }

    private static String ioFailure(IoAction action) {
        try {
            action.run();
            return null;
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    /** 换掉 System.out 跑一段，返回期间打出来的东西 */
    private static String captureStdout(Runnable action) {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
            action.run();
        } finally {
            System.setOut(original);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    /** JSON 文件本身：转义、中文字符、损坏文件与顶层不是对象时的报错 */
    private static void checkJsonFormat(Path dir) throws Exception {
        System.out.println("[JSON 格式与转义]");
        ConfigStore store = store(dir);
        String tricky = "%(title)s \"引号\" \\ 反斜杠\n换行\tTab.%(ext)s";
        Properties edited = store.effective();
        edited.setProperty("output.template", tricky);
        edited.setProperty("download.dir", "D:/下载/目录");
        is("写入成功", store.save(edited), ConfigStore.Outcome.WRITTEN);

        String raw = Files.readString(store.localPath(), StandardCharsets.UTF_8);
        ok("保存出的文件是标准 JSON（带缩进和换行）",
                raw.startsWith("{") && raw.contains("\n") && raw.endsWith("\n"));
        Properties read = store(dir).local();
        is("引号、反斜杠、换行、Tab 原样读回", read.getProperty("output.template"), tricky);
        is("中文目录原样读回", read.getProperty("download.dir"), "D:/下载/目录");

        Files.writeString(store.localPath(), "{ not json", StandardCharsets.UTF_8);
        String badMessage = null;
        try {
            store(dir).local();
        } catch (IllegalStateException e) {
            badMessage = e.getMessage();
        }
        ok("非法 JSON 会被拒绝并说明原因（" + badMessage + "）",
                badMessage != null && badMessage.contains("JSON"));

        Files.writeString(store.localPath(), "[\"proxy.url\"]", StandardCharsets.UTF_8);
        boolean arrayRejected = false;
        try {
            store(dir).local();
        } catch (IllegalStateException e) {
            arrayRejected = true;
        }
        ok("JSON 顶层不是对象时会被拒绝", arrayRejected);
    }

    private static void checkAppPaths(Path dir) throws Exception {
        System.out.println("[系统配置路径]");
        String previous = System.getProperty("zllcy.home");
        try {
            System.clearProperty("zllcy.home");
            Path defaultHome = Paths.get(System.getProperty("user.home"), ".zllcy-cli-hub")
                    .toAbsolutePath().normalize();
            is("系统配置目录默认在用户目录 .zllcy-cli-hub 下",
                    AppPaths.home().toAbsolutePath().normalize(), defaultHome);
            is("系统配置文件名是 config.json",
                    AppPaths.configFile().toAbsolutePath().normalize(),
                    defaultHome.resolve("config.json"));

            System.setProperty("zllcy.home", dir.toString());
            Path override = dir.toAbsolutePath().normalize();
            is("可用 zllcy.home 覆盖系统配置目录", AppPaths.home(), override);
            is("覆盖后配置文件落在该目录下", AppPaths.configFile(),
                    override.resolve("config.json"));
            is("cookies 目录也在应用数据根目录下", AppPaths.cookiesDir(),
                    override.resolve("cookies"));
            is("tools 目录也在应用数据根目录下", AppPaths.toolsDir(),
                    override.resolve("tools"));
            is("受管 cookies 的相对路径按用户目录解析",
                    AppPaths.resolveHome("cookies/cookies-youtube.txt"),
                    override.resolve("cookies").resolve("cookies-youtube.txt"));
            is("工具的相对路径也按用户目录解析",
                    AppPaths.resolveHome(Paths.get("tools", "tdl", "tdl.exe")),
                    override.resolve("tools").resolve("tdl").resolve("tdl.exe"));

            Properties cookieProps = new Properties();
            cookieProps.setProperty("ytdlp.cookies.youtube", "cookies/cookies-youtube.txt");
            Config cookieConfig = new Config(cookieProps, schema());
            is("Config.path 对受管 cookies 按用户目录解析",
                    cookieConfig.path("ytdlp.cookies.youtube"),
                    override.resolve("cookies").resolve("cookies-youtube.txt"));

            Path cookieFile = Files.createDirectories(override.resolve("cookies"))
                    .resolve("cookies-youtube.txt");
            Files.writeString(cookieFile, "cookie", StandardCharsets.UTF_8);
            ManagedSpec cookieSpec = schema().field("ytdlp.cookies.youtube").managed();
            ok("用户目录下存在 cookies 文件时判定为就绪",
                    ManagedFiles.present(cookieSpec, "cookies/cookies-youtube.txt"));

            ConfigStore nested = new ConfigStore(override.resolve("nested").resolve("config.json"), schema());
            Properties edited = nested.effective();
            edited.setProperty("proxy.url", "socks5://127.0.0.1:1080");
            is("配置目录尚不存在时首次保存成功", nested.save(edited), ConfigStore.Outcome.WRITTEN);
            ok("保存时自动创建了配置目录与文件", Files.isRegularFile(nested.localPath()));
        } finally {
            if (previous == null) {
                System.clearProperty("zllcy.home");
            } else {
                System.setProperty("zllcy.home", previous);
            }
        }
    }

    private static Path tempDir(Path root, String name) throws Exception {
        return Files.createDirectories(root.resolve(name));
    }

    /** 几十字节的假文件当 fixture：自检不碰真的可执行文件 */
    private static void writeFixture(Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static SettingsSchema schema() {
        return SettingsSchema.of(ToolRegistry.load().settings());
    }

    private static ConfigStore store(Path dir) {
        return new ConfigStore(dir.resolve("config.json"), schema());
    }

    private static void deleteRecursively(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : (Iterable<Path>) paths.sorted(java.util.Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void ok(String what, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + what);
        } else {
            failed++;
            System.out.println("  FAIL  " + what);
        }
    }

    private static void is(String what, Object actual, Object expected) {
        ok(what + "（期望 " + expected + "，实际 " + actual + "）", expected.equals(actual));
    }
}
