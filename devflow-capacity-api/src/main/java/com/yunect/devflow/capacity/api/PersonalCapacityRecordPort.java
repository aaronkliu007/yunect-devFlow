package com.yunect.devflow.capacity.api;
import com.yunect.devflow.security.api.SubjectRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
public interface PersonalCapacityRecordPort {
 PersonalCapacityRecord get(SubjectRef user,LocalDate date);
 List<PersonalCapacityRecord> history(SubjectRef user,LocalDate date);
 PersonalCapacityRecord save(SubjectRef user,LocalDate date,UUID request,long expected,BigDecimal standard,BigDecimal leave,BigDecimal overtime,String note);
}
