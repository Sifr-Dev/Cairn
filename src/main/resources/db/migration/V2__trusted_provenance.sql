-- Cairn V2: builder identities, hybrid ML-DSA-65 + Ed25519 keys and externally
-- signed checkpoints.
--
-- The chain format is intentionally unchanged: entry hashes remain SHA-256
-- `cairn-chain-v1`, so existing chains and offline verifiers keep working. This
-- migration adds the trust layer around the chain and rewrites the ambiguous
-- `VERIFIED` status to `CHAIN_INTACT`. `TRUSTED` is only written after a
-- successful verification that includes verified hybrid signatures and a
-- verified checkpoint.

CREATE TABLE builder (
    id           UUID                     NOT NULL,
    name         VARCHAR(256)             NOT NULL,
    display_name VARCHAR(512),
    description  VARCHAR(2000),
    created_by   VARCHAR(128)             NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_builder PRIMARY KEY (id),
    CONSTRAINT uq_builder_name UNIQUE (name)
);

CREATE INDEX ix_builder_name ON builder (name);

CREATE TABLE builder_key (
    id                 UUID                     NOT NULL,
    builder_id         UUID                     NOT NULL,
    key_id             VARCHAR(128)             NOT NULL,
    suite              VARCHAR(64)              NOT NULL,
    purpose            VARCHAR(16)              NOT NULL,
    ed25519_public_key VARCHAR(128)             NOT NULL,
    ml_dsa_public_key  VARCHAR(4096)            NOT NULL,
    status             VARCHAR(16)              NOT NULL,
    not_before         TIMESTAMP WITH TIME ZONE NOT NULL,
    not_after          TIMESTAMP WITH TIME ZONE,
    revoked_at         TIMESTAMP WITH TIME ZONE,
    revocation_reason  VARCHAR(500),
    supersedes_key_id  VARCHAR(128),
    created_by         VARCHAR(128)             NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    version            BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT pk_builder_key PRIMARY KEY (id),
    CONSTRAINT fk_builder_key_builder FOREIGN KEY (builder_id) REFERENCES builder (id),
    CONSTRAINT uq_builder_key_key_id UNIQUE (key_id),
    CONSTRAINT ck_builder_key_status CHECK (status IN ('ACTIVE', 'RETIRED', 'REVOKED')),
    CONSTRAINT ck_builder_key_purpose CHECK (purpose IN ('ATTESTATION', 'CHECKPOINT', 'BOTH'))
);

CREATE INDEX ix_builder_key_builder ON builder_key (builder_id);
CREATE INDEX ix_builder_key_status ON builder_key (status);

CREATE TABLE cairn_checkpoint (
    id                  UUID                     NOT NULL,
    cairn_id            UUID                     NOT NULL,
    checkpoint_sequence BIGINT                   NOT NULL,
    head_hash           VARCHAR(64)              NOT NULL,
    attestation_count   INTEGER                  NOT NULL,
    chain_version       VARCHAR(32)              NOT NULL,
    suite               VARCHAR(64)              NOT NULL,
    key_id              VARCHAR(128)             NOT NULL,
    payload_digest      VARCHAR(128)             NOT NULL,
    ml_dsa_signature    VARCHAR(8192)            NOT NULL,
    ed25519_signature   VARCHAR(512)             NOT NULL,
    canonical_statement VARCHAR(4096)            NOT NULL,
    created_by          VARCHAR(128)             NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_cairn_checkpoint PRIMARY KEY (id),
    CONSTRAINT fk_cairn_checkpoint_cairn FOREIGN KEY (cairn_id) REFERENCES cairn (id),
    CONSTRAINT uq_cairn_checkpoint_sequence UNIQUE (cairn_id, checkpoint_sequence),
    CONSTRAINT ck_cairn_checkpoint_sequence CHECK (checkpoint_sequence > 0),
    CONSTRAINT ck_cairn_checkpoint_count CHECK (attestation_count >= 0)
);

CREATE INDEX ix_cairn_checkpoint_cairn_sequence ON cairn_checkpoint (cairn_id, checkpoint_sequence);
CREATE INDEX ix_cairn_checkpoint_created_at ON cairn_checkpoint (created_at DESC);

ALTER TABLE cairn ADD COLUMN signature_state VARCHAR(32) NOT NULL DEFAULT 'UNSIGNED';
ALTER TABLE cairn ADD COLUMN trust_state VARCHAR(32) NOT NULL DEFAULT 'UNVERIFIED';
ALTER TABLE cairn ADD COLUMN checkpoint_state VARCHAR(32) NOT NULL DEFAULT 'NONE';
ALTER TABLE cairn ADD COLUMN last_checkpoint_sequence BIGINT NOT NULL DEFAULT 0;

ALTER TABLE cairn ALTER COLUMN signature_state DROP DEFAULT;
ALTER TABLE cairn ALTER COLUMN trust_state DROP DEFAULT;
ALTER TABLE cairn ALTER COLUMN checkpoint_state DROP DEFAULT;
ALTER TABLE cairn ALTER COLUMN last_checkpoint_sequence DROP DEFAULT;

-- The old value meant "the chain recomputed"; it never meant "signed by a
-- trusted builder". Preserve the rows, make the narrower meaning explicit.
UPDATE cairn SET status = 'CHAIN_INTACT' WHERE status = 'VERIFIED';

ALTER TABLE cairn DROP CONSTRAINT ck_cairn_status;
ALTER TABLE cairn ADD CONSTRAINT ck_cairn_status
    CHECK (status IN ('UNVERIFIED', 'CHAIN_INTACT', 'TRUSTED', 'FAILED', 'REVOKED'));
