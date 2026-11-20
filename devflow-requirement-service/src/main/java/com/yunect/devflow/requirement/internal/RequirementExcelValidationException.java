package com.yunect.devflow.requirement.internal;

import java.util.List;

public final class RequirementExcelValidationException extends IllegalArgumentException {
 private final List<String> errors;
 public RequirementExcelValidationException(List<String> errors){super("需求表格存在无效数据");this.errors=List.copyOf(errors);}
 public List<String> errors(){return errors;}
}
