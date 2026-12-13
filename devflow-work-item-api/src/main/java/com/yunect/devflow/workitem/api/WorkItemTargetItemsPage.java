package com.yunect.devflow.workitem.api;
import java.util.List;
import java.util.UUID;
public record WorkItemTargetItemsPage(List<Item> items,UUID nextCursor) {
 public WorkItemTargetItemsPage {items=List.copyOf(items);}
 public record Item(UUID id,String title,String type,String status,String severity) {
  public Item(UUID id,String title,String type,String status){this(id,title,type,status,null);}
 }
}
