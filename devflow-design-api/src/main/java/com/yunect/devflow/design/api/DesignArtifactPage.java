package com.yunect.devflow.design.api;
import java.util.List;
import java.util.UUID;
public record DesignArtifactPage(List<DesignArtifactVersion> items,UUID nextCursor){public DesignArtifactPage{items=List.copyOf(items);}}
