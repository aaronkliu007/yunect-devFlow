package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.HashSet;
import java.util.UUID;

/** Bounded, permission-checked export; all reads use the time module's public API. */
final class TimeEntryCsvExport {
    private static final int LIMIT = 10_000;
    private final TimeEntryService entries;
    private final WorkItemQueryService workItems;
    TimeEntryCsvExport(TimeEntryService entries) { this(entries,null); }
    TimeEntryCsvExport(TimeEntryService entries,WorkItemQueryService workItems) { this.entries = Objects.requireNonNull(entries);this.workItems=workItems; }
    String export(TrustedRequestContext context, ProjectRef project, TimeEntryFilter filter, boolean projectWide) {
        var csv = new StringBuilder("\uFEFF登记内部标识,人员身份来源,人员账号,工作项编号,工作项内部标识,工作日期,小时,工作类型,工作内容,状态,版本\r\n");
        String cursor = null; int count = 0; var seenIds = new HashSet<UUID>(); var seenCursors = new HashSet<String>();
        do {
            var page = projectWide ? entries.projectPage(context, project, filter, cursor, 100) : entries.myPage(context, project, filter, cursor, 100);
            var codes=new HashMap<UUID,String>();
            if(workItems!=null && !page.items().isEmpty()) {
                var ids=page.items().stream().map(row->row.entry().workItemId().value()).distinct().toList();
                try {
                    Map<UUID,Long> numbers=workItems.publicNumbers(context,project,ids);var items=workItems.batchWithPlans(context,project,ids);
                    for(var id:ids){var number=numbers.get(id);var item=items.get(id);if(number!=null && number>0 && item!=null && item.item().type()!=null)codes.put(id,PublicObjectCode.format(item.item().type()==WorkItemType.DEFECT?"BUG":"TASK",numbers,id));}
                } catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
                catch(RuntimeException unavailable) { codes.clear(); }
            }
            for (var row : page.items()) {
                if (++count > LIMIT) throw new IllegalArgumentException("export too large; narrow the date range");
                var e = row.entry();
                if (!seenIds.add(e.id())) throw new IllegalArgumentException("duplicate time entry in export");
                csv.append(cell(e.id().toString())).append(',').append(cell(row.actorIssuer())).append(',').append(cell(row.actorSubject())).append(',')
                    .append(cell(codes.getOrDefault(e.workItemId().value(),"编号不可用"))).append(',').append(cell(e.workItemId().value().toString())).append(',').append(cell(e.workDate().toString())).append(',').append(cell(e.hours().toPlainString())).append(',')
                    .append(cell(e.activity())).append(',').append(cell(e.description())).append(',').append(cell(e.voided() ? "已作废" : "有效")).append(',').append(e.version()).append("\r\n");
            }
            String next = page.nextCursor();
            if (next != null && (page.items().isEmpty() || count >= LIMIT || !seenCursors.add(next))) throw new IllegalArgumentException("export too large or invalid cursor; narrow the date range");
            cursor = next;
        } while (cursor != null);
        return csv.toString();
    }
    static String cell(String value) {
        String text = value == null ? "" : value;
        String stripped = text.stripLeading();
        if ((!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) || (!text.isEmpty() && "\t\r\n".indexOf(text.charAt(0)) >= 0)) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
