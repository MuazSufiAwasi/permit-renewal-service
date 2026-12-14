package dev.muazsufi.renewal;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import dev.muazsufi.renewal.application.RenewalService;
import dev.muazsufi.renewal.application.RenewalView;
import dev.muazsufi.renewal.config.RenewalProperties;
import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.domain.RenewalStatus;
import dev.muazsufi.renewal.messaging.CheckCompleted;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Short timeout and scan interval so the escalation path runs in seconds. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "renewal.checks.timeout=PT2S", "renewal.checks.scan-every=PT1S" })
@Import(TestcontainersConfiguration.class)
class TimeoutAndManualDecisionTests {

	private static final Duration WAIT = Duration.ofSeconds(30);

	@Value("${local.server.port}")
	int port;

	@Autowired
	KafkaTemplate<String, Object> kafka;

	@Autowired
	RenewalProperties props;

	@Test
	void escalatesToManualReviewWhenChecksDoNotAnswerInTime() throws Exception {
		RenewalView renewal = submit();
		reply(renewal.id(), "STATUS", CheckResult.PASS, "permit active");

		RenewalView escalated = awaitStatus(renewal.id(), RenewalStatus.MANUAL_REVIEW);

		assertThat(escalated.decidedBy()).isEqualTo(RenewalService.SYSTEM);
		assertThat(escalated.decisionReason()).isEqualTo("Timed out waiting for: BLACKLIST, MORTALITY");
		assertThat(escalated.decidedAt()).isAfterOrEqualTo(renewal.deadlineAt());

		// A late reply is recorded on its check row but the renewal stays in manual review.
		reply(renewal.id(), "BLACKLIST", CheckResult.PASS, "not listed");
		RenewalView after = awaitCheckAnswered(renewal.id(), "BLACKLIST");
		assertThat(after.status()).isEqualTo(RenewalStatus.MANUAL_REVIEW);
	}

	@Test
	void doesNotEscalateARenewalThatWasDecidedInTime() throws Exception {
		RenewalView renewal = submit();
		reply(renewal.id(), "STATUS", CheckResult.PASS, "permit active");
		reply(renewal.id(), "BLACKLIST", CheckResult.PASS, "not listed");
		reply(renewal.id(), "MORTALITY", CheckResult.PASS, "holder alive");
		RenewalView approved = awaitStatus(renewal.id(), RenewalStatus.APPROVED);

		Thread.sleep(props.checks().timeout().plusSeconds(2).toMillis());

		assertThat(get(renewal.id())).isEqualTo(approved);
	}

	@Test
	void aPersonClosesAManualReviewExactlyOnce() throws Exception {
		RenewalView renewal = submit();
		awaitStatus(renewal.id(), RenewalStatus.MANUAL_REVIEW);

		ResponseEntity<RenewalView> decided = decide(renewal.id(), "APPROVED", "Verified by phone", "officer-17");

		assertThat(decided.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(decided.getBody().status()).isEqualTo(RenewalStatus.APPROVED);
		assertThat(decided.getBody().decidedBy()).isEqualTo("officer-17");
		assertThat(decided.getBody().decisionReason()).isEqualTo("Verified by phone");
		assertThat(get(renewal.id())).isEqualTo(decided.getBody());

		assertThat(status(renewal.id(), "REJECTED", "changed my mind", "officer-17")).isEqualTo(HttpStatus.CONFLICT);
	}

	@Test
	void rejectsManualDecisionsThatAreNotAllowed() throws Exception {
		RenewalView pending = submit();

		assertThat(status(pending.id(), "APPROVED", "too early", "officer-17")).isEqualTo(HttpStatus.CONFLICT);
		assertThat(status(UUID.randomUUID(), "APPROVED", "nobody", "officer-17")).isEqualTo(HttpStatus.NOT_FOUND);

		RenewalView review = submit();
		awaitStatus(review.id(), RenewalStatus.MANUAL_REVIEW);
		assertThat(status(review.id(), "PENDING", "reopen", "officer-17")).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(status(review.id(), "MANUAL_REVIEW", "again", "officer-17")).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(status(review.id(), "APPROVED", "", "officer-17")).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(get(review.id()).status()).isEqualTo(RenewalStatus.MANUAL_REVIEW);
	}

	private RestClient client() {
		return RestClient.create("http://localhost:" + port);
	}

	private RenewalView submit() {
		return client().post().uri("/renewals").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("permitNo", "P-6001", "holderId", "H-3", "permitClass", "C", "requestedYears", 5))
				.retrieve().body(RenewalView.class);
	}

	private RenewalView get(UUID id) {
		return client().get().uri("/renewals/{id}", id).retrieve().body(RenewalView.class);
	}

	private ResponseEntity<RenewalView> decide(UUID id, String outcome, String reason, String by) {
		return client().post().uri("/renewals/{id}/decision", id).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("outcome", outcome, "reason", reason, "decidedBy", by)).retrieve()
				.toEntity(RenewalView.class);
	}

	private HttpStatus status(UUID id, String outcome, String reason, String by) {
		return client().post().uri("/renewals/{id}/decision", id).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("outcome", outcome, "reason", reason, "decidedBy", by))
				.exchange((req, res) -> HttpStatus.valueOf(res.getStatusCode().value()));
	}

	private void reply(UUID renewalId, String type, CheckResult result, String detail) throws Exception {
		CheckCompleted event = new CheckCompleted(UUID.randomUUID(), renewalId, type, result, detail, Instant.now());
		kafka.send(props.topics().checkCompleted(), renewalId.toString(), event).get();
	}

	private RenewalView awaitStatus(UUID id, RenewalStatus expected) throws InterruptedException {
		return await(id, v -> v.status() == expected, "status " + expected);
	}

	private RenewalView awaitCheckAnswered(UUID id, String type) throws InterruptedException {
		return await(id, v -> v.checks().stream().anyMatch(c -> c.checkType().equals(type) && c.answeredAt() != null),
				"check " + type + " answered");
	}

	private RenewalView await(UUID id, Predicate<RenewalView> condition, String what) throws InterruptedException {
		Instant deadline = Instant.now().plus(WAIT);
		RenewalView last = null;
		while (Instant.now().isBefore(deadline)) {
			last = get(id);
			if (condition.test(last)) {
				return last;
			}
			Thread.sleep(200);
		}
		throw new AssertionError("Timed out waiting for " + what + "; last state: " + last);
	}

}
