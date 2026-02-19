package dev.sifr.cairn.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

/**
 * A registered builder identity. The name is the value an attestation must carry
 * in its {@code builder} field; it is write-once so a key cannot be silently moved
 * to a different identity. Java class name avoids clashing with {@code Builder}
 * in tests and generated code.
 */
@Entity
@Table(name = "builder", uniqueConstraints = @UniqueConstraint(
        name = "uq_builder_name", columnNames = {"name"}))
public class BuilderIdentity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, updatable = false, length = 256)
    private String name;

    @Column(name = "display_name", updatable = false, length = 512)
    private String displayName;

    @Column(name = "description", updatable = false, length = 2000)
    private String description;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BuilderIdentity() {
        // for JPA
    }

    public BuilderIdentity(UUID id, String name, String displayName, String description,
                           String createdBy, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.displayName = displayName;
        this.description = description;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
