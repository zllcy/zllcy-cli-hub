package com.zllcy.tool.download;

import com.zllcy.config.Config;
import com.zllcy.tool.AbstractCliTool;
import com.zllcy.tool.ToolDescriptor;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Telegram 下载工具，调用 tdl。
 *
 * @author zllcy
 */
public final class TdlTool extends AbstractCliTool {

    public static final ToolDescriptor DESCRIPTOR =
            ToolDescriptor.of("tdl", "tdl", "Telegram 链接下载", 10);

    private static final List<String> HOSTS = List.of("t.me", "telegram.me");

    public TdlTool(Config config) {
        super(DESCRIPTOR, config);
    }

    @Override
    public String normalizeInput(String raw) {
        return Urls.normalize(raw);
    }

    /**
     * 按主机名精确匹配：startsWith 会漏掉 http:// 和无协议头，还会把 t.me.evil.com 误判成 Telegram。
     */
    @Override
    public boolean supports(String input) {
        String host = Urls.hostOf(input);
        if (host == null) {
            return false;
        }
        for (String domain : HOSTS) {
            if (host.equals(domain) || host.endsWith("." + domain)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected Path executable() {
        return config.path("tdl.path");
    }

    @Override
    protected String executableKey() {
        return "tdl.path";
    }

    // 不覆写 progressParser：tdl 没有机器可读的进度输出

    @Override
    protected Charset charset() {
        return config.charset("tdl.charset");
    }

    // warn 不用：tdl 没有需要提醒的选项
    @Override
    protected List<String> buildArgs(String input, Consumer<String> warn) {
        List<String> args = new ArrayList<>();
        args.add("dl");
        args.add("-u");
        // tdl 要带协议头的完整链接（已经完整的原样返回）
        args.add(Urls.normalize(input));
        opt(args, "--proxy", config.text("proxy.url"));
        return args;
    }
}
