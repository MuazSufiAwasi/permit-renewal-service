package dev.muazsufi.renewal.application;

import dev.muazsufi.renewal.domain.RenewalStatus;

public record ManualDecisionCommand(RenewalStatus outcome, String reason, String decidedBy) {
}
