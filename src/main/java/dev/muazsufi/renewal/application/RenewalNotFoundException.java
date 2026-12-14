package dev.muazsufi.renewal.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class RenewalNotFoundException extends RuntimeException {

	public RenewalNotFoundException(UUID id) {
		super("Renewal " + id + " not found");
	}

}
