package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.request.LocationUpsertRequest;
import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.dto.response.LocationUsageResponse;
import com.searchjob.company.application.port.in.LocationUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/locations")
@Tag(name = "Admin Location Management")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminLocationController {
    private final LocationUseCase locations;

    public AdminLocationController(LocationUseCase locations) {
        this.locations = locations;
    }

    @GetMapping
    @Operation(summary = "List company locations ordered by name and ID")
    public ApiResponse<List<LocationResponse>> list() {
        return ApiResponse.success(locations.listAll());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a company location")
    public ApiResponse<LocationResponse> get(@PathVariable Long id) {
        return ApiResponse.success(locations.getById(id));
    }

    @GetMapping("/{id}/usage")
    @Operation(summary = "Count all companies referencing a location, including suspended companies")
    public ApiResponse<LocationUsageResponse> usage(@PathVariable Long id) {
        return ApiResponse.success(locations.usage(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a company location")
    public ApiResponse<LocationResponse> create(@Valid @RequestBody LocationUpsertRequest request,
            @AuthenticationPrincipal UUID adminId, HttpServletRequest servletRequest) {
        return ApiResponse.success(locations.create(RequestMapper.command(request), adminId,
                WebMapping.context(servletRequest)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a company location")
    public ApiResponse<LocationResponse> update(@PathVariable Long id,
            @Valid @RequestBody LocationUpsertRequest request,
            @AuthenticationPrincipal UUID adminId, HttpServletRequest servletRequest) {
        return ApiResponse.success(locations.update(id, RequestMapper.command(request), adminId,
                WebMapping.context(servletRequest)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a location only when no company references it")
    public ApiResponse<Void> delete(@PathVariable Long id,
            @AuthenticationPrincipal UUID adminId, HttpServletRequest servletRequest) {
        locations.delete(id, adminId, WebMapping.context(servletRequest));
        return ApiResponse.success(null);
    }
}
