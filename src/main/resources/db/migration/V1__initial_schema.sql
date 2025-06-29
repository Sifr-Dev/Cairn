-- Cairn initial schema.
--
-- The DDL is written to run unchanged on PostgreSQL 16+ and on H2 2.x in
-- PostgreSQL compatibility mode, so the schema exercised by the fast test
-- profile is the same schema used in production. Types are intentionally
-- conservative (no jsonb, no arrays): predicate documents are stored as the
-- exact canonical text that was hashed.

CREATE TABLE cairn (
    id                 UUID                     NOT NULL,
    subject            VARCHAR(512)             NOT NULL,
    subject_digest     VARCHAR(128)             NOT NULL,
    media_type         VARCHAR(128)             NOT NULL,
    description        VARCHAR(2000),
    status             VARCHAR(16)              NOT NULL,
    genesis_hash       VARCHAR(64)              NOT NULL,
    head_hash          VARCHAR(64)              NOT NULL,
    attestation_count  INTEGER                  NOT NULL,
    version            BIGINT                   NOT NULL,
    created_by         VARCHAR(128)             NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    last_verified_at   TIMESTAMP WITH TIME ZONE,
    last_verified_by   VARCHAR(128),
    revocation_reason  VARCHAR(500),
    CONSTRAINT pk_cairn PRIMARY KEY (id),
    CONSTRAINT uq_cairn_subject_digest UNIQUE (subject, subject_digest),
    CONSTRAINT ck_cairn_status CHECK (status IN ('UNVERIFIED', 'VERIFIED', 'FAILED', 'REVOKED')),
    CONSTRAINT ck_cairn_attestation_count CHECK (attestation_count >= 0)
);

CREATE INDEX ix_cairn_subject ON cairn (subject);
CREATE INDEX ix_cairn_subject_digest ON cairn (subject_digest);
CREATE INDEX ix_cairn_status ON cairn (status);
CREATE INDEX ix_cairn_created_at ON cairn (created_at DESC);

CREATE TABLE attestation (
    id               UUID                     NOT NULL,
    cairn_id         UUID                     NOT NULL,
    seq_no           BIGINT                   NOT NULL,
    kind             VARCHAR(24)              NOT NULL,
    builder          VARCHAR(256)             NOT NULL,
    payload_json     VARCHAR(65535)           NOT NULL,
    payload_digest   VARCHAR(64)              NOT NULL,
    signatures_json  VARCHAR(65535)           NOT NULL,
    signature_count  INTEGER                  NOT NULL,
    note             VARCHAR(2000),
    prev_hash        VARCHAR(64)              NOT NULL,
    entry_hash       VARCHAR(64)              NOT NULL,
    created_by       VARCHAR(128)             NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_attestation PRIMARY KEY (id),
    CONSTRAINT fk_attestation_cairn FOREIGN KEY (cairn_id) REFERENCES cairn (id),
    CONSTRAINT uq_attestation_cairn_sequence UNIQUE (cairn_id, seq_no),
    CONSTRAINT ck_attestation_sequence CHECK (seq_no > 0),
    CONSTRAINT ck_attestation_signature_count CHECK (signature_count >= 0),
    CONSTRAINT ck_attestation_kind CHECK (kind IN ('BUILD', 'SBOM', 'TEST', 'VERIFICATION', 'SIGNATURE', 'OTHER'))
);

CREATE INDEX ix_attestation_cairn_sequence ON attestation (cairn_id, seq_no);
CREATE INDEX ix_attestation_created_at ON attestation (created_at DESC);
