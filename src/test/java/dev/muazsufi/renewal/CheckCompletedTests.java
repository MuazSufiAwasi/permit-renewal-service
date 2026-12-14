package dev.muazsufi.renewal;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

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
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Drives the inbound consumer through Kafka and observes the outcome through the API. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CheckCompletedTests {

	private static final Duration WAIT = Duration.ofSeconds(30);

	@Value("${local.server.port}")
	int port;

	@Autowired
	KafkaTemplate<String, Object> kafka;

	@Autowired
	RenewalProperties props;

	@Test
	void approvesWhenEveryCheckReportsPass() throws Exception {
		RenewalView renewal = submit();

		reply(renewal.id(), "STATUS", CheckResult.PASS, "permit active");
		reply(renewal.id(), "BLACKLIST", CheckResult.PASS, "not listed");
		reply(renewal.id(), "MORTALITY", CheckResult.PASS, "holder alive");

		RenewalView decided = awaitStatus(renewal.id(), RenewalStatus.APPROVED);
		assertThat(decided.decidedBy()).isEqualTo(RenewalService.SYSTEM);
		assertThat(decided.decidedAt()).isNotNull();
		assertThat(decided.decisionReason()).isEqualTo("All checks passed: BLACKLIST, MORTALITY, STATUS");
		assertThat(decided.checks()).allSatisfy(c -> {
			assertThat(c.result()).isEqualTo(CheckResult.PASS);
			assertThat(c.answeredAt()).isNotNull();
		});
	}

	@Test
	void rejectsOnTheFirstFailAndKeepsTheDecisionWhenLateRepliesArrive() throws Exception {
		RenewalView renewal = submit();

		reply(renewal.id(), "BLACKLIST", CheckResult.FAIL, "listed since 2025");
		RenewalView rejected = awaitStatus(renewal.id(), RenewalStatus.REJECTED);
		assertThat(rejected.decisionReason()).isEqualTo("Failed checks: BLACKLIST");

		reply(renewal.id(), "STATUS", CheckResult.PASS, "permit active");
		reply(renewal.id(), "MORTALITY", CheckResult.PASS, "holder alive");
		RenewalView after = awaitCheckAnswered(renewal.id(), "MORTALITY");

		assertThat(after.status()).isEqualTo(RenewalStatus.REJECTED);
		assertThat(after.decidedAt()).isEqualTo(rejected.decidedAt());
		assertThat(after.checks()).allSatisfy(c -> assertThat(c.answeredAt()).isNotNull());
	}

	@Test
	void ignoresReplayedAndRepeatedRepliesForTheSameCheck() throws Exception {
		RenewalView renewal = submit();

		CheckCompleted first = event(renewal.id(), "STATUS", CheckResult.PASS, "first reply");
		send(first);
		awaitCheckAnswered(renewal.id(), "STATUS");

		// Same event id again (a redelivery) and a fresh event for the same check (a duplicate worker).
		send(new CheckCompleted(first.eventId(), renewal.id(), "STATUS", CheckResult.FAIL, "replayed", Instant.now()));
		send(event(renewal.id(), "STATUS", CheckResult.FAIL, "second worker"));

		reply(renewal.id(), "BLACKLIST", CheckResult.PASS, "not listed");
		reply(renewal.id(), "MORTALITY", CheckResult.PASS, "holder alive");

		RenewalView decided = awaitStatus(renewal.id(), RenewalStatus.APPROVED);
		RenewalView.CheckView status = decided.checks().stream().filter(c -> c.checkType().equals("STATUS"))
				.findFirst().orElseThrow();
		assertThat(status.result()).isEqualTo(CheckResult.PASS);
		assertThat(status.detail()).isEqualTo("first reply");
	}

	@Test
	void keepsConsumingAfterUnreadableAndIncompleteMessages() throws Exception {
		kafka.send(props.topics().checkCompleted(), "garbage", "not a check reply").get();
		kafka.send(props.topics().checkCompleted(), "incomplete", Map.of("renewalId", UUID.randomUUID().toString()))
				.get();
		send(event(UUID.randomUUID(), "STATUS", CheckResult.PASS, "unknown renewal"));

		RenewalView renewal = submit();
		reply(renewal.id(), "STATUS", CheckResult.PASS, "permit active");
		reply(renewal.id(), "BLACKLIST", CheckResult.PASS, "not listed");
		reply(renewal.id(), "MORTALITY", CheckResult.PASS, "holder alive");

		assertThat(awaitStatus(renewal.id(), RenewalStatus.APPROVED).status()).isEqualTo(RenewalStatus.APPROVED);
	}

	private RestClient client() {
		return RestClient.create("http://localhost:" + port);
	}

	private RenewalView submit() {
		return client().post().uri("/renewals").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("permitNo", "P-3001", "holderId", "H-9", "permitClass", "A1", "requestedYears", 1))
				.retrieve().body(RenewalView.class);
	}

	private RenewalView get(UUID id) {
		return client().get().uri("/renewals/{id}", id).retrieve().body(RenewalView.class);
	}

	private static CheckCompleted event(UUID renewalId, String type, CheckResult result, String detail) {
		return new CheckCompleted(UUID.randomUUID(), renewalId, type, result, detail, Instant.now());
	}

	private void reply(UUID renewalId, String type, CheckResult result, String detail) throws Exception {
		send(event(renewalId, type, result, detail));
	}

	private void send(CheckCompleted event) throws InterruptedException, ExecutionException {
		kafka.send(props.topics().checkCompleted(), event.renewalId().toString(), event).get();
	}

	private RenewalView awaitStatus(UUID id, RenewalStatus expected) throws InterruptedException {
		return await(id, v -> v.status() == expected, "status " + expected);
	}

	private RenewalView awaitCheckAnswered(UUID id, String type) throws InterruptedException {
		return await(id, v -> v.checks().stream().anyMatch(c -> c.checkType().equals(type) && c.answeredAt() != null),
				"check " + type + " answered");
	}

	private RenewalView await(UUID id, java.util.function.Predicate<RenewalView> condition, String what)
			throws InterruptedException {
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
