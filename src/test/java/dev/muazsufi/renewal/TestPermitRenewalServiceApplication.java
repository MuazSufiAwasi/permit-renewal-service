package dev.muazsufi.renewal;

import org.springframework.boot.SpringApplication;

public class TestPermitRenewalServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(PermitRenewalServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
