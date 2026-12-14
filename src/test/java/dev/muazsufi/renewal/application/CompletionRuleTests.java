package dev.muazsufi.renewal.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.domain.RenewalCheck;
import dev.muazsufi.renewal.domain.RenewalCheckId;
import dev.muazsufi.renewal.domain.RenewalStatus;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CompletionRuleTests {

	private static final UUID RENEWAL = UUID.randomUUID();
	private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

	@Test
	void staysPendingWhileAnyCheckIsUnanswered() {
		List<RenewalCheck> checks = List.of(answered("STATUS", CheckResult.PASS), answered("BLACKLIST", CheckResult.PASS),
				unanswered("MORTALITY"));

		assertThat(CompletionRule.evaluate(checks)).isEmpty();
	}

	@Test
	void approvesWhenEveryCheckPassed() {
		List<RenewalCheck> checks = List.of(answered("STATUS", CheckResult.PASS), answered("BLACKLIST", CheckResult.PASS),
				answered("MORTALITY", CheckResult.PASS));

		Optional<CompletionRule.Decision> decision = CompletionRule.evaluate(checks);

		assertThat(decision).isPresent();
		assertThat(decision.get().outcome()).isEqualTo(RenewalStatus.APPROVED);
		assertThat(decision.get().reason()).isEqualTo("All checks passed: BLACKLIST, MORTALITY, STATUS");
	}

	@Test
	void rejectsOnFirstFailureWithoutWaitingForTheRest() {
		List<RenewalCheck> checks = List.of(unanswered("STATUS"), answered("BLACKLIST", CheckResult.FAIL),
				unanswered("MORTALITY"));

		Optional<CompletionRule.Decision> decision = CompletionRule.evaluate(checks);

		assertThat(decision).isPresent();
		assertThat(decision.get().outcome()).isEqualTo(RenewalStatus.REJECTED);
		assertThat(decision.get().reason()).isEqualTo("Failed checks: BLACKLIST");
	}

	@Test
	void listsEveryFailedCheckInTheReason() {
		List<RenewalCheck> checks = List.of(answered("STATUS", CheckResult.FAIL), answered("BLACKLIST", CheckResult.PASS),
				answered("MORTALITY", CheckResult.FAIL));

		assertThat(CompletionRule.evaluate(checks)).get().extracting(CompletionRule.Decision::reason)
				.isEqualTo("Failed checks: MORTALITY, STATUS");
	}

	@Test
	void neverApprovesWithNoChecks() {
		assertThat(CompletionRule.evaluate(List.of())).isEmpty();
	}

	private static RenewalCheck unanswered(String type) {
		return new RenewalCheck(new RenewalCheckId(RENEWAL, type), T0);
	}

	private static RenewalCheck answered(String type, CheckResult result) {
		RenewalCheck check = unanswered(type);
		check.answer(result, result + " by test", T0.plusSeconds(1));
		return check;
	}

}
