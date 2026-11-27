package com.yunect.devflow.baseline.api;
import java.math.BigDecimal;
import java.util.List;
public record BaselineLedger(BigDecimal currentPersonDays,List<BaselineAdjustment> adjustments,Long nextCursor) {public BaselineLedger {adjustments=List.copyOf(adjustments);}}
