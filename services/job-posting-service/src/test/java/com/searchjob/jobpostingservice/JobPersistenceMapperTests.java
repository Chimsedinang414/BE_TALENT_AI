package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobLocation;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.Skill;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobPersistenceMapperTests {
    @Test void domainGraphPreservesIdsAndVersionWithoutSharingMutableJpaObjects() {
        var entity = new JobPost();
        entity.setJobPostId(UUID.randomUUID());
        entity.setVersion(7L);
        entity.setCategory(new JobCategory(1L, "Developer", null, null, true));
        entity.addSkill(new Skill(2L, "Java"));
        entity.getLocations().add(new JobLocation(3L, 4L, "Address"));
        var domain = JobPersistenceMapper.toDomain(entity);
        assertEquals(entity.getJobPostId(), domain.getJobPostId());
        assertEquals(7L, domain.getVersion());
        assertSame(domain, domain.getSkills().getFirst().getJobPost());
        assertEquals(entity.getJobPostId(), domain.getSkills().getFirst().getId().getJobPostId());
        domain.getCategory().setCategoryName("Changed");
        domain.getSkills().getFirst().getSkill().setSkillName("Changed");
        domain.getLocations().getFirst().setAddressLine("Changed");
        domain.getSkills().clear();
        assertEquals("Developer", entity.getCategory().getCategoryName());
        assertEquals("Java", entity.getSkills().getFirst().getSkill().getSkillName());
        assertEquals("Address", entity.getLocations().getFirst().getAddressLine());
    }

    @Test void summaryDoesNotInitializeSkillsOrCategoryDetails() {
        var entity = spy(new JobPost());
        var category = mock(JobCategory.class);
        when(category.getCategoryId()).thenReturn(1L);
        entity.setCategory(category);
        var domain = JobPersistenceMapper.toSummaryDomain(entity);
        assertEquals(1L, domain.getCategory().getCategoryId());
        verify(entity, never()).getSkills();
        verify(category, never()).getCategoryName();
    }
}
