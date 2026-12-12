package com.yunect.devflow.requirement.internal;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.yunect.foundation.excel.ExcelCodec;
import org.yunect.foundation.excel.ExcelSecurityPolicy;
import org.yunect.foundation.excel.importing.ImportUniqueKeyResolver;
import static org.junit.jupiter.api.Assertions.*;

class RequirementExcelTemplateTest {
 @Test void templateProducesAnEmptyPreviewAndRejectsNonExcel(){
  var template=new RequirementExcelTemplate();
  assertTrue(template.preview("requirements.xlsx",new ByteArrayInputStream(template.template())).isEmpty());
  assertThrows(IllegalArgumentException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(new byte[]{1,2,3})));
 }
 @Test void previewsTemplateRowsAndRejectsAnEmptyTitle(){
  var template=new RequirementExcelTemplate();var codec=new ExcelCodec(ExcelSecurityPolicy.defaults(),ImportUniqueKeyResolver.none());
  var row=new RequirementExcelTemplate.Row();row.title="客户验收";row.description="确认结果";var bytes=new ByteArrayOutputStream();codec.writeXlsx(List.of(row),RequirementExcelTemplate.Row.class,bytes);
  var result=template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray()));assertEquals(1,result.size());assertEquals("客户验收",result.getFirst().title);assertEquals("确认结果",result.getFirst().description);
  row.title=" ";bytes.reset();codec.writeXlsx(List.of(row),RequirementExcelTemplate.Row.class,bytes);assertThrows(IllegalArgumentException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())));
 }
 @Test void acceptsOptionalEmptyDescriptions(){
  var template=new RequirementExcelTemplate();var codec=new ExcelCodec(ExcelSecurityPolicy.defaults(),ImportUniqueKeyResolver.none());var row=new RequirementExcelTemplate.Row();row.title="仅标题";row.description="";var bytes=new ByteArrayOutputStream();codec.writeXlsx(List.of(row),RequirementExcelTemplate.Row.class,bytes);
  var rows=template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray()));assertEquals("",rows.getFirst().description);
 }
 @Test void rejectsUnexpectedHeadersAndFormulas() throws Exception {
  var template=new RequirementExcelTemplate();var bytes=new ByteArrayOutputStream();
  try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook()){
   var sheet=workbook.createSheet();var header=sheet.createRow(0);header.createCell(0).setCellValue("错误标题");header.createCell(1).setCellValue("描述");var row=sheet.createRow(1);row.createCell(0).setCellValue("需求");row.createCell(1).setCellValue("说明");workbook.write(bytes);
   assertThrows(IllegalArgumentException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())));
   bytes.reset();header.getCell(0).setCellValue("标题");row.getCell(0).setCellFormula("1+1");workbook.write(bytes);
   assertThrows(IllegalArgumentException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())));
  }
 }
 @Test void identifiesAllInvalidDataRowsWithoutCountingBlankRows(){
  var template=new RequirementExcelTemplate();var codec=new ExcelCodec(ExcelSecurityPolicy.defaults(),ImportUniqueKeyResolver.none());var first=new RequirementExcelTemplate.Row();first.title=" ";first.description="说明一";var blank=new RequirementExcelTemplate.Row();blank.title="";blank.description="";var second=new RequirementExcelTemplate.Row();second.title=" ";second.description="说明二";var bytes=new ByteArrayOutputStream();codec.writeXlsx(List.of(first,blank,second),RequirementExcelTemplate.Row.class,bytes);
  var error=assertThrows(RequirementExcelValidationException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())));assertEquals(List.of("第 1 条：标题不能为空或超过 255 个字符。","第 2 条：标题不能为空或超过 255 个字符。"),error.errors());
 }
 @Test void rejectsIdenticalRowsButAllowsSameTitleWithDifferentDescription(){
  var template=new RequirementExcelTemplate();var codec=new ExcelCodec(ExcelSecurityPolicy.defaults(),ImportUniqueKeyResolver.none());
  var first=new RequirementExcelTemplate.Row();first.title="客户验收";first.description="确认结果";
  var other=new RequirementExcelTemplate.Row();other.title="客户验收";other.description="确认范围";
  var duplicate=new RequirementExcelTemplate.Row();duplicate.title="客户验收";duplicate.description="确认结果";
  var bytes=new ByteArrayOutputStream();codec.writeXlsx(List.of(first,other),RequirementExcelTemplate.Row.class,bytes);
  assertEquals(2,template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())).size());
  bytes.reset();codec.writeXlsx(List.of(first,other,duplicate),RequirementExcelTemplate.Row.class,bytes);
  var error=assertThrows(RequirementExcelValidationException.class,()->template.preview("requirements.xlsx",new ByteArrayInputStream(bytes.toByteArray())));
  assertEquals(List.of("第 3 条：标题和描述与第 1 条重复。"),error.errors());
 }
}
