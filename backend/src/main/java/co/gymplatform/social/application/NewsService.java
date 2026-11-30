package co.gymplatform.social.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.pagination.PageCursor;
import co.gymplatform.shared.text.PlainText;
import co.gymplatform.social.domain.NewsSource;

/**
 * Noticias oficiales del gimnasio (Diseno 06, seccion 3).
 *
 * - Siempre generales: las ven TODOS los miembros activos, de cualquier sede.
 * - Se firman con el nombre del gimnasio; internamente queda quien publico.
 * - La sede es solo una etiqueta; un BRANCH_ADMIN solo puede usar la suya.
 * - 20 noticias por dia por cuenta (limita el dano si roban una cuenta).
 * - No se borran: se retiran con motivo. Todo queda auditado.
 *
 * Tambien es el servicio PUBLICO para noticias automaticas (por ejemplo,
 * "clase nueva"): idempotente, nunca duplica una noticia.
 */
@Service
public class NewsService {

	static final int NEWS_PER_DAY = 20;
	static final int MAX_TITLE = 120;
	static final int MAX_BODY = 2000;

	private final JdbcTemplate jdbc;
	private final CommunityGuard communityGuard;
	private final AccessControl accessControl;
	private final AuthorizationQueryService authorizationQueryService;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AccountQueryService accountQueryService;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public NewsService(JdbcTemplate jdbc, CommunityGuard communityGuard, AccessControl accessControl,
			AuthorizationQueryService authorizationQueryService, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, AccountQueryService accountQueryService,
			AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.communityGuard = communityGuard;
		this.accessControl = accessControl;
		this.authorizationQueryService = authorizationQueryService;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.accountQueryService = accountQueryService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	// ------------------------------------------------------------- publicar

	@Transactional
	public NewsItem publish(UUID actorId, String title, String body, UUID branchId) {
		accessControl.requireAnywhere(actorId, Permissions.NEWS_PUBLISH);
		if (branchId != null) {
			// Global (GYM_ADMIN) puede etiquetar cualquier sede; BRANCH_ADMIN solo la suya.
			accessControl.requireInBranch(actorId, Permissions.NEWS_PUBLISH, branchId);
			requireActiveBranch(branchId);
		}
		String cleanTitle = requireText(title, MAX_TITLE, "título");
		String cleanBody = requireText(body, MAX_BODY, "texto");
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startOfDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
		Integer today = jdbc.queryForObject(
				"SELECT count(*) FROM news_posts WHERE published_by = ? AND created_at >= ?", Integer.class, actorId,
				Timestamp.from(startOfDay));
		if (today != null && today >= NEWS_PER_DAY) {
			throw TooManyRequestsException.dailyLimit(
					"Llegaste al límite de " + NEWS_PER_DAY + " noticias por día para esta cuenta.");
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO news_posts (branch_id, title, body, source, published_by, created_at, updated_at)
				VALUES (?, ?, ?, 'MANUAL', ?, ?, ?) RETURNING id""", UUID.class, branchId, cleanTitle, cleanBody,
				actorId, Timestamp.from(now), Timestamp.from(now));
		auditLogService.record(actorId, "NEWS_PUBLISHED", "news_post", id, branchId, null, Map.of("title", cleanTitle));
		return find(actorId, id);
	}

	/** GYM_ADMIN retira cualquiera; el resto, solo las que publico. */
	@Transactional
	public NewsItem withdraw(UUID actorId, UUID newsId, String reason) {
		accessControl.requireAnywhere(actorId, Permissions.NEWS_PUBLISH);
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT published_by, status, branch_id FROM news_posts WHERE id = ? FOR UPDATE", newsId);
		if (rows.isEmpty()) {
			throw newsNotFound();
		}
		Map<String, Object> row = rows.get(0);
		boolean globalPublisher = authorizationQueryService.hasPermission(actorId, Permissions.NEWS_PUBLISH, null);
		if (!globalPublisher && !actorId.equals(row.get("published_by"))) {
			accessControl.requireGlobal(actorId, Permissions.NEWS_PUBLISH);
		}
		if ("WITHDRAWN".equals(row.get("status"))) {
			throw new ConflictException("NEWS_ALREADY_WITHDRAWN", "Ya retirada", "Esa noticia ya estaba retirada.");
		}
		String cleanReason = PlainText.clean(reason);
		if (cleanReason == null) {
			throw new BusinessRuleException("REASON_REQUIRED", "Falta el motivo", "Indica el motivo para retirar la noticia.");
		}
		Instant now = clock.instant();
		jdbc.update("""
				UPDATE news_posts SET status = 'WITHDRAWN', withdrawn_at = ?, withdrawn_by = ?, withdrawal_reason = ?,
				                      updated_at = ?
				WHERE id = ?""", Timestamp.from(now), actorId, cleanReason, Timestamp.from(now), newsId);
		auditLogService.record(actorId, "NEWS_WITHDRAWN", "news_post", newsId, (UUID) row.get("branch_id"), null,
				Map.of("reason", cleanReason));
		return find(actorId, newsId);
	}

	// ------------------------------------------------- noticias automaticas

	/**
	 * Publica una noticia del sistema. Si ya existe una para ese origen, no
	 * hace nada (devuelve false): nunca se duplica.
	 */
	@Transactional
	public boolean publishSystemNews(NewsSource source, UUID sourceRef, UUID branchId, String title, String body) {
		if (source == NewsSource.MANUAL || sourceRef == null) {
			throw new IllegalArgumentException("Una noticia del sistema necesita un origen automatico y su referencia");
		}
		Instant now = clock.instant();
		int inserted = jdbc.update("""
				INSERT INTO news_posts (branch_id, title, body, source, source_ref, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (source, source_ref) DO NOTHING""", branchId,
				requireText(title, MAX_TITLE, "título"), requireText(body, MAX_BODY, "texto"), source.name(), sourceRef,
				Timestamp.from(now), Timestamp.from(now));
		return inserted == 1;
	}

	/** Retira la noticia automatica de ese origen (por ejemplo, clase cancelada). */
	@Transactional
	public boolean withdrawSystemNews(NewsSource source, UUID sourceRef, String reason) {
		Instant now = clock.instant();
		return jdbc.update("""
				UPDATE news_posts SET status = 'WITHDRAWN', withdrawn_at = ?, withdrawal_reason = ?, updated_at = ?
				WHERE source = ? AND source_ref = ? AND status = 'PUBLISHED'""", Timestamp.from(now), reason,
				Timestamp.from(now), source.name(), sourceRef) == 1;
	}

	// ------------------------------------------------------------- consultar

	/** Inicio: noticias publicadas. Miembros activos y personal que publica. */
	@Transactional(readOnly = true)
	public NewsPage list(UUID viewerId, String cursor) {
		requireReader(viewerId);
		PageCursor from = PageCursor.parse(cursor);
		List<Object> args = new ArrayList<>(List.of(viewerId));
		String where = "n.status = 'PUBLISHED'";
		if (from != null) {
			where += " AND (n.created_at, n.id) < (?, ?)";
			args.add(Timestamp.from(from.createdAt()));
			args.add(from.id());
		}
		args.add(PageCursor.PAGE_SIZE + 1);
		List<NewsItem> items = query(where, args.toArray());
		boolean more = items.size() > PageCursor.PAGE_SIZE;
		List<NewsItem> page = more ? items.subList(0, PageCursor.PAGE_SIZE) : items;
		String next = more ? new PageCursor(page.get(page.size() - 1).createdAt(), page.get(page.size() - 1).id())
				.format() : null;
		return new NewsPage(page, next);
	}

	/** Leen (y comentan) noticias: miembros activos y el personal que publica. */
	public void requireReader(UUID viewerId) {
		if (!authorizationQueryService.hasPermissionAnywhere(viewerId, Permissions.NEWS_PUBLISH)) {
			communityGuard.requireMember(viewerId);
		}
	}

	/** 404 si la noticia no existe o fue retirada. */
	public void requirePublished(UUID newsId) {
		Boolean published = jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM news_posts WHERE id = ? AND status = 'PUBLISHED')", Boolean.class, newsId);
		if (!Boolean.TRUE.equals(published)) {
			throw newsNotFound();
		}
	}

	/** Panel: tambien las retiradas, con quien publico. */
	@Transactional(readOnly = true)
	public List<AdminNewsItem> listForAdmin(UUID actorId) {
		accessControl.requireAnywhere(actorId, Permissions.NEWS_PUBLISH);
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT id, title, status, source, published_by, withdrawal_reason, created_at
				FROM news_posts ORDER BY created_at DESC, id DESC LIMIT 100""");
		Map<UUID, String> aliases = accountQueryService.aliasesOf(rows.stream()
				.map(r -> (UUID) r.get("published_by")).filter(id -> id != null).distinct().toList());
		return rows.stream().map(r -> new AdminNewsItem((UUID) r.get("id"), (String) r.get("title"),
				(String) r.get("status"), (String) r.get("source"), aliases.get((UUID) r.get("published_by")),
				(String) r.get("withdrawal_reason"), ((Timestamp) r.get("created_at")).toInstant())).toList();
	}

	private NewsItem find(UUID viewerId, UUID newsId) {
		List<NewsItem> found = query("n.id = ?", new Object[] { viewerId, newsId, 1 });
		if (found.isEmpty()) {
			throw newsNotFound();
		}
		return found.get(0);
	}

	/** args: viewerId (para "me gusta"), parametros del WHERE y el LIMIT. */
	private List<NewsItem> query(String where, Object[] args) {
		String gymName = gymSettingsQueryService.gymName();
		Map<UUID, BranchSummary> branches = new java.util.HashMap<>();
		List<NewsItem> items = jdbc.query("""
				SELECT n.id, n.title, n.body, n.source, n.status, n.branch_id, n.created_at,
				       (SELECT count(*) FROM likes l WHERE l.news_id = n.id) AS likes,
				       (SELECT count(*) FROM comments c WHERE c.news_id = n.id AND c.status = 'VISIBLE') AS comments,
				       EXISTS (SELECT 1 FROM likes l WHERE l.news_id = n.id AND l.user_id = ?) AS liked_by_me
				FROM news_posts n
				WHERE %s
				ORDER BY n.created_at DESC, n.id DESC
				LIMIT ?""".formatted(where), (rs, i) -> new NewsItem(rs.getObject("id", UUID.class),
				rs.getString("title"), rs.getString("body"), gymName, rs.getObject("branch_id", UUID.class), null,
				NewsSource.valueOf(rs.getString("source")), rs.getString("status"),
				rs.getTimestamp("created_at").toInstant(), rs.getLong("likes"), rs.getLong("comments"),
				rs.getBoolean("liked_by_me")), args);
		List<UUID> branchIds = items.stream().map(NewsItem::branchId).filter(id -> id != null).distinct().toList();
		branchQueryService.summariesOf(branchIds).forEach(b -> branches.put(b.id(), b));
		return items.stream().map(item -> item.withBranchName(
				item.branchId() == null || !branches.containsKey(item.branchId()) ? null
						: branches.get(item.branchId()).name()))
				.toList();
	}

	private void requireActiveBranch(UUID branchId) {
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede no válida", "La sede indicada no existe o está inactiva.");
		}
	}

	private static String requireText(String value, int max, String field) {
		String clean = PlainText.clean(value);
		if (clean == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Falta el " + field, "Escribe el " + field + " de la noticia.");
		}
		if (clean.length() > max) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Texto demasiado largo",
					"El " + field + " admite hasta " + max + " caracteres.");
		}
		return clean;
	}

	private static ResourceNotFoundException newsNotFound() {
		return new ResourceNotFoundException("NEWS_NOT_FOUND", "Noticia no encontrada",
				"No existe una noticia con ese identificador.");
	}

	/**
	 * Una noticia en el inicio. publisher = nombre del gimnasio (nunca el
	 * empleado). branchName = etiqueta informativa, puede ser nula.
	 */
	public record NewsItem(UUID id, String title, String body, String publisher, UUID branchId, String branchName,
			NewsSource source, String status, Instant createdAt, long likes, long comments, boolean likedByMe) {

		NewsItem withBranchName(String name) {
			return new NewsItem(id, title, body, publisher, branchId, name, source, status, createdAt, likes, comments,
					likedByMe);
		}

	}

	public record NewsPage(List<NewsItem> items, String nextCursor) {
	}

	/** Vista del panel: incluye estado, motivo de retiro y alias de quien publico. */
	public record AdminNewsItem(UUID id, String title, String status, String source, String publishedByAlias,
			String withdrawalReason, Instant createdAt) {
	}

}
