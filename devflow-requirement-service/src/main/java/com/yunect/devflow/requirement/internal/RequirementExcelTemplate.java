package com.yunect.devflow.requirement.internal;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.yunect.foundation.excel.ExcelCodec;
import org.yunect.foundation.excel.ExcelImportOptions;
import org.yunect.foundation.excel.ExcelSecurityPolicy;
import org.yunect.foundation.excel.annotation.ExcelColumn;
import org.yunect.foundation.excel.importing.ImportUniqueKeyResolver;

/** DevFlow 自有需求模板；仅解析，不直接写入需求。 */
public final class RequirementExcelTemplate {
 private final ExcelCodec codec=new ExcelCodec(new ExcelSecurityPolicy(500,2,2*1024*1024,32767),ImportUniqueKeyResolver.none());
 public static final class Row {
  @ExcelColumn(name="标题",order=1) public String title;
  @ExcelColumn(name="描述",order=2) public String description;
  public Row() {}
 }
 public byte[] template(){var out=new ByteArrayOutputStream();codec.writeXlsx(List.of(),Row.class,out);return out.toByteArray();}
 public List<Row> preview(String filename,InputStream content){
  var parsed=codec.readXlsx(content,Row.class,new ExcelImportOptions(filename));
  if(!parsed.success())throw new IllegalArgumentException("无法解析需求模板："+String.join("；",parsed.errors()));
  var errors=new java.util.ArrayList<String>();var rows=new java.util.ArrayList<Row>();var firstOccurrence=new java.util.HashMap<List<String>,Integer>();int number=0;
  for(var row:parsed.rows()){
   if((row.title==null || row.title.isBlank()) && (row.description==null || row.description.isBlank()))continue;
   number++;
   if(row.title==null || row.title.isBlank() || row.title.length()>255)errors.add("第 "+number+" 条：标题不能为空或超过 255 个字符。");
   if(row.description==null)row.description="";
   if(row.description.getBytes(StandardCharsets.UTF_8).length>262144)errors.add("第 "+number+" 条：描述超过大小限制。");
   if(row.title!=null && !row.title.isBlank()){
    var first=firstOccurrence.putIfAbsent(List.of(row.title,row.description),number);
    if(first!=null)errors.add("第 "+number+" 条：标题和描述与第 "+first+" 条重复。");
   }
   rows.add(row);
  }
  if(!errors.isEmpty())throw new RequirementExcelValidationException(errors);
  return List.copyOf(rows);
 }
}
