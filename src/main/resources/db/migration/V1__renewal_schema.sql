-- One row per renewal application. The status is only ever changed inside a
-- transaction that re-reads the row, so two instances cannot both decide it.
CREATE TABLE renewal (
    id              UUID         NOT NULL,
    permit_no       VARCHAR(32)  NOT NULL,
    holder_id       VARCHAR(32)  NOT NULL,
    permit_class    VARCHAR(16)  NOT NULL,
    requested_years SMALLINT     NOT NULL,
    status          VARCHAR(16)  NOT NULL,
    decision_reason VARCHAR(255),
    submitted_at    TIMESTAMPTZ  NOT NULL,
    deadline_at     TIMESTAMPTZ  NOT NULL,
    decided_at      TIMESTAMPTZ,
    decided_by      VARCHAR(64),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT renewal_pk PRIMARY KEY (id),
    CONSTRAINT renewal_years_ck CHECK (requested_years BETWEEN 1 AND 5),
    CONSTRAINT renewal_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'MANUAL_REVIEW')),
    CONSTRAINT renewal_decided_ck CHECK (
        (status = 'PENDING' AND decided_at IS NULL) OR
        (status <> 'PENDING' AND decided_at IS NOT NULL)
    )
);

-- The timeout scheduler scans only pending rows whose deadline has passed.
CREATE INDEX renewal_pending_deadline_ix ON renewal (deadline_at) WHERE status = 'PENDING';
CREATE INDEX renewal_permit_no_ix ON renewal (permit_no);

-- One row per check the renewal is waiting for. A NULL result means "not yet answered".
-- The set of check types is configuration, not a constraint, so a new check needs no migration.
CREATE TABLE renewal_check (
    renewal_id   UUID         NOT NULL,
    check_type   VARCHAR(32)  NOT NULL,
    result       VARCHAR(8),
    detail       VARCHAR(255),
    requested_at TIMESTAMPTZ  NOT NULL,
    answered_at  TIMESTAMPTZ,
    CONSTRAINT renewal_check_pk PRIMARY KEY (renewal_id, check_type),
    CONSTRAINT renewal_check_renewal_fk FOREIGN KEY (renewal_id) REFERENCES renewal (id) ON DELETE CASCADE,
    CONSTRAINT renewal_check_result_ck CHECK (result IS NULL OR result IN ('PASS', 'FAIL')),
    CONSTRAINT renewal_check_answered_ck CHECK ((result IS NULL) = (answered_at IS NULL))
);

-- Idempotency ledger for inbound events. The event id is inserted in the same
-- transaction as the state change; a duplicate delivery fails the insert and is skipped.
CREATE TABLE processed_event (
    event_id     UUID         NOT NULL,
    topic        VARCHAR(64)  NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT processed_event_pk PRIMARY KEY (event_id)
);
