package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.Map;
/** Recorded execution counts in [fromInclusive, toExclusive), including repeated executions. */
public interface TestExecutionMetricsPort {
 Map<String,Long> executionCountsWithin(TrustedRequestContext actor,ProjectRef project,Instant fromInclusive,Instant toExclusive);
}
