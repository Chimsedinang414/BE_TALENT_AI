package com.searchjob.jobpostingservice.domain.model;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Getter
@Setter
@NoArgsConstructor

public class AdministrativeLocation {
    public enum Type { PROVINCE, WARD }
     private Long id;
     private String code;
     private String name;

     private Type type;
    private Long parentId;
}
