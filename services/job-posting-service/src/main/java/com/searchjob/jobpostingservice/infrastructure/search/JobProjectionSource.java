package com.searchjob.jobpostingservice.infrastructure.search;

import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.JobPostRepository;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

/** CDC worker only. Joins are hydrated here; user queries never load a JPA aggregate. */
@Component
public class JobProjectionSource {
  private final JobPostRepository entities;
  private final JdbcTemplate jdbc;

  public JobProjectionSource(JobPostRepository entities, JdbcTemplate jdbc) {
    this.entities = entities;
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<Map<String, Object>> load(UUID id) {
    var rows = entities.fetchDetailsByIds(List.of(id));
    if (rows.isEmpty()) return Optional.empty();
    var job = JobPersistenceMapper.toDomain(rows.getFirst());
    boolean companyEligible =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM jobs.company_visibility WHERE company_id=? AND"
                    + " eligible=true AND company_status='ACTIVE')",
                Boolean.class,
                job.getCompanyId()));
    boolean creatorLocked =
        job.getCreatedBy() != null
            && Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM jobs.user_visibility WHERE user_id=? AND locked=true)",
                    Boolean.class,
                    job.getCreatedBy()));
    boolean eligible = companyEligible && !creatorLocked;
    // Preserve stored status; time-dependent expiration is evaluated by the query, not frozen at
    // projection time.
    var data = JobPostResponse.from(job, Instant.MIN);
    var model =
        new JobReadModel(
            data,
            job.getCategory() == null ? null : PublicJobResponse.from(job, Instant.MIN),
            job.getCategory() == null ? null : JobSummaryResponse.from(job, Instant.MIN),
            job.isDeleted(),
            eligible,
            job.getSkills().stream().map(s -> s.getSkill().getSkillName()).sorted().toList());
    var d = new LinkedHashMap<String, Object>();
    d.put("id", id);
    d.put("companyId", job.getCompanyId());
    d.put("isHot",job.isHot());
    d.put("hotUntil",job.getHotUntil());
    d.put("categoryId", data.categoryId());
    d.put("title", lower(data.title()));
    d.put("description", lower(data.description()));
    d.put("location", lower(data.location()));
    d.put("status", data.status());
    d.put("salaryMin", data.salaryMin());
    d.put("salaryMax", data.salaryMax());
    d.put("currency", data.salaryCurrency());
    d.put("negotiable", data.isSalaryNegotiable());
    d.put("experienceLevel", data.experienceLevel());
    d.put("jobType", data.jobType());
    d.put("workMode", data.workMode());
    d.put("publishedAt", data.publishedAt());
    d.put("createdAt", data.createdAt());
    d.put("updatedAt", data.updatedAt());
    d.put("deadline", data.deadline());
    d.put("version", data.version());
    d.put("deleted", job.isDeleted());
    d.put("eligible", eligible);
    d.put("model", model);
    d.put(
        "addresses",
        data.locations().stream()
            .map(
                a -> {
                  var v = new LinkedHashMap<String, Object>();
                  v.put("provinceId", a.provinceId());
                  v.put("wardId", a.wardId());
                  return v;
                })
            .toList());
    return Optional.of(d);
  }

  private static String lower(String value) {
    return value == null ? null : value.toLowerCase(Locale.ROOT);
  }

  public Set<UUID> affected(CdcEvent event) {
    var ids = new LinkedHashSet<UUID>();
    if (event.table().equals("job_posts")
        || event.table().equals("job_requirement_skills")
        || event.table().equals("job_post_locations"))
      for (String id : event.values("job_post_id")) ids.add(UUID.fromString(id));
    if (event.table().equals("skills"))
      for (String id : event.values("skill_id"))
        ids.addAll(
            jdbc.queryForList(
                "SELECT job_post_id FROM jobs.job_requirement_skills WHERE skill_id=?",
                UUID.class,
                Long.parseLong(id)));
    if (event.table().equals("job_categories"))
      for (String id : event.values("category_id"))
        ids.addAll(
            jdbc.queryForList(
                "SELECT job_post_id FROM jobs.job_posts WHERE category_id=?",
                UUID.class,
                Long.parseLong(id)));
    if (event.table().equals("company_visibility") && !event.isCompanyVisibilityUnchanged())
      for (String id : event.values("company_id"))
        ids.addAll(
            jdbc.queryForList(
                "SELECT job_post_id FROM jobs.job_posts WHERE company_id=?",
                UUID.class,
                UUID.fromString(id)));
    if (event.table().equals("user_visibility"))
      for (String id : event.values("user_id"))
        ids.addAll(
            jdbc.queryForList(
                "SELECT job_post_id FROM jobs.job_posts WHERE created_by=?",
                UUID.class,
                UUID.fromString(id)));
    return ids;
  }
}
