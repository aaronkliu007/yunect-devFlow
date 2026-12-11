package com.yunect.devflow.code.internal;
import java.util.*;
import java.util.regex.Pattern;
/** Parse explicit references; callers choose which kinds are safe to resolve. */
public final class GitLabReferenceParser {
 private static final Pattern MARKER=Pattern.compile("(?<![\\p{L}&&[^\\p{IsHan}]])(?<![\\p{N}_])#([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?![\\p{L}&&[^\\p{IsHan}]])(?![\\p{N}_-])");
 private static final Pattern NUMBER=Pattern.compile("(?<![\\p{L}\\p{N}_])#([1-9][0-9]{0,18})(?![\\p{L}\\p{N}_-])");
 private static final Pattern CODE=Pattern.compile("(?i)(?<![\\p{L}&&[^\\p{IsHan}]])(?<![\\p{N}_#-])#?(REQ|TASK|BUG|CASE|DESIGN)-([0-9]{1,19})(?![\\p{L}&&[^\\p{IsHan}]])(?![\\p{N}_-])");
 public record Result(List<UUID> ids,boolean truncated){public Result{ids=List.copyOf(ids);}}
 public record Numbers(List<Long> ids,boolean truncated){public Numbers{ids=List.copyOf(ids);}}
 public record Code(String type,long number){}
 public record Codes(List<Code> ids,boolean truncated){public Codes{ids=List.copyOf(ids);}}
 private GitLabReferenceParser(){}
 public static Result parse(String message){return parse(message,50);}
 static Result parse(String message,int limit){if(message==null||limit<1||limit>1000)throw new IllegalArgumentException("invalid input");var ids=new LinkedHashSet<UUID>();var matcher=MARKER.matcher(message);while(matcher.find()){var id=UUID.fromString(matcher.group(1));if(!ids.contains(id)&&ids.size()==limit)return new Result(List.copyOf(ids),true);ids.add(id);}return new Result(List.copyOf(ids),false);}
 public static Numbers parseNumbers(String message){if(message==null)throw new IllegalArgumentException("message required");var ids=new LinkedHashSet<Long>();var matcher=NUMBER.matcher(message);while(matcher.find()){long id;try{id=Long.parseLong(matcher.group(1));}catch(NumberFormatException invalid){continue;}if(!ids.contains(id)&&ids.size()==50)return new Numbers(List.copyOf(ids),true);ids.add(id);}return new Numbers(List.copyOf(ids),false);}
 public static Codes parseCodes(String message){return parseCodes(message,50);}
 static Codes parseCodes(String message,int limit){if(message==null||limit<1||limit>1000)throw new IllegalArgumentException("invalid input");var ids=new LinkedHashSet<Code>();var matcher=CODE.matcher(message);while(matcher.find()){long id;try{id=Long.parseLong(matcher.group(2));}catch(NumberFormatException invalid){continue;}if(id<1)continue;var code=new Code(matcher.group(1).toUpperCase(Locale.ROOT),id);if(!ids.contains(code)&&ids.size()==limit)return new Codes(List.copyOf(ids),true);ids.add(code);}return new Codes(List.copyOf(ids),false);}
}
