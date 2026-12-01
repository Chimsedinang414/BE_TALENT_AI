package com.searchjob.company.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LocationUpsertRequest(@NotBlank @Size(max = 255) String name,
                                    @Size(max = 100) String region) {}
