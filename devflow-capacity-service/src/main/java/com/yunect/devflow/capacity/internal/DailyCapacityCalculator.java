package com.yunect.devflow.capacity.internal;

import com.yunect.devflow.capacity.api.DailyCapacity;
import com.yunect.devflow.capacity.api.DailyCapacityCalculationPort;
import com.yunect.devflow.project.api.ProjectRef;
import java.math.BigDecimal;
import java.util.Map;

public final class DailyCapacityCalculator implements DailyCapacityCalculationPort {
    @Override public DailyCapacity calculate(BigDecimal standard,BigDecimal leave,BigDecimal overtime,Map<ProjectRef,BigDecimal> reported,boolean reportingDataComplete){
        nonnegative(standard);nonnegative(leave);nonnegative(overtime);
        if(standard!=null && leave!=null && leave.compareTo(standard)>0)throw new IllegalArgumentException("leave exceeds standard hours");
        if(reported==null)throw new IllegalArgumentException("reported hours must be supplied");
        BigDecimal total=BigDecimal.ZERO;
        for(var entry:reported.entrySet()){if(entry.getKey()==null || entry.getValue()==null)throw new IllegalArgumentException("invalid project hours");nonnegative(entry.getValue());total=total.add(entry.getValue());}
        if(standard==null || leave==null || overtime==null)return new DailyCapacity(null,reported,total,null,null);
        BigDecimal available=standard.subtract(leave).add(overtime);
        if(!reportingDataComplete)return new DailyCapacity(available,reported,total,null,null);
        BigDecimal difference=available.subtract(total);
        return new DailyCapacity(available,reported,total,difference.max(BigDecimal.ZERO),difference.negate().max(BigDecimal.ZERO));
    }
    private static void nonnegative(BigDecimal hours){if(hours!=null && hours.signum()<0)throw new IllegalArgumentException("hours must not be negative");}
}
