package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.mapper.ProfilePersistenceMapper;
import com.searchjob.profile.adapter.out.persistence.repository.CertificateMongoRepository;
import com.searchjob.profile.application.port.out.CertificatePersistencePort;
import com.searchjob.profile.domain.model.Certificate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** MongoDB adapter implementing {@link CertificatePersistencePort}. */
@Component
public class CertificatePersistenceAdapter implements CertificatePersistencePort {

    private final CertificateMongoRepository repository;
    private final ProfilePersistenceMapper mapper;

    public CertificatePersistenceAdapter(CertificateMongoRepository repository, ProfilePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public List<Certificate> findAllByUserIdOrderByIssuedAtDesc(String userId) {
        return repository.findAllByUserIdOrderByIssuedAtDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Certificate> findByUserIdAndId(String userId, String id) {
        return repository.findByUserIdAndId(userId, id).map(mapper::toDomain);
    }

    @Override
    public Certificate save(Certificate certificate) {
        return mapper.toDomain(repository.save(mapper.toDocument(certificate)));
    }

    @Override
    public void delete(Certificate certificate) {
        repository.delete(mapper.toDocument(certificate));
    }
}
