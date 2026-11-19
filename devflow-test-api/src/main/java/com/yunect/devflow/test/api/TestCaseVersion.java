package com.yunect.devflow.test.api;
import java.util.UUID;
public record TestCaseVersion(UUID id, long version, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {}
