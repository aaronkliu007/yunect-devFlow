package com.yunect.devflow.requirement.api;
import java.util.*;
public record RequirementAcceptanceWorkPage(List<Item> items,UUID nextCursor){
 public RequirementAcceptanceWorkPage{items=List.copyOf(items);}
 public record Item(UUID id,long version,String title){}
}
