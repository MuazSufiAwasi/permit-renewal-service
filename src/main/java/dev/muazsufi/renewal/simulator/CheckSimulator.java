package dev.muazsufi.renewal.simulator;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;

import dev.muazsufi.renewal.config.RenewalProperties;
import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.messaging.CheckCompleted;
import dev.muazsufi.renewal.messaging.CheckRequested;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Stands in for the real check workers so the whole flow can run locally. Active only with
 * the {@code simulator} profile. Besides the random behaviour in {@link SimulatorProperties},
 * two permit-number suffixes give deterministic outcomes for demos and tests:
 * {@value #FAIL_SUFFIX} fails every check and {@value #SILENT_SUFFIX} never answers.
 */
@Component
@Profile("simulator")
public class CheckSimulator {

	public static final String FAIL_SUFFIX = ".FAIL";
	public static final String SILENT_SUFFIX = ".SILENT";

	private static final Logger log = LoggerFactory.getLogger(CheckSimulator.class);

	private final KafkaTemplate<String, Object> kafka;
	private final SimulatorProperties props;
	private final String replyTopic;
	private final Clock clock;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "check-simulator");
		t.setDaemon(true);
		return t;
	});

	public CheckSimulator(KafkaTemplate<String, Object> kafka, SimulatorProperties props, RenewalProperties renewal,
			Clock clock) {
		this.kafka = kafka;
		this.props = props;
		this.replyTopic = renewal.topics().checkCompleted();
		this.clock = clock;
	}

	@KafkaListener(topics = "${renewal.topics.check-requested}", groupId = "check-simulator", properties = {
			"spring.json.value.default.type=dev.muazsufi.renewal.messaging.CheckRequested",
			"spring.json.use.type.headers=false" })
	public void on(CheckRequested request) {
		String permit = request.permitNo();
		if (permit.endsWith(SILENT_SUFFIX) || roll(props.silentProbability())) {
			log.info("Simulator stays silent on {} for renewal {}", request.checkType(), request.renewalId());
			return;
		}
		CheckResult result = permit.endsWith(FAIL_SUFFIX) || roll(props.failProbability()) ? CheckResult.FAIL
				: CheckResult.PASS;
		Duration delay = randomDelay();
		scheduler.schedule(() -> reply(request, result), delay.toMillis(), TimeUnit.MILLISECONDS);
		log.debug("Simulator will answer {} {} for renewal {} in {} ms", request.checkType(), result,
				request.renewalId(), delay.toMillis());
	}

	private void reply(CheckRequested request, CheckResult result) {
		CheckCompleted reply = new CheckCompleted(UUID.randomUUID(), request.renewalId(), request.checkType(), result,
				"simulated " + result + " for " + request.checkType(), clock.instant());
		kafka.send(replyTopic, request.renewalId().toString(), reply).whenComplete((meta, ex) -> {
			if (ex != null) {
				log.error("Simulator could not answer {} for renewal {}", request.checkType(), request.renewalId(),
						ex);
			}
		});
	}

	private boolean roll(double probability) {
		return probability > 0 && ThreadLocalRandom.current().nextDouble() < probability;
	}

	private Duration randomDelay() {
		long min = props.minDelay().toMillis();
		long max = Math.max(min, props.maxDelay().toMillis());
		return Duration.ofMillis(min == max ? min : ThreadLocalRandom.current().nextLong(min, max + 1));
	}

	@PreDestroy
	void shutdown() {
		scheduler.shutdownNow();
	}

}
