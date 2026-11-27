package com.searchjob.company.application.dto.response;

public record IndustryResponse(

        Long id,

        String name,

        String description,

        Long companyCount
) {
    public IndustryResponse(Long id, String name, String description) {
        this(id, name, description, 0L);
    }
}
