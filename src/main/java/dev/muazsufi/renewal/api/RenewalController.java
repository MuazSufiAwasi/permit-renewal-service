package dev.muazsufi.renewal.api;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import dev.muazsufi.renewal.application.RenewalService;
import dev.muazsufi.renewal.application.RenewalView;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/renewals")
public class RenewalController {

	private final RenewalService service;

	public RenewalController(RenewalService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<RenewalView> submit(@Valid @RequestBody SubmitRenewalRequest request) {
		RenewalView view = service.submit(request.toCommand());
		URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(view.id())
				.toUri();
		return ResponseEntity.created(location).body(view);
	}

	@GetMapping("/{id}")
	public RenewalView get(@PathVariable UUID id) {
		return service.get(id);
	}

	/** Closes a renewal that is in MANUAL_REVIEW. 409 if it is in any other state. */
	@PostMapping("/{id}/decision")
	public RenewalView decide(@PathVariable UUID id, @Valid @RequestBody ManualDecisionRequest request) {
		return service.decideManually(id, request.toCommand());
	}

}
