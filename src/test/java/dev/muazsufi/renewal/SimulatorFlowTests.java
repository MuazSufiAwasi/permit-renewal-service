package dev.muazsufi.renewal;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import dev.muazsufi.renewal.application.RenewalView;
import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.domain.RenewalStatus;
import dev.muazsufi.renewal.simulator.CheckSimulator;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole loop with nobody in the middle: submit, the simulator answers over Kafka, the
 * service decides. Random behaviour is switched off so each case is deterministic.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = { "renewal.checks.timeout=PT3S",
		"renewal.checks.scan-every=PT1S", "renewal.simulator.min-delay=PT0.1S", "renewal.simulator.max-delay=PT0.5S",
		"renewal.simulator.fail-probability=0", "renewal.simulator.silent-probability=0" })
@ActiveProfiles("simulator")
@Import(TestcontainersConfiguration.class)
class SimulatorFlowTests {

	private static final Duration WAIT = Duration.ofSeconds(30);

	@Value("${local.server.port}")
	int port;

	@Test
	void ordinaryPermitIsApprovedWithoutAnyManualStep() throws Exception {
		RenewalView renewal = submit("P-7001");

		RenewalView decided = awaitStatus(renewal.id(), RenewalStatus.APPROVED);

		assertThat(decided.checks()).hasSize(3).allSatisfy(c -> {
			assertThat(c.result()).isEqualTo(CheckResult.PASS);
			assertThat(c.detail()).isEqualTo("simulated PASS for " + c.checkType());
		});
	}

	@Test
	void failSuffixRejects() throws Exception {
		RenewalView renewal = submit("P-7002" + CheckSimulator.FAIL_SUFFIX);

		RenewalView decided = awaitStatus(renewal.id(), RenewalStatus.REJECTED);

		assertThat(decided.decisionReason()).startsWith("Failed checks: ");
	}

	@Test
	void silentSuffixEndsInManualReview() throws Exception {
		RenewalView renewal = submit("P-7003" + CheckSimulator.SILENT_SUFFIX);

		RenewalView decided = awaitStatus(renewal.id(), RenewalStatus.MANUAL_REVIEW);

		assertThat(decided.decisionReason()).isEqualTo("Timed out waiting for: BLACKLIST, MORTALITY, STATUS");
		assertThat(decided.checks()).allSatisfy(c -> assertThat(c.result()).isNull());
	}

	private RestClient client() {
		return RestClient.create("http://localhost:" + port);
	}

	private RenewalView submit(String permitNo) {
		return client().post().uri("/renewals").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("permitNo", permitNo, "holderId", "H-5", "permitClass", "B2", "requestedYears", 2))
				.retrieve().body(RenewalView.class);
	}

	private RenewalView awaitStatus(UUID id, RenewalStatus expected) throws InterruptedException {
		Instant deadline = Instant.now().plus(WAIT);
		RenewalView last = null;
		while (Instant.now().isBefore(deadline)) {
			last = client().get().uri("/renewals/{id}", id).retrieve().body(RenewalView.class);
			if (last.status() == expected) {
				return last;
			}
			Thread.sleep(200);
		}
		throw new AssertionError("Timed out waiting for status " + expected + "; last state: " + last);
	}

}
