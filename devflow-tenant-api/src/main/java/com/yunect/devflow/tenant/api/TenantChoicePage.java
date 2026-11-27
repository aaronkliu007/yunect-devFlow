package com.yunect.devflow.tenant.api;
import java.util.List;
/** The cursor is the last tenant identifier returned, not an authorization grant. */
public record TenantChoicePage(List<TenantChoice> items,String nextCursor,boolean incomplete){public TenantChoicePage{items=List.copyOf(items);}}
