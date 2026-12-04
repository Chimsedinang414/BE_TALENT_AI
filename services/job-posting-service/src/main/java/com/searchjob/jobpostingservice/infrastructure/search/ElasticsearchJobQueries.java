package com.searchjob.jobpostingservice.infrastructure.search;

import static com.searchjob.jobpostingservice.infrastructure.search.ProjectionClient.*;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.port.JobQueries;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.*;

@Component
@ConditionalOnProperty(
    name = "jobs.cqrs.read-store",
    havingValue = "elasticsearch",
    matchIfMissing = true)
public final class ElasticsearchJobQueries implements JobQueries {
  private final ProjectionClient elastic;
  private final ObjectMapper mapper;

  public ElasticsearchJobQueries(ProjectionClient elastic, ObjectMapper mapper) {
    this.elastic = elastic;
    this.mapper = mapper;
  }

  private JobReadModel model(JsonNode source) {
    return mapper.treeToValue(source.path("model"), JobReadModel.class);
  }

  public Optional<JobReadModel> findById(UUID id) {
    return elastic.find(id).map(this::model);
  }

  public PageResponse<JobSummaryResponse> search(JobSearchRequest q, Instant now) {
    var filters = filters(q);
    if (Boolean.TRUE.equals(q.getHotOnly())) {
      filters.add(term("isHot",true));
      filters.add(range("hotUntil","gt",now.toString()));
    }
    filters.add(term("eligible", true));
    filters.add(term("status", "ACTIVE"));
    filters.add(range("deadline", "gt", now.toString()));
    var result = elastic.page(bool(filters), sort(q), q.getPage(), q.getSize());
    return new PageResponse<>(
        result.sources().stream().map(this::model).map(m -> m.summary().at(now)).toList(),
        q.getPage(),
        q.getSize(),
        result.total(),
        pages(result.total(), q.getSize()));
  }

  public PageResponse<JobPostResponse> listOwn(
      UUID companyId, PostStatus status, JobSearchRequest q, Instant now) {
    var filters = filters(q);
    filters.add(term("companyId", companyId.toString()));
    if (status == PostStatus.EXPIRED) {
      filters.add(
          Map.of(
              "bool",
              Map.of(
                  "should",
                  List.of(
                      term("status", "EXPIRED"),
                      bool(
                          new ArrayList<>(
                              List.of(
                                  Map.of("terms", Map.of("status", List.of("ACTIVE", "PAUSED"))),
                                  range("deadline", "lte", now.toString()))))),
                  "minimum_should_match",
                  1)));
    } else if (status != null) {
      filters.add(term("status", status.name()));
      if (status == PostStatus.ACTIVE || status == PostStatus.PAUSED)
        filters.add(range("deadline", "gt", now.toString()));
    }
    var result = elastic.page(bool(filters), sort(q), q.getPage(), q.getSize());
    return new PageResponse<>(
        result.sources().stream().map(this::model).map(m -> m.at(now)).toList(),
        q.getPage(),
        q.getSize(),
        result.total(),
        pages(result.total(), q.getSize()));
  }

  private static int pages(long total, int size) {
    return (int) ((total + size - 1) / size);
  }

  private static Object range(String key, String operation, Object value) {
    return Map.of("range", Map.of(key, Map.of(operation, value)));
  }

  private static List<Object> sort(JobSearchRequest q) {
    if (q.getSort() == null
        || !q.getSort().matches("(createdAt|publishedAt|salaryMin|salaryMax|deadline),(asc|desc)"))
      throw new IllegalArgumentException("Invalid sort");
    var parts = q.getSort().split(",");
    return List.of(
        Map.of(
            parts[0],
            Map.of("order", parts[1], "missing", parts[1].equals("desc") ? "_first" : "_last")),
        Map.of("id", "asc"));
  }

  private static ArrayList<Object> filters(JobSearchRequest q) {
    var f = new ArrayList<Object>();
    f.add(term("deleted", false));
    if (q.getKeyword() != null && !q.getKeyword().isBlank())
      f.add(
          Map.of(
              "bool",
              Map.of(
                  "should",
                  List.of(
                      contains("title", q.getKeyword()), contains("description", q.getKeyword())),
                  "minimum_should_match",
                  1)));
    if (q.getLocation() != null && !q.getLocation().isBlank())
      f.add(contains("location", q.getLocation()));
    if (q.getCategoryId() != null) f.add(term("categoryId", q.getCategoryId()));
    if (q.getCompanyId() != null) f.add(term("companyId", q.getCompanyId().toString()));
    if (q.getExperienceLevel() != null)
      f.add(term("experienceLevel", q.getExperienceLevel().name()));
    if (q.getJobType() != null) f.add(term("jobType", q.getJobType().name()));
    if (q.getWorkMode() != null) f.add(term("workMode", q.getWorkMode().name()));
    if (q.getIsSalaryNegotiable() != null) f.add(term("negotiable", q.getIsSalaryNegotiable()));
    if (q.getSalaryCurrency() != null) f.add(term("currency", q.getSalaryCurrency()));
    if (q.getSalaryMin() != null || q.getSalaryMax() != null) {
      f.add(term("negotiable", false));
      if (q.getSalaryMin() != null) f.add(range("salaryMax", "gte", q.getSalaryMin()));
      if (q.getSalaryMax() != null) f.add(range("salaryMin", "lte", q.getSalaryMax()));
    }
    var provinces = new LinkedHashSet<Long>();
    if (q.getProvinceId() != null) provinces.add(q.getProvinceId());
    if (q.getProvinceIds() != null) provinces.addAll(q.getProvinceIds());
    var wards = new LinkedHashSet<Long>();
    if (q.getWardId() != null) wards.add(q.getWardId());
    if (q.getWardIds() != null) wards.addAll(q.getWardIds());
    var address = new ArrayList<Object>();
    if (!provinces.isEmpty())
      address.add(Map.of("terms", Map.of("addresses.provinceId", provinces)));
    if (!wards.isEmpty()) address.add(Map.of("terms", Map.of("addresses.wardId", wards)));
    // Districts were removed from the model; preserve the legacy filter's empty-result behavior.
    if (q.getDistrictId() != null) f.add(Map.of("match_none", Map.of()));
    if (!address.isEmpty())
      f.add(Map.of("nested", Map.of("path", "addresses", "query", bool(address))));
    return f;
  }
}
