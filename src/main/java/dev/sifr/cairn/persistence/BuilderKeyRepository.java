package dev.sifr.cairn.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuilderKeyRepository extends JpaRepository<BuilderKey, UUID> {

    Optional<BuilderKey> findByKeyId(String keyId);

    boolean existsByKeyId(String keyId);

    List<BuilderKey> findAllByBuilderIdOrderByCreatedAtAsc(UUID builderId);
}
