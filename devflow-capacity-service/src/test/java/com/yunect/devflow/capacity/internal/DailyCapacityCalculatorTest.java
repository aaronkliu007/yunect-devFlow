package com.yunect.devflow.capacity.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DailyCapacityCalculatorTest {
 private static BigDecimal h(String value){return new BigDecimal(value);}
 private final ProjectRef a=new ProjectRef(new TenantId("tenant"),"a"),b=new ProjectRef(new TenantId("tenant"),"b");
 private final DailyCapacityCalculator calculator=new DailyCapacityCalculator();
 @Test void missingProjectTimeDoesNotAllocateTheEntireCapacityToAnotherProject(){var result=calculator.calculate(h("8"),h("0"),h("0"),Map.of(a,h("4"),b,h("0")),true);assertEquals(0,h("4").compareTo(result.reportedHours().get(a)));assertEquals(0,h("4").compareTo(result.unattributedHours()));}
 @Test void approvedLeaveAndOvertimeChangeAvailableCapacity(){var result=calculator.calculate(h("8"),h("2"),h("3"),Map.of(a,h("6"),b,h("2")),true);assertEquals(0,h("9").compareTo(result.availableHours()));assertEquals(0,h("1").compareTo(result.unattributedHours()));}
 @Test void unknownAttendanceIsNotConvertedToZero(){var result=calculator.calculate(h("8"),null,h("0"),Map.of(a,h("4")),true);assertNull(result.availableHours());assertNull(result.unattributedHours());assertEquals(0,h("4").compareTo(result.reportedHours().get(a)));}
 @Test void incompleteReportedDataCannotYieldAnUnattributedTotal(){var result=calculator.calculate(h("8"),h("0"),h("0"),Map.of(a,h("4")),false);assertNull(result.unattributedHours());assertNull(result.excessReportedHours());}
 @Test void reportsExcessInsteadOfSilentlyDiscardingIt(){var result=calculator.calculate(h("8"),h("0"),h("0"),Map.of(a,h("7"),b,h("3")),true);assertEquals(0,h("2").compareTo(result.excessReportedHours()));assertEquals(0,h("0").compareTo(result.unattributedHours()));}
 @Test void rejectsNegativeInputsAndLeaveExceedingStandard(){assertThrows(IllegalArgumentException.class,()->calculator.calculate(h("8"),h("9"),h("0"),Map.of(),true));assertThrows(IllegalArgumentException.class,()->calculator.calculate(h("8"),h("0"),h("0"),Map.of(a,h("-1")),true));}
}
