package com.yunect.devflow.project.api;
import java.util.List;
public record ProjectManagedInvitationPage(List<ProjectInvitation> items,ProjectManagedInvitationCursor nextCursor) {
    public ProjectManagedInvitationPage { items=List.copyOf(items); }
}
