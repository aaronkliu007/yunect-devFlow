package com.yunect.devflow.requirement.internal;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.yunect.foundation.excel.ExcelCodec;
import org.yunect.foundation.excel.ExcelImportOptions;
import org.yunect.foundation.excel.ExcelSecurityPolicy;
import org.yunect.foundation.excel.annotation.ExcelColumn;
import org.yunect.foundation.excel.importing.ImportUniqueKeyResolver;

/** Explicit identifiers and baseline versions prevent accidental matching by title. */
public final class RequirementExcelUpdateTemplate {
 static final String PRESERVE_LONG_DESCRIPTION="【原描述过长未导出，将保留原文；请勿编辑此单元格】";
 private final ExcelCodec codec=new ExcelCodec(new ExcelSecurityPolicy(500,4,2*1024*1024,32767),ImportUniqueKeyResolver.none());
 public static final class Row {
  @ExcelColumn(name="需求编号",order=1) public String number;
  @ExcelColumn(name="基线版本",order=2) public String version;
  @ExcelColumn(name="标题",order=3) public String title;
  @ExcelColumn(name="描述",order=4) public String description;
  public Row() {}
 }
 record Parsed(long number,long version,String title,String description) {}
 byte[] export(List<Row> rows){var out=new ByteArrayOutputStream();codec.writeXlsx(rows,Row.class,out);return out.toByteArray();}
 List<Parsed> preview(String filename,InputStream content){
  var parsed=codec.readXlsx(content,Row.class,new ExcelImportOptions(filename));
  if(!parsed.success())throw new IllegalArgumentException("无法解析需求更新表："+String.join("；",parsed.errors()));
  var errors=new ArrayList<String>();var result=new ArrayList<Parsed>();var numbers=new HashSet<Long>();int n=0;
  for(var row:parsed.rows()){
   if(blank(row.number)&&blank(row.version)&&blank(row.title)&&blank(row.description))continue;n++;
   long number=0,version=0;
   try{var text=row.number==null?"":row.number.trim().toUpperCase(java.util.Locale.ROOT);if(!text.matches("REQ-[0-9]{1,18}"))throw new IllegalArgumentException();number=Long.parseLong(text.substring(4));if(number<1)throw new IllegalArgumentException();}catch(RuntimeException e){errors.add("第 "+n+" 条：需求编号格式无效。");}
   try{var text=row.version==null?"":row.version.trim();if(text.matches("[0-9]{1,18}\\.0+"))text=text.substring(0,text.indexOf('.'));if(!text.matches("[0-9]{1,18}"))throw new IllegalArgumentException();version=Long.parseLong(text);if(version<1)throw new IllegalArgumentException();}catch(RuntimeException e){errors.add("第 "+n+" 条：基线版本无效。");}
   if(number>0&&!numbers.add(number))errors.add("第 "+n+" 条：需求编号重复。");
   if(blank(row.title)||row.title.length()>255)errors.add("第 "+n+" 条：标题不能为空或超过 255 个字符。");
   var description=row.description==null?"":row.description;
   if(description.getBytes(StandardCharsets.UTF_8).length>262144)errors.add("第 "+n+" 条：描述超过大小限制。");
   result.add(new Parsed(number,version,row.title,description));
  }
  if(!errors.isEmpty())throw new RequirementExcelValidationException(errors);
  return List.copyOf(result);
 }
 private static boolean blank(String value){return value==null||value.isBlank();}
}
