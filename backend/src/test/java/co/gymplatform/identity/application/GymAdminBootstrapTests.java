package co.gymplatform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.identity.application.GymAdminBootstrapService.BootstrapResult;

/** Comando de instalacion del primer GYM_ADMIN (Tarea 6.8). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class GymAdminBootstrapTests {

	@Autowired
	private GymAdminBootstrapService bootstrapService;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID insertUser(String email, String status) {
		return jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES (?, '{argon2}x', ?) RETURNING id
				""", UUID.class, email, status);
	}

	private int activeGymAdmins() {
		Integer count = jdbc.queryForObject(
				"SELECT count(*) FROM user_roles WHERE role_code = 'GYM_ADMIN' AND revoked_at IS NULL", Integer.class);
		return count == null ? 0 : count;
	}

	@Test
	void asignaElPrimerAdministradorYLoAudita() {
		UUID user = insertUser("dueno@ejemplo.com", "ACTIVE");

		assertThat(bootstrapService.grantFirstGymAdmin("DUENO@ejemplo.com")).isEqualTo(BootstrapResult.GRANTED);
		assertThat(activeGymAdmins()).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'GYM_ADMIN_BOOTSTRAPPED' AND entity_id = ?",
				Integer.class, user)).isEqualTo(1);
	}

	@Test
	void noSirveComoPuertaTraseraSiYaExisteUnAdministrador() {
		insertUser("dueno@ejemplo.com", "ACTIVE");
		insertUser("intruso@ejemplo.com", "ACTIVE");
		bootstrapService.grantFirstGymAdmin("dueno@ejemplo.com");

		assertThat(bootstrapService.grantFirstGymAdmin("intruso@ejemplo.com"))
				.isEqualTo(BootstrapResult.ADMIN_ALREADY_EXISTS);
		assertThat(activeGymAdmins()).isEqualTo(1);
	}

	@Test
	void exigeUnaCuentaExistenteYVerificada() {
		insertUser("pendiente@ejemplo.com", "PENDING_VERIFICATION");

		assertThat(bootstrapService.grantFirstGymAdmin("nadie@ejemplo.com")).isEqualTo(BootstrapResult.USER_NOT_FOUND);
		assertThat(bootstrapService.grantFirstGymAdmin("pendiente@ejemplo.com"))
				.isEqualTo(BootstrapResult.USER_NOT_ACTIVE);
		assertThat(activeGymAdmins()).isZero();
	}

}
