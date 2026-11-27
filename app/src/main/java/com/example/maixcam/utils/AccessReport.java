package com.example.maixcam.utils;

import com.example.maixcam.model.AccessLog;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 统计和 CSV 共用同一筛选结果；时间边界使用手机本地日历。 */
public final class AccessReport {
    private AccessReport() { }
    public static String methodName(String method) {
        if ("remote".equals(method)) return "远程开门";
        if ("auto_face".equals(method) || "face".equals(method)) return "人脸自动开门";
        if ("stranger_alert".equals(method)) return "陌生人告警";
        return "其他事件";
    }
    public static boolean isOpening(AccessLog log) {
        return "remote".equals(log.getMethod()) || "auto_face".equals(log.getMethod()) || "face".equals(log.getMethod());
    }
    public static List<AccessLog> filter(List<AccessLog> source, long start, long end, int method, String keyword) {
        List<AccessLog> result = new ArrayList<>();
        String search = keyword.trim().toLowerCase(Locale.ROOT);
        for (AccessLog log : source) {
            if (log.getTime() < start || log.getTime() >= end) continue;
            String m = log.getMethod();
            if (method == 1 && !"remote".equals(m)) continue;
            if (method == 2 && !"auto_face".equals(m) && !"face".equals(m)) continue;
            if (method == 3 && !"stranger_alert".equals(m)) continue;
            String person = log.getPerson() == null ? "" : log.getPerson();
            if (!person.toLowerCase(Locale.ROOT).contains(search)) continue;
            result.add(log);
        }
        return result;
    }
    public static int[] counts(List<AccessLog> logs) {
        int openings = 0, alerts = 0;
        Set<String> people = new HashSet<>();
        for (AccessLog log : logs) {
            if (isOpening(log)) openings++;
            if ("stranger_alert".equals(log.getMethod())) alerts++;
            if (("face".equals(log.getMethod()) || "auto_face".equals(log.getMethod()))
                    && log.getPerson() != null) people.add(log.getPerson());
        }
        return new int[]{logs.size(), openings, alerts, people.size()};
    }
    public static long dayStart(long now) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
    public static String csv(List<AccessLog> logs) {
        StringBuilder out = new StringBuilder("\uFEFF记录编号,本地时间,人员,事件类型,类型代码\r\n");
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        for (AccessLog log : logs) {
            out.append(log.getId()).append(',').append(cell(date.format(log.getTime()))).append(',')
                    .append(cell(log.getPerson())).append(',').append(cell(methodName(log.getMethod())))
                    .append(',').append(cell(log.getMethod())).append("\r\n");
        }
        return out.toString();
    }
    private static String cell(String value) {
        if (value == null) value = "";
        String trimmed = value.trim();
        if ((!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0)
                || value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n")) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
