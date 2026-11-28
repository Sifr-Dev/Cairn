package dev.sifr.cairn.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttestationRepository extends JpaRepository<Attestation, UUID> {

    List<Attestation> findAllByCairnIdOrderBySequenceAsc(UUID cairnId);

    Page<Attestation> findAllByCairnId(UUID cairnId, Pageable pageable);

    long countByCairnId(UUID cairnId);

    boolean existsByCairnIdAndSequence(UUID cairnId, long sequence);
}
