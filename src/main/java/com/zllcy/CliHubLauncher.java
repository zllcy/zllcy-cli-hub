package com.zllcy;

import javafx.application.Application;

/**
 * 图形界面的进程入口。单独放一个不继承 {@link Application} 的类：
 * 从 classpath（非模块方式）启动时，直接以 Application 子类作主类会被 JDK 启动器拒绝，
 * 通过这个启动类转一手即可正常工作，打包后的 exe 也用这个入口。
 *
 * @author zllcy
 */
public final class CliHubLauncher {

    private CliHubLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(CliHubApplication.class, args);
    }
}
