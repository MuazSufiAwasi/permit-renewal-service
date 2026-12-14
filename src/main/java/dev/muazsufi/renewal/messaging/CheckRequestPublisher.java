package dev.muazsufi.renewal.messaging;

import dev.muazsufi.renewal.application.RenewalSubmitted;
import dev.muazsufi.renewal.config.RenewalProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends one {@link CheckRequested} per check after the submit transaction has committed.
 * A send failure is logged; the renewal still times out to manual review, which is the
 * documented safety net until an outbox is added.
 */
@Component
public class CheckRequestPublisher {

	private static final Logger log = LoggerFactory.getLogger(CheckRequestPublisher.class);

	private final KafkaTemplate<String, Object> kafka;
	private final String topic;

	public CheckRequestPublisher(KafkaTemplate<String, Object> kafka, RenewalProperties props) {
		this.kafka = kafka;
		this.topic = props.topics().checkRequested();
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(RenewalSubmitted submitted) {
		for (CheckRequested request : submitted.checkRequests()) {
			kafka.send(topic, request.renewalId().toString(), request).whenComplete((result, ex) -> {
				if (ex != null) {
					log.error("Failed to publish {} for renewal {}", request.checkType(), request.renewalId(), ex);
				}
				else {
					log.debug("Published {} for renewal {} to {}-{}@{}", request.checkType(), request.renewalId(),
							result.getRecordMetadata().topic(), result.getRecordMetadata().partition(),
							result.getRecordMetadata().offset());
				}
			});
		}
	}

}
