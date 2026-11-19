package com.yunect.devflow.test.api;
import java.util.UUID;
public record TestPlan(UUID id, String title, String status, long version) {}
