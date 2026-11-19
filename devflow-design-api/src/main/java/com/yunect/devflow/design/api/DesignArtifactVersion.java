package com.yunect.devflow.design.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record DesignArtifactVersion(UUID id,long version,UUID requirementId,long requirementVersion,String title,String url,String notes,String actorIssuer,String actorSubject,LocalDateTime createdAt) {}
