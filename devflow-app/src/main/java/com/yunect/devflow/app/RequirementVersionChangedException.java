package com.yunect.devflow.app;

final class RequirementVersionChangedException extends RuntimeException {
    RequirementVersionChangedException() { super("requirement version changed"); }
}
