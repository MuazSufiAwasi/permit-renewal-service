package dev.muazsufi.renewal.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class RenewalTests {

	private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

	@Test
	void startsPendingWithTheGivenDeadline() {
		Renewal r = pending();

		assertThat(r.getStatus()).isEqualTo(RenewalStatus.PENDING);
		assertThat(r.getDeadlineAt()).isEqualTo(T0.plusSeconds(120));
		assertThat(r.getDecidedAt()).isNull();
	}

	@Test
	void decidesExactlyOnce() {
		Renewal r = pending();
		r.decide(RenewalStatus.APPROVED, "all passed", "system", T0.plusSeconds(5));

		assertThat(r.getStatus()).isEqualTo(RenewalStatus.APPROVED);
		assertThat(r.getDecidedBy()).isEqualTo("system");
		assertThatIllegalStateException()
				.isThrownBy(() -> r.decide(RenewalStatus.REJECTED, "again", "system", T0.plusSeconds(6)));
	}

	@Test
	void cannotDecideBackToPending() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> pending().decide(RenewalStatus.PENDING, "no", "system", T0));
	}

	@Test
	void manualResolutionOnlyFromManualReviewAndOnlyToAFinalOutcome() {
		Renewal r = pending();
		assertThatIllegalStateException()
				.isThrownBy(() -> r.resolveManually(RenewalStatus.APPROVED, "too early", "officer", T0));

		r.decide(RenewalStatus.MANUAL_REVIEW, "timed out", "system", T0.plusSeconds(120));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> r.resolveManually(RenewalStatus.MANUAL_REVIEW, "again", "officer", T0));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> r.resolveManually(RenewalStatus.PENDING, "reopen", "officer", T0));

		r.resolveManually(RenewalStatus.REJECTED, "documents missing", "officer-3", T0.plusSeconds(300));
		assertThat(r.getStatus()).isEqualTo(RenewalStatus.REJECTED);
		assertThat(r.getDecidedBy()).isEqualTo("officer-3");
		assertThat(r.getDecidedAt()).isEqualTo(T0.plusSeconds(300));
		assertThatIllegalStateException()
				.isThrownBy(() -> r.resolveManually(RenewalStatus.APPROVED, "undo", "officer-3", T0));
	}

	@Test
	void checkAnswersOnce() {
		RenewalCheck check = new RenewalCheck(new RenewalCheckId(UUID.randomUUID(), "STATUS"), T0);
		assertThat(check.isAnswered()).isFalse();

		assertThat(check.answer(CheckResult.PASS, "first", T0.plusSeconds(1))).isTrue();
		assertThat(check.answer(CheckResult.FAIL, "second", T0.plusSeconds(2))).isFalse();

		assertThat(check.getResult()).isEqualTo(CheckResult.PASS);
		assertThat(check.getDetail()).isEqualTo("first");
		assertThat(check.getAnsweredAt()).isEqualTo(T0.plusSeconds(1));
	}

	private static Renewal pending() {
		return new Renewal(UUID.randomUUID(), "P-1", "H-1", "B2", (short) 1, T0, T0.plusSeconds(120));
	}

}
