package com.yunect.devflow.time.api;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
public record TimeEntryHistory(long version, String action, String actorIssuer, String actorSubject, String reason, LocalDate previousDate, BigDecimal previousHours, String previousActivity, String previousDescription, LocalDate currentDate, BigDecimal currentHours, String currentActivity, String currentDescription, Instant changedAt) {}
