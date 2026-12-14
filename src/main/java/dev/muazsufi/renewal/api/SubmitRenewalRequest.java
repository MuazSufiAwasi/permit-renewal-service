package dev.muazsufi.renewal.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import dev.muazsufi.renewal.application.SubmitRenewalCommand;

public record SubmitRenewalRequest(
		@NotBlank @Size(max = 32) String permitNo,
		@NotBlank @Size(max = 32) String holderId,
		@NotBlank @Size(max = 16) String permitClass,
		@NotNull @Min(1) @Max(5) Short requestedYears) {

	SubmitRenewalCommand toCommand() {
		return new SubmitRenewalCommand(permitNo, holderId, permitClass, requestedYears);
	}

}
