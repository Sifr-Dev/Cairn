package dev.sifr.cairn.persistence;

import dev.sifr.cairn.domain.CairnStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CairnRepository extends JpaRepository<Cairn, UUID>, JpaSpecificationExecutor<Cairn> {

    boolean existsBySubjectAndSubjectDigest(String subject, String subjectDigest);

    Optional<Cairn> findBySubjectAndSubjectDigest(String subject, String subjectDigest);

    @Query("select c.status, count(c) from Cairn c group by c.status")
    List<Object[]> countGroupedByStatus();

    @Query("select c from Cairn c where c.subjectDigest = :digest order by c.createdAt desc")
    Page<Cairn> findByDigest(@Param("digest") String digest, Pageable pageable);

    static Specification<Cairn> matching(String subject, String digest, CairnStatus status) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>(3);
            if (subject != null && !subject.isBlank()) {
                predicates.add(cb.equal(root.get("subject"), subject));
            }
            if (digest != null && !digest.isBlank()) {
                predicates.add(cb.equal(root.get("subjectDigest"), digest));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
}
