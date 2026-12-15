package com.zllcy.update;

/**
 * 版本号比较：只比较点分隔的数字段，忽略 {@code v} 前缀和 {@code -xxx} 之类的后缀。
 * <p>
 * 够用于判断「最新版本是否比本地新」；预发布后缀不参与比较。
 *
 * @author zllcy
 */
public final class VersionCompare {

    private VersionCompare() {
    }

    /** 去掉空白与开头的 v/V */
    public static String normalize(String version) {
        if (version == null) {
            return "";
        }
        String text = version.trim();
        if (!text.isEmpty() && (text.charAt(0) == 'v' || text.charAt(0) == 'V')) {
            text = text.substring(1);
        }
        return text;
    }

    /** latest 是否比 current 新；current 为空视为未安装，返回 true */
    public static boolean isNewer(String current, String latest) {
        String latestClean = normalize(latest);
        if (latestClean.isEmpty()) {
            return false;
        }
        String currentClean = normalize(current);
        if (currentClean.isEmpty()) {
            return true;
        }
        return compare(latestClean, currentClean) > 0;
    }

    /** 返回负数表示 a 比 b 旧，0 相等，正数表示 a 比 b 新 */
    public static int compare(String a, String b) {
        int[] partsA = parts(a);
        int[] partsB = parts(b);
        int length = Math.max(partsA.length, partsB.length);
        for (int i = 0; i < length; i++) {
            int va = i < partsA.length ? partsA[i] : 0;
            int vb = i < partsB.length ? partsB[i] : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    private static int[] parts(String raw) {
        String text = normalize(raw);
        int end = 0;
        while (end < text.length() && (Character.isDigit(text.charAt(end)) || text.charAt(end) == '.')) {
            end++;
        }
        String core = text.substring(0, end);
        if (core.isEmpty()) {
            return new int[0];
        }
        String[] tokens = core.split("\\.");
        int[] values = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.isEmpty()) {
                values[i] = 0;
                continue;
            }
            try {
                values[i] = Integer.parseInt(token);
            } catch (NumberFormatException e) {
                // 超大数字段按最大整数处理，避免异常打断更新检查
                values[i] = Integer.MAX_VALUE;
            }
        }
        return values;
    }
}
