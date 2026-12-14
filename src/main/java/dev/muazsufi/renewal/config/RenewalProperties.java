package dev.muazsufi.renewal.config;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The {@code renewal.*} block of application.yml. */
@Validated
@ConfigurationProperties("renewal")
public record RenewalProperties(@NotNull Checks checks, @NotNull Topics topics) {

	/**
	 * {@code timeout} is how long a renewal may wait for its checks; {@code scanEvery} is how
	 * often the scheduler looks for renewals past that deadline.
	 */
	public record Checks(@NotEmpty List<String> required, @NotNull Duration timeout, @NotNull Duration scanEvery) {
	}

	public record Topics(@NotBlank String checkRequested, @NotBlank String checkCompleted) {
	}

}
