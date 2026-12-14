package dev.muazsufi.renewal.messaging;

import java.time.Instant;
import java.util.UUID;

import dev.muazsufi.renewal.domain.CheckResult;

/**
 * Inbound reply from a check worker on {@code renewal.check.completed}. {@code eventId}
 * is the idempotency key: a replay with the same id is acknowledged and ignored.
 */
public record CheckCompleted(UUID eventId, UUID renewalId, String checkType, CheckResult result, String detail,
		Instant completedAt) {

	/** A reply the service can act on. Anything else is logged and skipped, never retried. */
	public boolean isWellFormed() {
		return eventId != null && renewalId != null && checkType != null && !checkType.isBlank() && result != null;
	}

}
