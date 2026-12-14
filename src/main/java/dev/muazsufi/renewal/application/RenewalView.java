package dev.muazsufi.renewal.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import dev.muazsufi.renewal.domain.CheckResult;
import dev.muazsufi.renewal.domain.Renewal;
import dev.muazsufi.renewal.domain.RenewalCheck;
import dev.muazsufi.renewal.domain.RenewalStatus;

/** Read model returned by the API: the renewal plus the state of each check. */
public record RenewalView(
		UUID id,
		String permitNo,
		String holderId,
		String permitClass,
		short requestedYears,
		RenewalStatus status,
		String decisionReason,
		Instant submittedAt,
		Instant deadlineAt,
		Instant decidedAt,
		String decidedBy,
		List<CheckView> checks) {

	public record CheckView(String checkType, CheckResult result, String detail, Instant requestedAt,
			Instant answeredAt) {

		static CheckView of(RenewalCheck c) {
			return new CheckView(c.getId().getCheckType(), c.getResult(), c.getDetail(), c.getRequestedAt(),
					c.getAnsweredAt());
		}
	}

	public static RenewalView of(Renewal r, List<RenewalCheck> checks) {
		return new RenewalView(r.getId(), r.getPermitNo(), r.getHolderId(), r.getPermitClass(),
				r.getRequestedYears(), r.getStatus(), r.getDecisionReason(), r.getSubmittedAt(),
				r.getDeadlineAt(), r.getDecidedAt(), r.getDecidedBy(),
				checks.stream().map(CheckView::of).toList());
	}

}
