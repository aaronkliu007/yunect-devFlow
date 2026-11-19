package com.yunect.devflow.time.api;
import java.math.BigDecimal;
public record TimeEntrySummaryPerson(String actorIssuer, String actorSubject, long entryCount, BigDecimal hours) {}
