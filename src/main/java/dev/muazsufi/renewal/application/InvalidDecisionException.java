package dev.muazsufi.renewal.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The requested outcome is not one a person may choose. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidDecisionException extends RuntimeException {

	public InvalidDecisionException(String message) {
		super(message);
	}

}
