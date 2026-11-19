package com.yunect.devflow.personal.api;
import java.util.*;
public record WorkbenchPreferences(long revision,String preset,List<String> order,Set<String> hidden){
 public WorkbenchPreferences{order=List.copyOf(order);hidden=Set.copyOf(hidden);}
}
