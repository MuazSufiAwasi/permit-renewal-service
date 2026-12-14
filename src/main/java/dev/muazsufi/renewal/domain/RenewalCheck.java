package dev.muazsufi.renewal.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** One check a renewal is waiting for. {@code result} is null until the check replies. */
@Entity
@Table(name = "renewal_check")
public class RenewalCheck {

	@EmbeddedId
	private RenewalCheckId id;

	@Enumerated(EnumType.STRING)
	@Column(length = 8)
	private CheckResult result;

	@Column(length = 255)
	private String detail;

	@Column(name = "requested_at", nullable = false)
	private Instant requestedAt;

	@Column(name = "answered_at")
	private Instant answeredAt;

	protected RenewalCheck() {
	}

	public RenewalCheck(RenewalCheckId id, Instant requestedAt) {
		this.id = id;
		this.requestedAt = requestedAt;
	}

	/** Records the reply. Returns false if the check had already been answered. */
	public boolean answer(CheckResult result, String detail, Instant at) {
		if (this.result != null) {
			return false;
		}
		this.result = result;
		this.detail = detail;
		this.answeredAt = at;
		return true;
	}

	public boolean isAnswered() {
		return result != null;
	}

	public RenewalCheckId getId() {
		return id;
	}

	public CheckResult getResult() {
		return result;
	}

	public String getDetail() {
		return detail;
	}

	public Instant getRequestedAt() {
		return requestedAt;
	}

	public Instant getAnsweredAt() {
		return answeredAt;
	}

}
