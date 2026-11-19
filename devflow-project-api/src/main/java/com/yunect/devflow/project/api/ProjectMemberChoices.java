package com.yunect.devflow.project.api;

import java.util.List;

public record ProjectMemberChoices(List<ProjectMemberChoice> members, boolean incomplete) {
    public ProjectMemberChoices { members = List.copyOf(members); }
}
