package com.searchjob.subscription.service;

import com.searchjob.subscription.dto.response.PlanResponse;
import com.searchjob.subscription.entity.Plan;
import com.searchjob.subscription.entity.PlanFeature;
import com.searchjob.subscription.exception.PlanNotFoundException;
import com.searchjob.subscription.repository.PlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlanServiceTest {

    private FakePlanRepository planRepository;
    private PlanService planService;

    @BeforeEach
    void setUp() {
        planRepository = new FakePlanRepository();
        planService = new PlanService(planRepository);

        Plan basic = new Plan(
                UUID.fromString("4a7f01c8-8924-42b7-a38f-9a489d81d290"),
                "BASIC",
                "Gói Tiêu Chuẩn",
                "Mô tả",
                BigDecimal.valueOf(499000),
                "VND",
                30,
                true
        );
        basic.addFeature(new PlanFeature(basic, "MAX_POSTS", "10"));
        basic.addFeature(new PlanFeature(basic, "AI_MATCHING", "true"));
        planRepository.save(basic);
    }

    @Test
    @DisplayName("should return all active plans")
    void should_return_all_active_plans() {
        List<PlanResponse> plans = planService.getAllActivePlans();
        assertThat(plans).hasSize(1);
        assertThat(plans.get(0).code()).isEqualTo("BASIC");
        assertThat(plans.get(0).features()).containsEntry("MAX_POSTS", 10);
        assertThat(plans.get(0).features()).containsEntry("AI_MATCHING", true);
    }

    @Test
    @DisplayName("should return plan by code")
    void should_return_plan_by_code() {
        PlanResponse plan = planService.getPlanByCode("BASIC");
        assertThat(plan).isNotNull();
        assertThat(plan.name()).isEqualTo("Gói Tiêu Chuẩn");
    }

    @Test
    @DisplayName("should throw PlanNotFoundException when plan code does not exist")
    void should_throw_when_plan_code_not_found() {
        assertThatThrownBy(() -> planService.getPlanByCode("NON_EXISTENT"))
                .isInstanceOf(PlanNotFoundException.class)
                .hasMessageContaining("NON_EXISTENT");
    }

    // --- In-memory Fake PlanRepository ---
    private static class FakePlanRepository implements PlanRepository {
        final Map<UUID, Plan> store = new HashMap<>();

        @Override
        public Optional<Plan> findByCode(String code) {
            return store.values().stream().filter(p -> p.getCode().equalsIgnoreCase(code)).findFirst();
        }

        @Override
        public Optional<Plan> findByCodeIgnoreCase(String code) {
            return findByCode(code);
        }

        @Override
        public List<Plan> findByIsActiveTrueOrderByPriceAsc() {
            return store.values().stream().filter(Plan::getIsActive).toList();
        }

        @Override
        public List<Plan> findAllActiveWithFeatures() {
            return findByIsActiveTrueOrderByPriceAsc();
        }

        @Override
        public Optional<Plan> findByIdWithFeatures(UUID id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public Optional<Plan> findByCodeWithFeatures(String code) {
            return findByCode(code);
        }

        @Override
        public <S extends Plan> S save(S entity) {
            if (entity.getId() == null) {
                entity.setId(UUID.randomUUID());
            }
            store.put(entity.getId(), entity);
            return entity;
        }

        @Override public Optional<Plan> findById(UUID uuid) { return Optional.ofNullable(store.get(uuid)); }
        @Override public boolean existsById(UUID uuid) { return store.containsKey(uuid); }
        @Override public List<Plan> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<Plan> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(UUID uuid) { store.remove(uuid); }
        @Override public void delete(Plan entity) { store.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends Plan> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public void flush() {}
        @Override public <S extends Plan> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends Plan> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<Plan> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Plan getOne(UUID uuid) { return store.get(uuid); }
        @Override public Plan getById(UUID uuid) { return store.get(uuid); }
        @Override public Plan getReferenceById(UUID uuid) { return store.get(uuid); }
        @Override public <S extends Plan> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Plan> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends Plan> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends Plan> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Plan> long count(Example<S> example) { return 0; }
        @Override public <S extends Plan> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Plan, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends Plan> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public List<Plan> findAll(Sort sort) { return findAll(); }
        @Override public Page<Plan> findAll(Pageable pageable) { return Page.empty(); }
    }
}

