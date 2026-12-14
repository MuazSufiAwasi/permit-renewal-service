package dev.muazsufi.renewal.config;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(RenewalProperties.class)
public class RenewalConfig {

	/** Microsecond ticks: PostgreSQL stores TIMESTAMPTZ to the microsecond, so what the API returns on submit equals what is read back. */
	@Bean
	Clock clock() {
		return Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS));
	}

	/** Topics are declared here so the service does not depend on broker auto-creation. */
	@Bean
	NewTopic checkRequestedTopic(RenewalProperties props) {
		return TopicBuilder.name(props.topics().checkRequested()).partitions(3).replicas(1).build();
	}

	@Bean
	NewTopic checkCompletedTopic(RenewalProperties props) {
		return TopicBuilder.name(props.topics().checkCompleted()).partitions(3).replicas(1).build();
	}

}
