package com.searchjob.auth.adapter.in.web.dto.request;

import com.searchjob.auth.domain.model.RoleName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** Request body for updating a user's assigned roles. */
public record UpdateUserRolesRequest(
        @NotEmpty(message = "Danh sách vai trò không được để trống")
        Set<RoleName> roles,

        @NotBlank(message = "Lý do không được để trống")
        @Size(min = 5, max = 500, message = "Lý do phải từ 5 đến 500 ký tự")
        String reason
) {
}
