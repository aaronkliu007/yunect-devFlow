package com.yunect.devflow.project.api;
import java.time.LocalDate;
import java.util.UUID;
public record ProjectMilestone(UUID id, String name, LocalDate plannedDate, String status, long revision) {}
