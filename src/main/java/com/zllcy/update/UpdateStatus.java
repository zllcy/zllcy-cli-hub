package com.zllcy.update;

/**
 * 一次工具更新检查的结果。
 *
 * @param state          结果类型
 * @param id             工具更新器 id（如 yt-dlp）
 * @param name           显示名称
 * @param currentVersion 本地版本，未安装或读不出来时为空串
 * @param latestVersion  最新版本
 * @param downloadUrl    最新版本下载地址
 * @param message        补充说明（失败原因、跳过原因等）
 * @author zllcy
 */
public record UpdateStatus(
        State state,
        String id,
        String name,
        String currentVersion,
        String latestVersion,
        String downloadUrl,
        String message) {

    public enum State {
        /** 已是最新 */
        UP_TO_DATE,
        /** 有可用更新（本地未安装也算，可直接下载安装） */
        UPDATE_AVAILABLE,
        /** 当前环境跳过这一项（如自定义更新器不适用） */
        SKIPPED,
        /** 检查失败（网络、解析等） */
        FAILED
    }

    public UpdateStatus {
        currentVersion = currentVersion == null ? "" : currentVersion;
        latestVersion = latestVersion == null ? "" : latestVersion;
        downloadUrl = downloadUrl == null ? "" : downloadUrl;
        message = message == null ? "" : message;
    }

    public boolean updateAvailable() {
        return state == State.UPDATE_AVAILABLE;
    }

    public boolean failed() {
        return state == State.FAILED;
    }

    public boolean skipped() {
        return state == State.SKIPPED;
    }

    /** 界面显示用：未安装时给一个明确的说法，而不是空白 */
    public String currentLabel() {
        return currentVersion.isEmpty() ? "未安装" : currentVersion;
    }

    public static UpdateStatus upToDate(String id, String name,
                                        String currentVersion, String latestVersion) {
        return new UpdateStatus(State.UP_TO_DATE, id, name,
                currentVersion, latestVersion, "", "");
    }

    public static UpdateStatus available(String id, String name,
                                         String currentVersion, String latestVersion,
                                         String downloadUrl, String message) {
        return new UpdateStatus(State.UPDATE_AVAILABLE, id, name,
                currentVersion, latestVersion, downloadUrl, message);
    }

    public static UpdateStatus skipped(String id, String name, String message) {
        return new UpdateStatus(State.SKIPPED, id, name, "", "", "", message);
    }

    public static UpdateStatus failed(String id, String name, String message) {
        return new UpdateStatus(State.FAILED, id, name, "", "", "", message);
    }
}
