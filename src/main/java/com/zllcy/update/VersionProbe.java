package com.zllcy.update;

import java.nio.file.Path;
import java.util.List;

/**
 * 读取本地工具版本的方式：执行工具自身并收集输出。测试可注入假实现，不碰真实可执行文件。
 *
 * @author zllcy
 */
public interface VersionProbe {

    /**
     * 运行 executable（带 args），返回合并后的输出行。
     *
     * @throws Exception 文件不存在、启动失败、超时或退出码非 0
     */
    List<String> run(Path executable, List<String> args) throws Exception;
}
