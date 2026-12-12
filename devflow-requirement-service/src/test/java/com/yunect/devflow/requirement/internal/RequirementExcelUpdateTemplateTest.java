package com.yunect.devflow.requirement.internal;

import java.io.ByteArrayInputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequirementExcelUpdateTemplateTest {
 @Test void acceptsAnIntegerBaselineEnteredAsAnExcelNumber() throws Exception {
  var template=new RequirementExcelUpdateTemplate();var row=new RequirementExcelUpdateTemplate.Row();row.number="REQ-00123";row.version="3";row.title="需求";row.description="说明";byte[] data;
  try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(template.export(List.of(row))));var out=new java.io.ByteArrayOutputStream()){book.getSheetAt(0).getRow(1).getCell(1).setCellValue(3d);book.write(out);data=out.toByteArray();}
  assertEquals(3,template.preview("update.xlsx",new ByteArrayInputStream(data)).getFirst().version());
  try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(data));var out=new java.io.ByteArrayOutputStream()){book.getSheetAt(0).getRow(1).getCell(1).setCellValue(3.5d);book.write(out);assertThrows(RequirementExcelValidationException.class,()->template.preview("update.xlsx",new ByteArrayInputStream(out.toByteArray())));}
 }
 @Test void exportedRowsRoundTripAndDuplicateNumbersAreRejected(){
  var template=new RequirementExcelUpdateTemplate();var one=new RequirementExcelUpdateTemplate.Row();one.number="REQ-00123";one.version="3";one.title="需求";one.description="原文";
  var parsed=template.preview("update.xlsx",new ByteArrayInputStream(template.export(List.of(one))));assertEquals(123,parsed.getFirst().number());assertEquals(3,parsed.getFirst().version());
  var other=new RequirementExcelUpdateTemplate.Row();other.number="req-123";other.version="3";other.title="另一标题";other.description="原文";
  var error=assertThrows(RequirementExcelValidationException.class,()->template.preview("update.xlsx",new ByteArrayInputStream(template.export(List.of(one,other)))));assertTrue(error.errors().stream().anyMatch(e->e.contains("需求编号重复")));
 }
}
