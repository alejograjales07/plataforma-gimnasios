package co.gymplatform.social.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * Reglas que la BASE DE DATOS garantiza para la comunidad (migraciones
 * V9-V12). SQL directo a proposito: se prueba el esquema, no el codigo Java.
 * Cada prueba termina con una sola sentencia que debe fallar.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class CommunitySchemaTests {

	@Autowired
	private JdbcTemplate jdbc;

	private UUID ana;
	private UUID beto;
	private UUID gerente;
	private UUID noticia;
	private UUID publicacion;

	@BeforeEach
	void datosFicticios() {
		ana = insertUser("ana.esquema@ejemplo.com");
		beto = insertUser("beto.esquema@ejemplo.com");
		gerente = insertUser("gerente.esquema@ejemplo.com");
		noticia = jdbc.queryForObject(
				"INSERT INTO news_posts (title, body, published_by) VALUES ('Horario festivo', 'Abrimos de 8 a 4', ?) RETURNING id",
				UUID.class, gerente);
		publicacion = jdbc.queryForObject(
				"INSERT INTO posts (author_id, body) VALUES (?, 'Primer entreno') RETURNING id", UUID.class, ana);
	}

	private UUID insertUser(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private void expectViolation(String constraint, String sql, Object... args) {
		assertThatThrownBy(() -> jdbc.update(sql, args))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining(constraint);
	}

	// ---------------------------------------------------------------- noticias

	@Test
	void unaNoticiaManualSiempreDiceQuienLaPublico() {
		expectViolation("news_manual_has_publisher", "INSERT INTO news_posts (title, body) VALUES ('Hola', 'Texto')");
	}

	@Test
	void unaClaseNuncaGeneraDosNoticias() {
		UUID clase = UUID.randomUUID();
		jdbc.update("INSERT INTO news_posts (title, body, source, source_ref) VALUES ('Nueva clase', 'Rumba', 'CLASS_OPENED', ?)",
				clase);

		expectViolation("news_source_uq",
				"INSERT INTO news_posts (title, body, source, source_ref) VALUES ('Repetida', 'x', 'CLASS_OPENED', ?)", clase);
	}

	@Test
	void retirarUnaNoticiaExigeMotivo() {
		expectViolation("news_withdrawal_consistent",
				"UPDATE news_posts SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", noticia);
	}

	// ------------------------------------------ publicaciones, comentarios, me gusta

	@Test
	void unComentarioPerteneceAUnaPublicacionOAUnaNoticiaNoAAmbas() {
		expectViolation("comments_one_target",
				"INSERT INTO comments (post_id, news_id, author_id, body) VALUES (?, ?, ?, 'x')", publicacion, noticia, beto);
	}

	@Test
	void soloUnMeGustaPorPersonaYContenido() {
		jdbc.update("INSERT INTO likes (user_id, post_id) VALUES (?, ?)", beto, publicacion);
		jdbc.update("INSERT INTO likes (user_id, news_id) VALUES (?, ?)", beto, noticia);

		expectViolation("likes_post_user_uq", "INSERT INTO likes (user_id, post_id) VALUES (?, ?)", beto, publicacion);
	}

	@Test
	void ocultarExigeMotivoYBorrarExigeFecha() {
		jdbc.update("UPDATE posts SET status = 'DELETED_BY_AUTHOR', deleted_at = now() WHERE id = ?", publicacion);
		assertThat(jdbc.queryForObject("SELECT status FROM posts WHERE id = ?", String.class, publicacion))
				.isEqualTo("DELETED_BY_AUTHOR");

		expectViolation("posts_hidden_consistent",
				"UPDATE posts SET status = 'HIDDEN_BY_MODERATION', hidden_at = now() WHERE id = ?", publicacion);
	}

	// ------------------------------------------------------ amistades y bloqueos

	@Test
	void unaParejaSoloTieneUnVinculoSinImportarQuienLoInicio() {
		jdbc.update("INSERT INTO friendships (requester_id, addressee_id) VALUES (?, ?)", ana, beto);

		expectViolation("friendships_pair_uq", "INSERT INTO friendships (requester_id, addressee_id) VALUES (?, ?)", beto,
				ana);
	}

	@Test
	void aceptarUnaAmistadRegistraCuando() {
		jdbc.update("INSERT INTO friendships (requester_id, addressee_id) VALUES (?, ?)", ana, beto);

		expectViolation("friendships_response_consistent",
				"UPDATE friendships SET status = 'ACCEPTED' WHERE requester_id = ?", ana);
	}

	@Test
	void nadieEsAmigoNiSeBloqueaASiMismo() {
		expectViolation("friendships_not_self", "INSERT INTO friendships (requester_id, addressee_id) VALUES (?, ?)", ana,
				ana);
	}

	@Test
	void nadieSeBloqueaASiMismo() {
		expectViolation("user_blocks_not_self", "INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", ana, ana);
	}

	// ------------------------------------------------------------- moderacion

	@Test
	void unaPersonaNoReportaDosVecesLoMismoMientrasSigaAbierto() {
		jdbc.update("INSERT INTO content_reports (reporter_id, post_id, reason) VALUES (?, ?, 'SPAM')", beto, publicacion);

		expectViolation("reports_open_post_uq",
				"INSERT INTO content_reports (reporter_id, post_id, reason) VALUES (?, ?, 'OTHER')", beto, publicacion);
	}

	@Test
	void unReporteTieneUnSoloDestino() {
		expectViolation("reports_one_target",
				"INSERT INTO content_reports (reporter_id, post_id, reported_user_id, reason) VALUES (?, ?, ?, 'SPAM')",
				gerente, publicacion, ana);
	}

	@Test
	void unaRestriccionNoPuedeTerminarAntesDeEmpezar() {
		expectViolation("restrictions_until_after_creation", """
				INSERT INTO user_restrictions (user_id, restricted_until, reason, created_by)
				VALUES (?, now() - interval '1 day', 'Spam', ?)""", ana, gerente);
	}

}
