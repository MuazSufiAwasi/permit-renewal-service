package dev.muazsufi.renewal.application;

import java.util.List;
import java.util.UUID;

import dev.muazsufi.renewal.messaging.CheckRequested;

/** In-process event raised inside the submit transaction; delivered to listeners after commit. */
public record RenewalSubmitted(UUID renewalId, List<CheckRequested> checkRequests) {
}
