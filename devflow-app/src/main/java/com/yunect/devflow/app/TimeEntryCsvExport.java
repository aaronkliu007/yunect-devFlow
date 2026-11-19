package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.*;
import java.util.Objects;

/** Bounded, permission-checked export; all reads use the time module's public API. */
final class TimeEntryCsvExport {
    private static final int LIMIT = 10_000;
    private final TimeEntryService entries;
    TimeEntryCsvExport(TimeEntryService entries) { this.entries = Objects.requireNonNull(entries); }
    String export(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, boolean projectWide) {
        var csv = new StringBuilder("\uFEFF登记编号,人员身份来源,人员账号,工作项编号,工作日期,小时,工作类型,工作内容,状态,版本\r\n");
        String cursor = null; int count = 0;
        do {
            var page = projectWide ? entries.projectPage(context, project, filter, cursor, 100) : entries.myPage(context, project, filter, cursor, 100);
            for (var row : page.items()) {
                if (++count > LIMIT) throw new IllegalArgumentException("export too large; narrow the date range");
                var e = row.entry();
                csv.append(cell(e.id().toString())).append(',').append(cell(row.actorIssuer())).append(',').append(cell(row.actorSubject())).append(',')
                    .append(cell(e.workItemId().value().toString())).append(',').append(cell(e.workDate().toString())).append(',').append(cell(e.hours().toPlainString())).append(',')
                    .append(cell(e.activity())).append(',').append(cell(e.description())).append(',').append(cell(e.voided() ? "已作废" : "有效")).append(',').append(e.version()).append("\r\n");
            }
            String next = page.nextCursor();
            if (next != null && (page.items().isEmpty() || count >= LIMIT || next.equals(cursor))) throw new IllegalArgumentException("export too large or invalid cursor; narrow the date range");
            cursor = next;
        } while (cursor != null);
        return csv.toString();
    }
    private static String cell(String value) {
        String text = value == null ? "" : value;
        String stripped = text.stripLeading();
        if ((!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) || (!text.isEmpty() && "\t\r\n".indexOf(text.charAt(0)) >= 0)) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
