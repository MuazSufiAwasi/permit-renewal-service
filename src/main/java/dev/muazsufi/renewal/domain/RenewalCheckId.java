package dev.muazsufi.renewal.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class RenewalCheckId implements Serializable {

	@Column(name = "renewal_id", nullable = false)
	private UUID renewalId;

	@Column(name = "check_type", nullable = false, length = 32)
	private String checkType;

	protected RenewalCheckId() {
	}

	public RenewalCheckId(UUID renewalId, String checkType) {
		this.renewalId = renewalId;
		this.checkType = checkType;
	}

	public UUID getRenewalId() {
		return renewalId;
	}

	public String getCheckType() {
		return checkType;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof RenewalCheckId other && renewalId.equals(other.renewalId)
				&& checkType.equals(other.checkType);
	}

	@Override
	public int hashCode() {
		return Objects.hash(renewalId, checkType);
	}

}
