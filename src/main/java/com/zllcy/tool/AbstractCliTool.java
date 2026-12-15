package com.zllcy.tool;

import com.zllcy.config.Config;
import com.zllcy.process.CmdExecutorUtil;
import com.zllcy.process.CommandListener;
import com.zllcy.process.CommandResult;
import com.zllcy.process.ProgressParser;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 命令行工具的公共骨架：拼命令 -> 执行 -> 返回结果。用模板方法固定住这条骨架，
 * 具体参数拼装由子类各自实现。
 * <p>
 * 新工具继承它通常只需要实现：{@link #executable()}、
 * {@link #buildArgs(String, Consumer)}、{@link #charset()}；有进度输出就再覆写
 * {@link #progressParser()}。如果 {@link #executable()} 可能因为配置没填返回 null，
 * 再覆写 {@link #executableKey()} 提供提示用的配置键。
 *
 * @author zllcy
 */
public abstract class AbstractCliTool implements Tool {

    private final ToolDescriptor descriptor;

    /** 构造时注入的配置快照；测试用的假工具可以传 null（不会读配置） */
    protected final Config config;

    protected AbstractCliTool(ToolDescriptor descriptor, Config config) {
        this.descriptor = Objects.requireNonNull(descriptor, "descriptor");
        this.config = config;
    }

    @Override
    public final ToolDescriptor descriptor() {
        return descriptor;
    }

    @Override
    public final CommandResult execute(String input, ToolContext context) {
        Path executable = executable();
        if (executable == null) {
            String key = executableKey();
            return CommandResult.notLaunched(key == null || key.isBlank()
                    ? "没有可执行文件路径可用"
                    : "没有配置可执行文件路径，请填写 config.properties 里的 " + key);
        }

        // listener 只包一次：子进程输出和拼参数时的提醒都走它，包两个的话两条路的顺序无法保证
        CommandListener decorated = reportProgress(context.listener(), progressParser());

        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.addAll(buildArgs(input, decorated::onOutput));
        return CmdExecutorUtil.execute(command, charset(), decorated);
    }

    /**
     * 解析输出里的进度并转发给调用方（输出格式是工具自己的知识，界面不解析）。
     * <p>
     * onStarted 必须转发：漏了它界面拿不到 Process，取消会静默失效。
     */
    private static CommandListener reportProgress(CommandListener delegate, ProgressParser parser) {
        return new CommandListener() {

            @Override
            public void onOutput(String line) {
                delegate.onOutput(line);
                double fraction = parser.parse(line);
                if (fraction >= 0) {
                    delegate.onProgress(fraction);
                }
            }

            @Override
            public void onStarted(Process process) {
                delegate.onStarted(process);
            }
        };
    }

    /** 可执行文件路径；没配置返回 null，由 execute 统一报错，这里不抛异常 */
    protected abstract Path executable();

    /** 配置项名，executable() 返回 null 时提示用；使用固定路径的工具无需覆写 */
    protected String executableKey() {
        return null;
    }

    /**
     * 参数拼装（不含可执行文件本身）。
     *
     * @param input 已由 {@link #normalizeInput(String)} 规整过的输入
     * @param warn  有话要跟用户说时用（如「配了 cookies 但文件不在」）；这一步拿不到进度和 Process
     */
    protected abstract List<String> buildArgs(String input, Consumer<String> warn);

    /** 子进程输出的解码字符集 */
    protected abstract Charset charset();

    /** 进度解析方式，默认解析不出来；有进度输出的工具覆写 */
    protected ProgressParser progressParser() {
        return ProgressParser.NONE;
    }

    /** 值非空时才把开关和值成对加进去，杜绝 --cookies 缺值那类 bug */
    protected static void opt(List<String> args, String flag, String value) {
        if (value != null && !value.isEmpty()) {
            args.add(flag);
            args.add(value);
        }
    }

    protected static void opt(List<String> args, String flag, Path value) {
        opt(args, flag, value == null ? null : value.toString());
    }
}
