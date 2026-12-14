package dev.muazsufi.renewal.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Idempotency ledger: one row per inbound event that has been applied. */
@Entity
@Table(name = "processed_event")
public class ProcessedEvent {

	@Id
	@Column(name = "event_id")
	private UUID eventId;

	@Column(nullable = false, length = 64)
	private String topic;

	@Column(name = "processed_at", nullable = false)
	private Instant processedAt;

	protected ProcessedEvent() {
	}

	public ProcessedEvent(UUID eventId, String topic, Instant processedAt) {
		this.eventId = eventId;
		this.topic = topic;
		this.processedAt = processedAt;
	}

	public UUID getEventId() {
		return eventId;
	}

	public String getTopic() {
		return topic;
	}

	public Instant getProcessedAt() {
		return processedAt;
	}

}
