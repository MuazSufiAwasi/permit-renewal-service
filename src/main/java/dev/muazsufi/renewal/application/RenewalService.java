package dev.muazsufi.renewal.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.muazsufi.renewal.config.RenewalProperties;
import dev.muazsufi.renewal.domain.ProcessedEvent;
import dev.muazsufi.renewal.domain.ProcessedEventRepository;
import dev.muazsufi.renewal.domain.Renewal;
import dev.muazsufi.renewal.domain.RenewalCheck;
import dev.muazsufi.renewal.domain.RenewalCheckId;
import dev.muazsufi.renewal.domain.RenewalCheckRepository;
import dev.muazsufi.renewal.domain.RenewalRepository;
import dev.muazsufi.renewal.domain.RenewalStatus;
import dev.muazsufi.renewal.messaging.CheckCompleted;
import dev.muazsufi.renewal.messaging.CheckRequested;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RenewalService {

	/** Recorded as {@code decided_by} when the completion rule, not a person, decides. */
	public static final String SYSTEM = "system";

	private static final Logger log = LoggerFactory.getLogger(RenewalService.class);

	private final RenewalRepository renewals;
	private final RenewalCheckRepository checks;
	private final ProcessedEventRepository processedEvents;
	private final RenewalProperties props;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public RenewalService(RenewalRepository renewals, RenewalCheckRepository checks,
			ProcessedEventRepository processedEvents, RenewalProperties props, ApplicationEventPublisher events,
			Clock clock) {
		this.renewals = renewals;
		this.checks = checks;
		this.processedEvents = processedEvents;
		this.props = props;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Creates the renewal in PENDING with one check row per required check. The outbound
	 * check requests are raised as an in-process event and published to Kafka only after
	 * this transaction commits, so a rolled-back renewal never asks for checks.
	 */
	@Transactional
	public RenewalView submit(SubmitRenewalCommand cmd) {
		Instant now = clock.instant();
		Renewal renewal = new Renewal(UUID.randomUUID(), cmd.permitNo(), cmd.holderId(), cmd.permitClass(),
				cmd.requestedYears(), now, now.plus(props.checks().timeout()));
		renewals.save(renewal);

		List<RenewalCheck> checkRows = new ArrayList<>();
		List<CheckRequested> requests = new ArrayList<>();
		for (String type : props.checks().required()) {
			checkRows.add(new RenewalCheck(new RenewalCheckId(renewal.getId(), type), now));
			requests.add(new CheckRequested(UUID.randomUUID(), renewal.getId(), type, renewal.getPermitNo(),
					renewal.getHolderId(), now));
		}
		checks.saveAll(checkRows);

		events.publishEvent(new RenewalSubmitted(renewal.getId(), List.copyOf(requests)));
		return RenewalView.of(renewal, checkRows);
	}

	@Transactional(readOnly = true)
	public RenewalView get(UUID id) {
		Renewal renewal = renewals.findById(id).orElseThrow(() -> new RenewalNotFoundException(id));
		return RenewalView.of(renewal, inConfiguredOrder(checks.findByIdRenewalId(id)));
	}

	/**
	 * Applies one check reply and decides the renewal if the completion rule now has an
	 * answer. The event id goes into the ledger in the same transaction as the state change,
	 * so a replay finds it and stops. The renewal row is locked first, so two replies for the
	 * same renewal arriving on different consumers are applied one after the other and the
	 * second one sees the result of the first.
	 */
	@Transactional
	public void recordCheckResult(CheckCompleted event) {
		if (processedEvents.existsById(event.eventId())) {
			log.info("Ignoring replayed event {} for renewal {}", event.eventId(), event.renewalId());
			return;
		}
		Instant now = clock.instant();
		processedEvents.save(new ProcessedEvent(event.eventId(), props.topics().checkCompleted(), now));

		Optional<Renewal> found = renewals.findForUpdate(event.renewalId());
		if (found.isEmpty()) {
			log.warn("Check reply {} refers to unknown renewal {}", event.eventId(), event.renewalId());
			return;
		}
		Renewal renewal = found.get();
		Optional<RenewalCheck> foundCheck = checks.findById(new RenewalCheckId(renewal.getId(), event.checkType()));
		if (foundCheck.isEmpty()) {
			log.warn("Check reply {} names check {} which renewal {} never requested", event.eventId(),
					event.checkType(), renewal.getId());
			return;
		}
		if (!foundCheck.get().answer(event.result(), event.detail(), now)) {
			log.info("Check {} of renewal {} was already answered; event {} ignored", event.checkType(),
					renewal.getId(), event.eventId());
			return;
		}
		if (renewal.getStatus().isFinal()) {
			log.info("Late {} reply recorded for renewal {}, which is already {}", event.checkType(),
					renewal.getId(), renewal.getStatus());
			return;
		}
		CompletionRule.evaluate(checks.findByIdRenewalId(renewal.getId())).ifPresent(decision -> {
			renewal.decide(decision.outcome(), decision.reason(), SYSTEM, now);
			log.info("Renewal {} {}: {}", renewal.getId(), decision.outcome(), decision.reason());
		});
	}

	/** Ids of pending renewals whose deadline has passed, oldest first. */
	@Transactional(readOnly = true)
	public List<UUID> findOverdue() {
		return renewals.findPendingPastDeadline(clock.instant()).stream().map(Renewal::getId).toList();
	}

	/**
	 * Escalates one renewal to MANUAL_REVIEW if, under the row lock, it is still pending and
	 * still past its deadline. Returns false when a reply or another instance got there first.
	 */
	@Transactional
	public boolean escalateIfStillOverdue(UUID id) {
		Instant now = clock.instant();
		Renewal renewal = renewals.findForUpdate(id).orElse(null);
		if (renewal == null || renewal.getStatus().isFinal() || !renewal.getDeadlineAt().isBefore(now)) {
			return false;
		}
		List<String> unanswered = checks.findByIdRenewalId(id).stream().filter(c -> !c.isAnswered())
				.map(c -> c.getId().getCheckType()).sorted().toList();
		String reason = "Timed out waiting for: " + String.join(", ", unanswered);
		renewal.decide(RenewalStatus.MANUAL_REVIEW, reason, SYSTEM, now);
		log.info("Renewal {} MANUAL_REVIEW: {}", id, reason);
		return true;
	}

	/** A person closes a renewal that is in MANUAL_REVIEW. */
	@Transactional
	public RenewalView decideManually(UUID id, ManualDecisionCommand cmd) {
		Renewal renewal = renewals.findForUpdate(id).orElseThrow(() -> new RenewalNotFoundException(id));
		try {
			renewal.resolveManually(cmd.outcome(), cmd.reason(), cmd.decidedBy(), clock.instant());
		}
		catch (IllegalStateException ex) {
			throw new RenewalStateException(ex.getMessage());
		}
		catch (IllegalArgumentException ex) {
			throw new InvalidDecisionException(ex.getMessage());
		}
		log.info("Renewal {} {} by {}: {}", id, cmd.outcome(), cmd.decidedBy(), cmd.reason());
		return RenewalView.of(renewal, inConfiguredOrder(checks.findByIdRenewalId(id)));
	}

	/** Checks are presented in the configured order, whatever order the database returns them in. */
	private List<RenewalCheck> inConfiguredOrder(List<RenewalCheck> rows) {
		List<String> order = props.checks().required();
		return rows.stream()
				.sorted(Comparator.comparingInt(c -> order.indexOf(c.getId().getCheckType())))
				.toList();
	}

}
