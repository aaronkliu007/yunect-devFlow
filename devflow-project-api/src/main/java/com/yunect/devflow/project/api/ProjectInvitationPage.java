package com.yunect.devflow.project.api;

import java.util.List;

public record ProjectInvitationPage(List<ProjectInvitation> items, ProjectInvitationCursor nextCursor) {
    public ProjectInvitationPage { items = List.copyOf(items); }
}
