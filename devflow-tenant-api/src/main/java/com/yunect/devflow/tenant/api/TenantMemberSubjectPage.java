package com.yunect.devflow.tenant.api;

import java.util.List;

public record TenantMemberSubjectPage(List<String> subjects,String nextSubject) {
    public TenantMemberSubjectPage { subjects=List.copyOf(subjects); }
}
