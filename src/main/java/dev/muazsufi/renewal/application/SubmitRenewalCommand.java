package dev.muazsufi.renewal.application;

public record SubmitRenewalCommand(String permitNo, String holderId, String permitClass, short requestedYears) {
}
