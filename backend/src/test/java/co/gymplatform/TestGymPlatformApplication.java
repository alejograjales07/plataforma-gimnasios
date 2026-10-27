package co.gymplatform;

import org.springframework.boot.SpringApplication;

public class TestGymPlatformApplication {

	public static void main(String[] args) {
		SpringApplication.from(GymPlatformApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
