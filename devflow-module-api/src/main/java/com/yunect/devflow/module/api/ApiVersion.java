package com.yunect.devflow.module.api;

public record ApiVersion(int major, int minor, int patch) {

    public ApiVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("API version components must be non-negative");
        }
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}

