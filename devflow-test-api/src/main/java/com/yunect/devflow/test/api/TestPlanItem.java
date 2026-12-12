package com.yunect.devflow.test.api;
import java.util.UUID;
public record TestPlanItem(UUID caseId, long caseVersion, String title, long currentVersion) {}
