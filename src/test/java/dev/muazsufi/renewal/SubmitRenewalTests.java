package dev.muazsufi.renewal;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.muazsufi.renewal.application.RenewalView;
import dev.muazsufi.renewal.domain.RenewalStatus;
import dev.muazsufi.renewal.messaging.CheckRequested;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({ TestcontainersConfiguration.class, SubmitRenewalTests.KafkaProbe.class })
class SubmitRenewalTests {

	@Value("${local.server.port}")
	int port;

	@Autowired
	KafkaProbe probe;

	@Test
	void submitCreatesPendingRenewalAndPublishesOneRequestPerCheck() {
		RestClient client = RestClient.create("http://localhost:" + port);

		ResponseEntity<RenewalView> created = client.post().uri("/renewals").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("permitNo", "P-1001", "holderId", "H-42", "permitClass", "B2", "requestedYears", 2))
				.retrieve().toEntity(RenewalView.class);

		assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		RenewalView view = created.getBody();
		assertThat(view).isNotNull();
		assertThat(view.status()).isEqualTo(RenewalStatus.PENDING);
		assertThat(view.deadlineAt()).isAfter(view.submittedAt());
		assertThat(view.checks()).extracting(RenewalView.CheckView::checkType).containsExactly("STATUS", "BLACKLIST",
				"MORTALITY");
		assertThat(view.checks()).allSatisfy(c -> assertThat(c.result()).isNull());

		URI location = created.getHeaders().getLocation();
		assertThat(location).isNotNull();
		RenewalView fetched = client.get().uri(location).retrieve().body(RenewalView.class);
		assertThat(fetched).isEqualTo(view);

		List<CheckRequested> requests = probe.awaitForRenewal(view.id(), 3, Duration.ofSeconds(30));
		assertThat(requests).extracting(CheckRequested::checkType).containsExactlyInAnyOrder("STATUS", "BLACKLIST",
				"MORTALITY");
		assertThat(requests).allSatisfy(r -> {
			assertThat(r.permitNo()).isEqualTo("P-1001");
			assertThat(r.holderId()).isEqualTo("H-42");
			assertThat(r.eventId()).isNotNull();
			assertThat(r.requestedAt()).isBeforeOrEqualTo(Instant.now());
		});
		assertThat(requests).extracting(CheckRequested::eventId).doesNotHaveDuplicates();
	}

	@Test
	void rejectsInvalidSubmission() {
		RestClient client = RestClient.create("http://localhost:" + port);

		ResponseEntity<String> response = client.post().uri("/renewals").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("permitNo", "", "holderId", "H-42", "permitClass", "B2", "requestedYears", 9))
				.exchange((req, res) -> ResponseEntity.status(res.getStatusCode()).body(""));

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
	}

	@Test
	void unknownRenewalIs404() {
		RestClient client = RestClient.create("http://localhost:" + port);

		ResponseEntity<String> response = client.get().uri("/renewals/" + UUID.randomUUID())
				.exchange((req, res) -> ResponseEntity.status(res.getStatusCode()).body(""));

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}

	/** Collects everything published to the check-requested topic. */
	@TestConfiguration(proxyBeanMethods = false)
	static class KafkaProbe {

		private final List<CheckRequested> received = new CopyOnWriteArrayList<>();

		@KafkaListener(topics = "${renewal.topics.check-requested}", groupId = "submit-test-probe")
		void on(CheckRequested event) {
			received.add(event);
		}

		List<CheckRequested> awaitForRenewal(UUID renewalId, int expected, Duration timeout) {
			Instant deadline = Instant.now().plus(timeout);
			while (Instant.now().isBefore(deadline)) {
				List<CheckRequested> mine = received.stream().filter(r -> r.renewalId().equals(renewalId)).toList();
				if (mine.size() >= expected) {
					return mine;
				}
				try {
					Thread.sleep(200);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					break;
				}
			}
			return received.stream().filter(r -> r.renewalId().equals(renewalId)).toList();
		}

	}

}
