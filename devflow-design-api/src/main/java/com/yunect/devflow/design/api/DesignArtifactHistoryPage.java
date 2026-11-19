package com.yunect.devflow.design.api;
import java.util.List;
public record DesignArtifactHistoryPage(List<DesignArtifactVersion> items,Long nextCursor){public DesignArtifactHistoryPage{items=List.copyOf(items);}}
