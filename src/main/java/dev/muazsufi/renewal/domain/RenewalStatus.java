package dev.muazsufi.renewal.domain;

public enum RenewalStatus {
	PENDING,
	APPROVED,
	REJECTED,
	MANUAL_REVIEW;

	public boolean isFinal() {
		return this != PENDING;
	}
}
