package dev.muazsufi.renewal.simulator;

import java.time.Duration;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The {@code renewal.simulator.*} block, read only when the {@code simulator} profile is
 * active. Replies arrive after a random delay between {@code minDelay} and {@code maxDelay};
 * each check fails with {@code failProbability} and stays silent with {@code silentProbability}.
 */
@Validated
@ConfigurationProperties("renewal.simulator")
public record SimulatorProperties(@NotNull Duration minDelay, @NotNull Duration maxDelay,
		@DecimalMin("0.0") @DecimalMax("1.0") double failProbability,
		@DecimalMin("0.0") @DecimalMax("1.0") double silentProbability) {
}
