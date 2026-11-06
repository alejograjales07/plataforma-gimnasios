package co.gymplatform.gymmanagement.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.shared.error.BusinessRuleException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consulta de la auditoria (Diseno 08, seccion 6). Solo audit.read GLOBAL
 * (administrador general).
 *
 * - Filtros: fechas (dias del gimnasio, por defecto los ultimos 7; maximo
 *   92), accion, tipo de entidad, sede y alias exacto de quien actuo.
 * - Paginada (maximo 100 por pagina), de la mas reciente a la mas antigua.
 * - Consultar NO genera una nueva entrada (evita ruido); los datos antes y
 *   despues nunca contienen datos privados por diseno.
 */
@Service
public class AuditQueryService {

	static final int DEFAULT_DAYS = 7;
	static final int MAX_DAYS = 92;
	static final int MAX_PAGE_SIZE = 100;
	static final String SYSTEM = "Sistema";

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final BranchQueryService branchQueryService;
	private final ProfileService profileService;
	private final AccountQueryService accountQueryService;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	public AuditQueryService(JdbcTemplate jdbc, AccessControl accessControl,
			GymSettingsQueryService gymSettingsQueryService, BranchQueryService branchQueryService,
			ProfileService profileService, AccountQueryService accountQueryService, JsonMapper jsonMapper,
			Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.branchQueryService = branchQueryService;
		this.profileService = profileService;
		this.accountQueryService = accountQueryService;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public AuditPage search(UUID actorId, AuditFilter filter) {
		accessControl.requireGlobal(actorId, Permissions.AUDIT_READ);
		ZoneId zone = gymSettingsQueryService.gymZone();
		LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
		LocalDate to = filter.to() == null ? today : filter.to();
		LocalDate from = filter.from() == null ? to.minusDays(DEFAULT_DAYS - 1L) : filter.from();
		if (from.isAfter(to)) {
			throw new BusinessRuleException("RANGE_INVALID", "Fechas no válidas",
					"La fecha inicial no puede ser posterior a la final.");
		}
		if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
			throw new BusinessRuleException("RANGE_TOO_LARGE", "Rango demasiado amplio",
					"Consulta como máximo " + MAX_DAYS + " días a la vez.");
		}
		int page = filter.page() == null ? 0 : filter.page();
		int size = filter.size() == null ? 20 : filter.size();
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new BusinessRuleException("PAGE_INVALID", "Página no válida",
					"La página empieza en 0 y el tamaño va de 1 a " + MAX_PAGE_SIZE + ".");
		}

		StringBuilder where = new StringBuilder("created_at >= ? AND created_at < ?");
		List<Object> args = new ArrayList<>(List.of(Timestamp.from(from.atStartOfDay(zone).toInstant()),
				Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant())));
		if (filter.action() != null && !filter.action().isBlank()) {
			where.append(" AND action = ?");
			args.add(filter.action().strip());
		}
		if (filter.entityType() != null && !filter.entityType().isBlank()) {
			where.append(" AND entity_type = ?");
			args.add(filter.entityType().strip());
		}
		if (filter.branchId() != null) {
			where.append(" AND branch_id = ?");
			args.add(filter.branchId());
		}
		if (filter.actor() != null && !filter.actor().isBlank()) {
			Optional<UUID> actor = profileService.findByAlias(filter.actor()).map(p -> p.userId());
			if (actor.isEmpty()) {
				// Alias que no existe: no hay resultados (no se revela nada mas).
				return new AuditPage(List.of(), page, size, 0, 0, from, to);
			}
			where.append(" AND actor_user_id = ?");
			args.add(actor.get());
		}

		Long total = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE " + where, Long.class, args.toArray());
		List<Object> pageArgs = new ArrayList<>(args);
		pageArgs.add(size);
		pageArgs.add((long) page * size);
		List<Row> rows = jdbc.query("""
				SELECT id, created_at, actor_user_id, action, entity_type, entity_id, branch_id,
				       before_data::text AS before_data, after_data::text AS after_data
				FROM audit_logs WHERE %s
				ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?""".formatted(where), (rs, i) -> new Row(
				rs.getObject("id", UUID.class), rs.getTimestamp("created_at").toInstant(),
				rs.getObject("actor_user_id", UUID.class), rs.getString("action"), rs.getString("entity_type"),
				rs.getObject("entity_id", UUID.class), rs.getObject("branch_id", UUID.class),
				rs.getString("before_data"), rs.getString("after_data")), pageArgs.toArray());

		Map<UUID, String> aliases = accountQueryService
				.aliasesOf(rows.stream().map(Row::actorId).filter(id -> id != null).distinct().toList());
		Map<UUID, String> branches = branchQueryService
				.summariesOf(rows.stream().map(Row::branchId).filter(id -> id != null).distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		List<AuditEntry> items = rows.stream().map(r -> new AuditEntry(r.id(), r.createdAt(),
				r.actorId() == null ? SYSTEM : aliases.get(r.actorId()), r.action(), r.entityType(), r.entityId(),
				r.branchId(), r.branchId() == null ? null : branches.get(r.branchId()), json(r.before()),
				json(r.after()))).toList();
		long totalItems = total == null ? 0 : total;
		return new AuditPage(items, page, size, totalItems, (int) ((totalItems + size - 1) / size), from, to);
	}

	private JsonNode json(String value) {
		return value == null ? null : jsonMapper.readTree(value);
	}

	private record Row(UUID id, Instant createdAt, UUID actorId, String action, String entityType, UUID entityId,
			UUID branchId, String before, String after) {
	}

	/** Todos opcionales. from/to: dias del gimnasio (incluidos). actor: alias exacto. */
	public record AuditFilter(LocalDate from, LocalDate to, String action, String entityType, UUID branchId,
			String actor, Integer page, Integer size) {
	}

	/**
	 * Una entrada. actorAlias = "Sistema" si la hizo el sistema (por ejemplo,
	 * contenido ocultado por reportes). before/after: datos tal como se guardaron.
	 */
	public record AuditEntry(UUID id, Instant createdAt, String actorAlias, String action, String entityType,
			UUID entityId, UUID branchId, String branchName, JsonNode before, JsonNode after) {
	}

	/** from/to: el rango que realmente se consulto (util cuando se usan los valores por defecto). */
	public record AuditPage(List<AuditEntry> items, int page, int size, long totalItems, int totalPages,
			LocalDate from, LocalDate to) {
	}

}
