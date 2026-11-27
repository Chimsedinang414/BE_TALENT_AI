package com.searchjob.company.application.dto.response;

public record HouseholdBusinessResponse(

        String code,

        String name,

        String ownerName,

        String address,

        String taxDepartment,

        String status,

        boolean isActive
) {}
