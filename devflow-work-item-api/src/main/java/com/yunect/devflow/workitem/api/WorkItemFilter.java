package com.yunect.devflow.workitem.api;

public record WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword, java.util.UUID iterationId, WorkItemPriority priority, java.time.LocalDate dueFrom, java.time.LocalDate dueTo, boolean unfinished, boolean unassigned, java.util.UUID customFieldId, String customFieldValue, String severity, boolean customFieldEmpty) {
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String issuer, String subject, String keyword, java.util.UUID iteration, WorkItemPriority priority, java.time.LocalDate from, java.time.LocalDate to, boolean unfinished, boolean unassigned, java.util.UUID field, String value, String severity) { this(type,status,issuer,subject,keyword,iteration,priority,from,to,unfinished,unassigned,field,value,severity,false); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String issuer, String subject, String keyword, java.util.UUID iteration, WorkItemPriority priority, java.time.LocalDate from, java.time.LocalDate to, boolean unfinished, boolean unassigned, java.util.UUID field, String value) { this(type,status,issuer,subject,keyword,iteration,priority,from,to,unfinished,unassigned,field,value,null); }
    public WorkItemFilter(WorkItemType type,WorkItemStatus status,String issuer,String subject,String keyword,java.util.UUID iteration,WorkItemPriority priority,java.time.LocalDate from,java.time.LocalDate to,boolean unfinished,boolean unassigned) { this(type,status,issuer,subject,keyword,iteration,priority,from,to,unfinished,unassigned,null,null); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String issuer, String subject, String keyword, java.util.UUID iteration, WorkItemPriority priority, java.time.LocalDate from, java.time.LocalDate to, boolean unfinished) { this(type,status,issuer,subject,keyword,iteration,priority,from,to,unfinished,false); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String issuer, String subject, String keyword, java.util.UUID iteration, WorkItemPriority priority, java.time.LocalDate from, java.time.LocalDate to) { this(type,status,issuer,subject,keyword,iteration,priority,from,to,false); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword, java.util.UUID iterationId, WorkItemPriority priority) { this(type,status,assigneeIssuer,assigneeSubject,keyword,iterationId,priority,null,null); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword) { this(type,status,assigneeIssuer,assigneeSubject,keyword,null,null); }
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword, java.util.UUID iterationId) { this(type,status,assigneeIssuer,assigneeSubject,keyword,iterationId,null); }
    public WorkItemFilter {
        if (severity != null && !java.util.Set.of("CRITICAL", "MAJOR", "NORMAL", "MINOR", "UNSET").contains(severity)) throw new IllegalArgumentException("invalid severity");
        if (unfinished && status != null) throw new IllegalArgumentException("status and unfinished are mutually exclusive");
        assigneeIssuer = clean(assigneeIssuer); assigneeSubject = clean(assigneeSubject); keyword = clean(keyword);
        customFieldValue = clean(customFieldValue);
        if ((customFieldEmpty && (customFieldId == null || customFieldValue != null)) || (!customFieldEmpty && ((customFieldId == null) != (customFieldValue == null))) || (customFieldValue != null && customFieldValue.length() > 2000)) throw new IllegalArgumentException("field and value are required");
        if (unassigned && (assigneeIssuer != null || assigneeSubject != null)) throw new IllegalArgumentException("unassigned and assignee are mutually exclusive");
        if ((assigneeIssuer == null) != (assigneeSubject == null)) throw new IllegalArgumentException("complete assignee identity required");
        if (assigneeIssuer != null && (assigneeIssuer.length() > 255 || assigneeSubject.length() > 255)) throw new IllegalArgumentException("assignee identity too long");
        if (keyword != null && keyword.length() > 120) throw new IllegalArgumentException("keyword too long");
        if ((dueFrom != null && (dueFrom.getYear() < 1000 || dueFrom.getYear() > 9999)) || (dueTo != null && (dueTo.getYear() < 1000 || dueTo.getYear() > 9999))) throw new IllegalArgumentException("date out of range");
        if (dueFrom != null && dueTo != null && dueFrom.isAfter(dueTo)) throw new IllegalArgumentException("invalid date range");
    }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.strip(); }
}
