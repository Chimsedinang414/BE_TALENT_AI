package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "locations", schema = "jobs")
public class AdministrativeLocation {
    public enum Type { PROVINCE, WARD }
    @Id private Long id;
    @Column(length = 30, nullable = false) private String code;
    @Column(length = 255, nullable = false) private String name;
    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false) private Type type;
    private Long parentId;
}
