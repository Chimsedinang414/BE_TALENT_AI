package com.searchjob.payment.repository;

import com.searchjob.payment.entity.OutboxEvent;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OutboxRepository extends JpaRepository<OutboxEvent, Long>, OutboxPersistencePort {

    @Override
    default java.util.Optional<OutboxEvent> findOutboxEventById(Long id) { return findById(id); }

    @Override
    default OutboxEvent saveOutboxEvent(OutboxEvent event) { return save(event); }

    @Query("SELECT o FROM OutboxEvent o WHERE o.publishedAt IS NULL ORDER BY o.createdAt ASC LIMIT 50")
    List<OutboxEvent> findUnpublishedEvents();
}

