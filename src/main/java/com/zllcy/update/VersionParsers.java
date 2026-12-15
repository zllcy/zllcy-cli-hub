package com.zllcy.update;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从工具版本命令的输出里取出版本号的小工具。
 *
 * @author zllcy
 */
public final class VersionParsers {

    private VersionParsers() {
    }

    /** 第一条非空行 */
    public static String firstLine(List<String> lines) {
        if (lines == null) {
            return null;
        }
        for (String line : lines) {
            if (line != null && !line.isBlank()) {
                return line.trim();
            }
        }
        return null;
    }

    /** 找到第一处匹配正则的行，返回指定捕获组 */
    public static String firstMatch(List<String> lines, String regex, int group) {
        if (lines == null) {
            return null;
        }
        Pattern pattern = Pattern.compile(regex);
        for (String line : lines) {
            if (line == null) {
                continue;
            }
            Matcher matcher = pattern.matcher(line);
            if (matcher.find() && group <= matcher.groupCount()) {
                String value = matcher.group(group);
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return null;
    }

    /** 找到以 prefix 开头的非空行，返回冒号后面的内容（prefix 本身包含冒号或由调用方决定） */
    public static String afterPrefix(List<String> lines, String prefix) {
        if (lines == null) {
            return null;
        }
        for (String line : lines) {
            if (line == null) {
                continue;
            }
            String trimmed = line.trim();
            if (trimmed.startsWith(prefix)) {
                String value = trimmed.substring(prefix.length()).trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return null;
    }
}
