package com.yunect.devflow.workitem.api;

import java.nio.charset.StandardCharsets;

public record WorkItemDetails(String description, String reproduction, String expected, String actual) {
    public WorkItemDetails {
        description = checked(description); reproduction = checked(reproduction); expected = checked(expected); actual = checked(actual);
    }
    private static String checked(String value) {
        if (value == null) return "";
        if (value.getBytes(StandardCharsets.UTF_8).length > 65535) throw new IllegalArgumentException("detail field too long");
        return value;
    }
    public static WorkItemDetails empty() { return new WorkItemDetails("", "", "", ""); }
}
