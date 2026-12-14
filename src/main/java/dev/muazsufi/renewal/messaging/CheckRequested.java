package dev.muazsufi.renewal.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * Published once per required check when a renewal is submitted. Keyed by renewal id so
 * every event for one renewal lands on the same partition.
 */
public record CheckRequested(
		UUID eventId,
		UUID renewalId,
		String checkType,
		String permitNo,
		String holderId,
		Instant requestedAt) {
}
