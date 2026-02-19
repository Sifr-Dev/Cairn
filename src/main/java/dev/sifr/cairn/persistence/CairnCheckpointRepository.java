package dev.sifr.cairn.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CairnCheckpointRepository extends JpaRepository<CairnCheckpoint, UUID> {

    Optional<CairnCheckpoint> findFirstByCairnIdOrderByCheckpointSequenceDesc(UUID cairnId);

    List<CairnCheckpoint> findAllByCairnIdOrderByCheckpointSequenceAsc(UUID cairnId);

    boolean existsByCairnIdAndCheckpointSequence(UUID cairnId, long checkpointSequence);

    long countByCairnId(UUID cairnId);
}
