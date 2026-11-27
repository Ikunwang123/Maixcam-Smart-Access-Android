package com.example.maixcam;

import com.example.maixcam.model.AccessLog;
import com.example.maixcam.utils.AccessReport;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

public class AccessReportTest {
    private AccessLog log(String person, String method, long time) {
        AccessLog log = new AccessLog(); log.setPerson(person); log.setMethod(method); log.setTime(time); return log;
    }
    @Test public void alertsAreNotCountedAsOpenings() {
        List<AccessLog> logs = Arrays.asList(log("远程开门", "remote", 10), log("张三", "auto_face", 11),
                log("张三", "face", 12), log("陌生人", "stranger_alert", 13));
        assertArrayEquals(new int[]{4, 3, 1, 1}, AccessReport.counts(logs));
    }
    @Test public void filtersUseInclusiveStartExclusiveEndAndKeyword() {
        List<AccessLog> logs = Arrays.asList(log("Alice", "auto_face", 100), log("Alice", "remote", 110),
                log("Alice", "face", 200), log("Bob", "face", 150));
        List<AccessLog> filtered = AccessReport.filter(logs, 100, 200, 2, " ali ");
        assertEquals(1, filtered.size()); assertEquals(100, filtered.get(0).getTime());
        assertTrue(AccessReport.filter(logs, 1000, 2000, 0, "").isEmpty());
    }
    @Test public void csvPreservesChineseQuotesAndNeutralizesFormulaCells() {
        String csv = AccessReport.csv(Arrays.asList(log("张,\"三\"\n访客", "face", 0), log("=1+1", "remote", 0)));
        assertTrue(csv.startsWith("\uFEFF"));
        assertTrue(csv.contains("\"张,\"\"三\"\"\n访客\""));
        assertTrue(csv.contains("\"'=1+1\""));
        assertTrue(csv.endsWith("\r\n"));
    }
    @Test public void localDayStartsAtMidnightInShanghai() {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            Calendar now = Calendar.getInstance(); now.set(2026, Calendar.NOVEMBER, 27, 23, 59, 59);
            Calendar start = Calendar.getInstance(); start.setTimeInMillis(AccessReport.dayStart(now.getTimeInMillis()));
            assertEquals(27, start.get(Calendar.DAY_OF_MONTH)); assertEquals(0, start.get(Calendar.HOUR_OF_DAY));
            assertEquals(0, start.get(Calendar.MILLISECOND));
        } finally { TimeZone.setDefault(previous); }
    }
}
