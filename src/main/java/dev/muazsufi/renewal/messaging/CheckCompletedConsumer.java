package dev.muazsufi.renewal.messaging;

import dev.muazsufi.renewal.application.RenewalService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Applies check replies. The record is acknowledged after the service transaction commits,
 * so a crash in between redelivers the event and the idempotency ledger discards it.
 * Messages that cannot be deserialised are skipped by the error-handling deserializer and
 * logged; a parseable but incomplete event is logged and skipped here.
 */
@Component
public class CheckCompletedConsumer {

	private static final Logger log = LoggerFactory.getLogger(CheckCompletedConsumer.class);

	private final RenewalService service;

	public CheckCompletedConsumer(RenewalService service) {
		this.service = service;
	}

	@KafkaListener(topics = "${renewal.topics.check-completed}", properties = {
			"spring.json.value.default.type=dev.muazsufi.renewal.messaging.CheckCompleted",
			"spring.json.use.type.headers=false" })
	public void on(CheckCompleted event) {
		if (!event.isWellFormed()) {
			log.warn("Skipping malformed check reply {}", event);
			return;
		}
		service.recordCheckResult(event);
	}

}
