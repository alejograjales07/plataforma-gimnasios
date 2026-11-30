package co.gymplatform.gymmanagement.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.shared.error.ApiException;

/**
 * Dos administradores generales se revocan el uno al otro AL MISMO TIEMPO.
 * Sin el bloqueo de filas, ambos verian "hay 2 administradores" y el
 * gimnasio quedaria sin ninguno. Con el bloqueo, exactamente uno lo logra.
 *
 * Sin @Transactional: cada hilo necesita su propia transaccion confirmada.
 * Por eso la prueba limpia sus datos al terminar.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class StaffRoleConcurrencyTests {

	@Autowired
	private StaffRoleService staffRoleService;

	@Autowired
	private JdbcTemplate jdbc;

	@AfterEach
	void limpiar() {
		jdbc.update("DELETE FROM audit_logs");
		jdbc.update("DELETE FROM user_roles");
		// Avisos y preferencias de estas personas (sus entregas se borran en cascada).
		jdbc.update("""
				DELETE FROM notifications WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia%@ejemplo.com')""");
		jdbc.update("""
				DELETE FROM notification_preferences WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia%@ejemplo.com')""");
		jdbc.update("DELETE FROM users WHERE email LIKE 'concurrencia%@ejemplo.com'");
	}

	@Test
	void dosAdministradoresQueSeRevocanALaVezNoDejanElGimnasioSinAdministrador() throws Exception {
		UUID adminA = insertActiveUser("concurrencia.a@ejemplo.com");
		UUID adminB = insertActiveUser("concurrencia.b@ejemplo.com");
		UUID rolA = grantGymAdmin(adminA);
		UUID rolB = grantGymAdmin(adminB);

		CyclicBarrier salida = new CyclicBarrier(2);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<Boolean> aRevocaB = pool.submit(revokeTask(salida, adminA, rolB));
			Future<Boolean> bRevocaA = pool.submit(revokeTask(salida, adminB, rolA));
			List<Boolean> resultados = new ArrayList<>(List.of(aRevocaB.get(30, TimeUnit.SECONDS),
					bRevocaA.get(30, TimeUnit.SECONDS)));

			assertThat(resultados).containsExactlyInAnyOrder(true, false);
		}
		finally {
			pool.shutdownNow();
		}
		Integer vigentes = jdbc.queryForObject(
				"SELECT count(*) FROM user_roles WHERE role_code = 'GYM_ADMIN' AND revoked_at IS NULL", Integer.class);
		assertThat(vigentes).isEqualTo(1);
	}

	/** true si la revocacion se hizo; false si el servicio la rechazo. */
	private Callable<Boolean> revokeTask(CyclicBarrier salida, UUID actor, UUID asignacion) {
		return () -> {
			salida.await(10, TimeUnit.SECONDS);
			try {
				staffRoleService.revoke(actor, asignacion);
				return true;
			}
			catch (ApiException ex) {
				// LAST_GYM_ADMIN (si chocaron) o FORBIDDEN (si el otro termino antes).
				return false;
			}
		};
	}

	private UUID insertActiveUser(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private UUID grantGymAdmin(UUID userId) {
		return jdbc.queryForObject(
				"INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN') RETURNING id", UUID.class, userId);
	}

}
