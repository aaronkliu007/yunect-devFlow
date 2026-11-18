package com.yunect.devflow.app;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.yunect.foundation.web.ApiResponse;

import java.util.Objects;

@RestController
@RequestMapping("/api/v1/system")
public final class AssemblyStatusController {

    private final AssemblyStatus status;

    public AssemblyStatusController(AssemblyStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    @GetMapping("/assembly")
    public ApiResponse<AssemblyStatus> assembly() {
        return ApiResponse.success(status);
    }
}
