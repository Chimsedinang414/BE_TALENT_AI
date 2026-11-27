package com.searchjob.subscription.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.entity.FailedActivation;
import com.searchjob.subscription.exception.PlanNotFoundException;
import com.searchjob.subscription.repository.FailedActivationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionCompensationServiceTest {

    private FakeFailedActivationRepository failedRepo;
    private List<String> outboxEvents;
    private SubscriptionCompensationService compensationService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        failedRepo = new FakeFailedActivationRepository();
        outboxEvents = new ArrayList<>();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        compensationService = new SubscriptionCompensationService(failedRepo, null, objectMapper) {
            @Override
            protected void saveOutboxEvent(String aggregateId, String eventType, Object eventPayload) {
                try {
                    outboxEvents.add(objectMapper.writeValueAsString(eventPayload));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };
    }

    @Test
    @DisplayName("records failed activation and emits subscription.activation_failed outbox event idempotently")
    void should_record_failed_activation_and_emit_compensation_event() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String rawPayload = """
                {
                  "eventId": "%s",
                  "eventType": "payment.completed",
                  "orderId": "%s",
                  "orderCode": 99887766,
                  "userId": "%s",
                  "itemType": "SUBSCRIPTION",
                  "itemId": "ENTERPRISE",
                  "amount": 4999000,
                  "currency": "VND",
                  "provider": "MOMO"
                }
                """.formatted(UUID.randomUUID(), orderId, userId);

        compensationService.handlePermanentFailure(rawPayload, new PlanNotFoundException("Không tìm thấy gói: ENTERPRISE"));
        // Duplicate call for same orderId must be ignored
        compensationService.handlePermanentFailure(rawPayload, new PlanNotFoundException("Không tìm thấy gói: ENTERPRISE"));

        assertThat(failedRepo.store.values()).hasSize(1);
        FailedActivation saved = failedRepo.store.values().iterator().next();
        assertThat(saved.getErrorCode()).isEqualTo("PLAN_NOT_FOUND");
        assertThat(saved.getPaymentProvider()).isEqualTo("MOMO");
        assertThat(saved.getStatus()).isEqualTo("COMPENSATION_REQUESTED");

        assertThat(outboxEvents).hasSize(1);
        JsonNode eventJson = objectMapper.readTree(outboxEvents.get(0));
        assertThat(eventJson.path("eventType").asText()).isEqualTo("subscription.activation_failed");
        assertThat(eventJson.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(eventJson.path("errorCode").asText()).isEqualTo("PLAN_NOT_FOUND");
    }

    private static class FakeFailedActivationRepository implements FailedActivationRepository {
        final Map<UUID, FailedActivation> store = new HashMap<>();

        @Override public Optional<FailedActivation> findByOrderId(UUID orderId) {
            return store.values().stream().filter(f -> orderId.equals(f.getOrderId())).findFirst();
        }
        @Override public <S extends FailedActivation> S save(S entity) {
            if (entity.getId() == null) entity.setId(UUID.randomUUID());
            store.put(entity.getId(), entity);
            return entity;
        }
        @Override public void flush() {}
        @Override public <S extends FailedActivation> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends FailedActivation> List<S> saveAllAndFlush(Iterable<S> entities) { return List.of(); }
        @Override public void deleteAllInBatch(Iterable<FailedActivation> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<UUID> uuids) {}
        @Override public void deleteAllInBatch() {}
        @Override public FailedActivation getOne(UUID uuid) { return store.get(uuid); }
        @Override public FailedActivation getById(UUID uuid) { return store.get(uuid); }
        @Override public FailedActivation getReferenceById(UUID uuid) { return store.get(uuid); }
        @Override public <S extends FailedActivation> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends FailedActivation> List<S> findAll(Example<S> example) { return List.of(); }
        @Override public <S extends FailedActivation> List<S> findAll(Example<S> example, Sort sort) { return List.of(); }
        @Override public <S extends FailedActivation> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends FailedActivation> long count(Example<S> example) { return 0; }
        @Override public <S extends FailedActivation> boolean exists(Example<S> example) { return false; }
        @Override public <S extends FailedActivation, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public <S extends FailedActivation> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public Optional<FailedActivation> findById(UUID uuid) { return Optional.ofNullable(store.get(uuid)); }
        @Override public boolean existsById(UUID uuid) { return store.containsKey(uuid); }
        @Override public List<FailedActivation> findAll() { return new ArrayList<>(store.values()); }
        @Override public List<FailedActivation> findAllById(Iterable<UUID> uuids) { return List.of(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(UUID uuid) { store.remove(uuid); }
        @Override public void delete(FailedActivation entity) { store.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends UUID> uuids) {}
        @Override public void deleteAll(Iterable<? extends FailedActivation> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public List<FailedActivation> findAll(Sort sort) { return findAll(); }
        @Override public Page<FailedActivation> findAll(Pageable pageable) { return Page.empty(); }
    }
}
