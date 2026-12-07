package com.yunect.devflow.code.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface GitLabBackfillPort {
 record Recovery(int added,int total,boolean candidateOverflow){}
 Recovery recover(TrustedRequestContext actor,ProjectRef project,UUID repository,UUID event);
}
