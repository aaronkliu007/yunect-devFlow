package com.yunect.devflow.workitem.api;

public record WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword, java.util.UUID iterationId) {
    public WorkItemFilter(WorkItemType type, WorkItemStatus status, String assigneeIssuer, String assigneeSubject, String keyword) { this(type,status,assigneeIssuer,assigneeSubject,keyword,null); }
    public WorkItemFilter {
        assigneeIssuer = clean(assigneeIssuer); assigneeSubject = clean(assigneeSubject); keyword = clean(keyword);
        if ((assigneeIssuer == null) != (assigneeSubject == null)) throw new IllegalArgumentException("complete assignee identity required");
        if (assigneeIssuer != null && (assigneeIssuer.length() > 255 || assigneeSubject.length() > 255)) throw new IllegalArgumentException("assignee identity too long");
        if (keyword != null && keyword.length() > 120) throw new IllegalArgumentException("keyword too long");
    }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.strip(); }
}
