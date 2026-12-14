package dev.muazsufi.renewal.application;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Moves renewals that waited too long to MANUAL_REVIEW. The scan is a cheap read on the
 * partial index; each escalation then runs in its own transaction under the renewal row lock
 * and re-checks the state, so a reply that lands at the same moment, or a second instance
 * running the same scan, cannot decide the renewal twice.
 */
@Component
public class TimeoutScheduler {

	private static final Logger log = LoggerFactory.getLogger(TimeoutScheduler.class);

	private final RenewalService service;

	public TimeoutScheduler(RenewalService service) {
		this.service = service;
	}

	@Scheduled(fixedDelayString = "${renewal.checks.scan-every}", initialDelayString = "${renewal.checks.scan-every}")
	public void escalateTimedOutRenewals() {
		List<UUID> overdue = service.findOverdue();
		for (UUID id : overdue) {
			try {
				service.escalateIfStillOverdue(id);
			}
			catch (RuntimeException ex) {
				log.error("Could not escalate renewal {}", id, ex);
			}
		}
	}

}
