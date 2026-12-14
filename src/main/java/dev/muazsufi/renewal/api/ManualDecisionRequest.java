package dev.muazsufi.renewal.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import dev.muazsufi.renewal.application.ManualDecisionCommand;
import dev.muazsufi.renewal.domain.RenewalStatus;

/** Body of {@code POST /renewals/{id}/decision}. */
public record ManualDecisionRequest(@NotNull RenewalStatus outcome, @NotBlank @Size(max = 255) String reason,
		@NotBlank @Size(max = 64) String decidedBy) {

	ManualDecisionCommand toCommand() {
		return new ManualDecisionCommand(outcome, reason, decidedBy);
	}

}
