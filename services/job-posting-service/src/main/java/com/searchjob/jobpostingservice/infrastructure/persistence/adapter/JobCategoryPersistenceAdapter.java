package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import java.util.*;

@Component
public class JobCategoryPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.JobCategoryRepository {
    private final JobCategoryRepository repository;
    public JobCategoryPersistenceAdapter(JobCategoryRepository repository) { this.repository = repository; }
    public Optional<JobCategory> findById(Long id) { return repository.findById(id).map(JobPersistenceMapper::toDomain); }
    public JobCategory saveAndFlush(JobCategory source) {
        var target = source.getCategoryId() == null ? new com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory() : repository.findById(source.getCategoryId()).orElseThrow();
        target.setCategoryName(source.getCategoryName());
        target.setDescription(source.getDescription());
        target.setIndustryId(source.getIndustryId());
        target.setActive(source.isActive());
        return JobPersistenceMapper.toDomain(repository.saveAndFlush(target));
    }
    public void delete(JobCategory value) { repository.deleteById(value.getCategoryId()); }
    public void flush() { repository.flush(); }

    public List<JobCategory> findActive() { return repository.findByIsActiveTrue(Sort.by("categoryName", "categoryId")).stream().map(JobPersistenceMapper::toDomain).toList(); }
    public PageResponse<JobCategory> search(String keyword, Long industryId, Boolean active, int page, int size) {
        String pattern = "%" + keyword.strip().toLowerCase(Locale.ROOT).replace("!", "!!")
                .replace("%", "!%").replace("_", "!_") + "%";
        Specification<com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory> filter = (root, query, cb) -> cb.like(cb.lower(root.get("categoryName")), pattern, '!');
        if (industryId != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("industryId"), industryId));
        if (active != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("isActive"), active));
        return PageMapping.from(repository.findAll(filter, PageRequest.of(page, size, Sort.by("categoryName", "categoryId"))).map(JobPersistenceMapper::toDomain));
    }
    public boolean existsByCategoryNameIgnoreCase(String name) { return repository.existsByCategoryNameIgnoreCase(name); }
    public boolean existsByCategoryNameIgnoreCaseAndCategoryIdNot(String name, Long id) { return repository.existsByCategoryNameIgnoreCaseAndCategoryIdNot(name, id); }
    public int detachIndustry(Long id) { return repository.detachIndustry(id); }

}
