package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import java.util.*;

@Component
public class SkillPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.SkillRepository {
    private final SkillRepository repository;
    public SkillPersistenceAdapter(SkillRepository repository) { this.repository = repository; }
    public Optional<Skill> findById(Long id) { return repository.findById(id).map(JobPersistenceMapper::toDomain); }
    public Skill saveAndFlush(Skill source) {
        var target = source.getSkillId() == null ? new com.searchjob.jobpostingservice.infrastructure.persistence.entity.Skill() : repository.findById(source.getSkillId()).orElseThrow();
        target.setSkillName(source.getSkillName());
        return JobPersistenceMapper.toDomain(repository.saveAndFlush(target));
    }
    public void delete(Skill value) { repository.deleteById(value.getSkillId()); }
    public void flush() { repository.flush(); }

    public List<Skill> findAllById(Iterable<Long> ids) { return repository.findAllById(ids).stream().map(JobPersistenceMapper::toDomain).toList(); }
    public boolean existsBySkillNameIgnoreCase(String name) { return repository.existsBySkillNameIgnoreCase(name); }
    public boolean existsBySkillNameIgnoreCaseAndSkillIdNot(String name, Long id) { return repository.existsBySkillNameIgnoreCaseAndSkillIdNot(name, id); }
    public PageResponse<Skill> search(String keyword, int page, int size) {
        return PageMapping.from(repository.findBySkillNameContainingIgnoreCase(keyword, PageRequest.of(page, size, Sort.by("skillName", "skillId"))).map(JobPersistenceMapper::toDomain));
    }

}
