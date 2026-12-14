package dev.muazsufi.renewal.application;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.domain.RenewalCheck;
import dev.muazsufi.renewal.domain.RenewalStatus;

/**
 * Decides a renewal from the state of its checks. Any FAIL rejects at once; APPROVED needs
 * every check answered with PASS; otherwise the renewal stays pending. Pure function so the
 * rule can be unit tested without a database.
 */
public final class CompletionRule {

	public record Decision(RenewalStatus outcome, String reason) {
	}

	private CompletionRule() {
	}

	public static Optional<Decision> evaluate(Collection<RenewalCheck> checks) {
		List<String> failed = checks.stream().filter(c -> c.getResult() == CheckResult.FAIL)
				.map(c -> c.getId().getCheckType()).sorted().toList();
		if (!failed.isEmpty()) {
			return Optional.of(new Decision(RenewalStatus.REJECTED, "Failed checks: " + String.join(", ", failed)));
		}
		if (checks.isEmpty() || checks.stream().anyMatch(c -> !c.isAnswered())) {
			return Optional.empty();
		}
		String passed = checks.stream().map(c -> c.getId().getCheckType()).sorted()
				.collect(Collectors.joining(", "));
		return Optional.of(new Decision(RenewalStatus.APPROVED, "All checks passed: " + passed));
	}

}
