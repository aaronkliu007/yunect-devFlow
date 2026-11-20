package com.yunect.devflow.project.api;
import java.time.LocalDate;
import java.util.UUID;
public record ProjectIteration(UUID id,String name,LocalDate startDate,LocalDate endDate,String status,long revision) {}
