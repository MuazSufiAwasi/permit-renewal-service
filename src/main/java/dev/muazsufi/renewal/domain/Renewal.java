package dev.muazsufi.renewal.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A renewal application. It is created PENDING with a deadline and only leaves that
 * state through {@link #decide(RenewalStatus, String, String, Instant)}.
 */
@Entity
@Table(name = "renewal")
public class Renewal {

	@Id
	private UUID id;

	@Column(name = "permit_no", nullable = false, length = 32)
	private String permitNo;

	@Column(name = "holder_id", nullable = false, length = 32)
	private String holderId;

	@Column(name = "permit_class", nullable = false, length = 16)
	private String permitClass;

	@Column(name = "requested_years", nullable = false)
	private short requestedYears;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private RenewalStatus status;

	@Column(name = "decision_reason", length = 255)
	private String decisionReason;

	@Column(name = "submitted_at", nullable = false)
	private Instant submittedAt;

	@Column(name = "deadline_at", nullable = false)
	private Instant deadlineAt;

	@Column(name = "decided_at")
	private Instant decidedAt;

	@Column(name = "decided_by", length = 64)
	private String decidedBy;

	@Version
	@Column(nullable = false)
	private long version;

	protected Renewal() {
	}

	public Renewal(UUID id, String permitNo, String holderId, String permitClass, short requestedYears,
			Instant submittedAt, Instant deadlineAt) {
		this.id = id;
		this.permitNo = permitNo;
		this.holderId = holderId;
		this.permitClass = permitClass;
		this.requestedYears = requestedYears;
		this.status = RenewalStatus.PENDING;
		this.submittedAt = submittedAt;
		this.deadlineAt = deadlineAt;
	}

	/**
	 * Moves the renewal out of PENDING exactly once. MANUAL_REVIEW counts as a decision here:
	 * the automatic path is over, and {@code decidedAt} records when it was escalated.
	 */
	public void decide(RenewalStatus outcome, String reason, String decidedBy, Instant at) {
		if (this.status.isFinal()) {
			throw new IllegalStateException("Renewal " + id + " is already " + status);
		}
		if (!outcome.isFinal()) {
			throw new IllegalArgumentException("Outcome must be a final status, not " + outcome);
		}
		this.status = outcome;
		this.decisionReason = reason;
		this.decidedBy = decidedBy;
		this.decidedAt = at;
	}

	/** A person closes a renewal that timed out into MANUAL_REVIEW. Only APPROVED or REJECTED are allowed. */
	public void resolveManually(RenewalStatus outcome, String reason, String decidedBy, Instant at) {
		if (this.status != RenewalStatus.MANUAL_REVIEW) {
			throw new IllegalStateException("Renewal " + id + " is " + status + ", not MANUAL_REVIEW");
		}
		if (outcome != RenewalStatus.APPROVED && outcome != RenewalStatus.REJECTED) {
			throw new IllegalArgumentException("A manual decision must be APPROVED or REJECTED, not " + outcome);
		}
		this.status = outcome;
		this.decisionReason = reason;
		this.decidedBy = decidedBy;
		this.decidedAt = at;
	}

	public UUID getId() {
		return id;
	}

	public String getPermitNo() {
		return permitNo;
	}

	public String getHolderId() {
		return holderId;
	}

	public String getPermitClass() {
		return permitClass;
	}

	public short getRequestedYears() {
		return requestedYears;
	}

	public RenewalStatus getStatus() {
		return status;
	}

	public String getDecisionReason() {
		return decisionReason;
	}

	public Instant getSubmittedAt() {
		return submittedAt;
	}

	public Instant getDeadlineAt() {
		return deadlineAt;
	}

	public Instant getDecidedAt() {
		return decidedAt;
	}

	public String getDecidedBy() {
		return decidedBy;
	}

	public long getVersion() {
		return version;
	}

}
