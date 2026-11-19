package com.yunect.devflow.tenant.api;
import java.util.List;
public record TenantChoices(List<TenantChoice> items, boolean incomplete) { public TenantChoices { items = List.copyOf(items); } }
