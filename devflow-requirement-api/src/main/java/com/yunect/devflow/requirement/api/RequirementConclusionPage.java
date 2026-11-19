package com.yunect.devflow.requirement.api;

import java.util.List;

public record RequirementConclusionPage(List<RequirementConclusion> items, Long nextBefore) {}
