package co.gymplatform.memberships.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;

/**
 * Reglas que la BASE DE DATOS garantiza para planes, vinculacion y
 * membresias (migraciones V6-V8), aunque el codigo Java fallara.
 *
 * Se usa SQL directo a proposito: se prueba el esquema, no las entidades.
 * Cada prueba termina con una sola sentencia que debe fallar, porque en
 * PostgreSQL un error anula el resto de la transaccion.
 * @Transactional deshace todo al terminar cada prueba.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MembershipSchemaTests {

	private static final LocalDate OCT_31 = LocalDate.of(2026, 10, 31);
	private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
	private static final LocalDate DIC_01 = LocalDate.of(2026, 12, 1);
	private static final LocalDate DIC_31 = LocalDate.of(2026, 12, 31);

	@Autowired
	private JdbcTemplate jdbc;

	private UUID cliente;
	private UUID recepcionista;
	private UUID sede;
	private UUID planMensual;

	@BeforeEach
	void datosFicticios() {
		cliente = insertUser("cliente.esquema@ejemplo.com");
		recepcionista = insertUser("recepcion.esquema@ejemplo.com");
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug) VALUES ('Sede Esquema', 'sede-esquema') RETURNING id", UUID.class);
		planMensual = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_ESQUEMA', 'Mensual Esquema', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000)
				RETURNING id""", UUID.class);
	}

	// ---------------------------------------------------------------- planes

	@Test
	void unaTicketeraSinNumeroDeEntradasSeRechaza() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('TICKETERA_MALA', 'Ticketera Mala', 'VISIT_PACK', 'DAYS', 30, 'ALL_BRANCHES', 70000)"""))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("mp_visits_consistent");
	}

	@Test
	void unPlanPorTiempoNoPuedeTenerEntradas() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, visits_included,
				                              branch_access, price_cop)
				VALUES ('MENSUAL_MALO', 'Mensual Malo', 'TIME_BASED', 'MONTHS', 1, 15, 'HOME_BRANCH', 90000)"""))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("mp_visits_consistent");
	}

	@Test
	void unaTicketeraDe15EntradasEn30DiasEsValida() {
		int filas = jdbc.update("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, visits_included,
				                              branch_access, price_cop)
				VALUES ('TICKETERA_15', 'Ticketera Demo', 'VISIT_PACK', 'DAYS', 30, 15, 'ALL_BRANCHES', 70000)""");

		assertThat(filas).isEqualTo(1);
	}

	// ------------------------------------------------------------ membresias

	@Test
	void unaRenovacionQueEmpiezaAlDiaSiguienteSePermite() {
		insertMembership(cliente, OCT_31, NOV_30);
		insertMembership(cliente, DIC_01, DIC_31);

		Integer total = jdbc.queryForObject("SELECT count(*) FROM memberships WHERE user_id = ?", Integer.class, cliente);
		assertThat(total).isEqualTo(2);
	}

	@Test
	void dosMembresiasConFechasQueSeCruzanSeRechazan() {
		insertMembership(cliente, OCT_31, NOV_30);

		// Comparten el 30 de noviembre.
		assertThatThrownBy(() -> insertMembership(cliente, NOV_30, DIC_31))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("m_no_overlap");
	}

	@Test
	void unaMembresiaAnuladaNoBloqueaSusFechas() {
		UUID anulada = insertMembership(cliente, DIC_01, DIC_31);
		jdbc.update("""
				UPDATE memberships SET cancelled_at = now(), cancelled_by = ?, cancellation_reason = 'Registrada por error'
				WHERE id = ?""", recepcionista, anulada);

		insertMembership(cliente, DIC_01, DIC_31);

		Integer vigentes = jdbc.queryForObject(
				"SELECT count(*) FROM memberships WHERE user_id = ? AND cancelled_at IS NULL", Integer.class, cliente);
		assertThat(vigentes).isEqualTo(1);
	}

	@Test
	void anularSinMotivoSeRechaza() {
		UUID membresia = insertMembership(cliente, OCT_31, NOV_30);

		assertThatThrownBy(() -> jdbc.update(
				"UPDATE memberships SET cancelled_at = now(), cancelled_by = ? WHERE id = ?", recepcionista, membresia))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("m_cancellation_consistent");
	}

	@Test
	void unaVentaEnRecepcionSinSedeSeRechaza() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, plan_name_snapshot, price_cop_snapshot, plan_snapshot,
				                         start_date, end_date, origin, registered_by)
				VALUES (?, ?, 'Mensual', 90000, '{}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				cliente, planMensual, OCT_31, NOV_30, recepcionista))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("m_reception_traceable");
	}

	@Test
	void nuncaSeUsanMasEntradasDeLasIncluidas() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by,
				                         visits_included, visits_used)
				VALUES (?, ?, ?, 'Ticketera', 70000, '{}'::jsonb, ?, ?, 'RECEPTION', ?, 15, 16)""",
				cliente, planMensual, sede, OCT_31, NOV_30, recepcionista))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("m_visits_consistent");
	}

	// ----------------------------------------------------------- vinculacion

	@Test
	void unRechazoDeVinculacionExigeMotivo() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'REJECTED', ?, now(), ?)""", cliente, recepcionista, sede))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("mv_rejection_has_notes");
	}

	@Test
	void nadiePuedeVincularSuPropiaCuenta() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", recepcionista, recepcionista, sede))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("mv_not_self_reviewed");
	}

	// --------------------------------------------------------- configuracion

	@Test
	void losDiasDeGraciaSonCeroPorDefectoYNoSuperan30() {
		jdbc.update("INSERT INTO gym_settings (name) VALUES ('Gimnasio Demo') ON CONFLICT (id) DO NOTHING");
		jdbc.update("UPDATE gym_settings SET grace_days = DEFAULT");

		assertThat(jdbc.queryForObject("SELECT grace_days FROM gym_settings", Integer.class)).isZero();
		assertThatThrownBy(() -> jdbc.update("UPDATE gym_settings SET grace_days = 31"))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("gym_settings_grace_days_range");
	}

	// ---------------------------------------------------------------- ayudas

	private UUID insertUser(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private UUID insertMembership(UUID userId, LocalDate start, LocalDate end) {
		return jdbc.queryForObject("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{}'::jsonb, ?, ?, 'RECEPTION', ?)
				RETURNING id""", UUID.class, userId, planMensual, sede, start, end, recepcionista);
	}

}
