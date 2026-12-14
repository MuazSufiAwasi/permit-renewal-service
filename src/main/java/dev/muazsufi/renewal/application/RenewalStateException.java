package dev.muazsufi.renewal.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The renewal exists but is not in a state that allows the requested change. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RenewalStateException extends RuntimeException {

	public RenewalStateException(String message) {
		super(message);
	}

}
