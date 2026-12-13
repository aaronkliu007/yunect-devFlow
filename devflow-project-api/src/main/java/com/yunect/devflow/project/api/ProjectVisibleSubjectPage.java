package com.yunect.devflow.project.api;

import java.util.List;

/** A page of currently visible subjects from one issuer; the cursor advances across ineligible entries. */
public record ProjectVisibleSubjectPage(List<String> subjects,String nextSubject) {
    public ProjectVisibleSubjectPage { subjects=List.copyOf(subjects); }
}
