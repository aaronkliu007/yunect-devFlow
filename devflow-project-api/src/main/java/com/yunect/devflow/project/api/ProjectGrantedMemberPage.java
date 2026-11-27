package com.yunect.devflow.project.api;

import java.util.List;

public record ProjectGrantedMemberPage(List<ProjectGrantedMember> items,ProjectMemberCursor nextCursor) {
    public ProjectGrantedMemberPage { items=List.copyOf(items); }
}
