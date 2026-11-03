package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.classes.application.InstructorAuthorizationService.InstructorProfileText;
import co.gymplatform.classes.application.InstructorRatingService.RatingSummary;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.text.PlainText;

/**
 * El lado del instructor y de los miembros (Diseno 07, seccion 3):
 * - Cualquier cuenta activa solicita ser instructor EXTERNO en una o varias
 *   sedes (no necesita membresia). Cada sede decide por separado.
 * - El instructor ve sus solicitudes (con el motivo si lo rechazaron) y edita
 *   su perfil profesional.
 * - Directorio: los miembros ven los instructores APROBADOS de una sede. Se
 *   identifican por su alias publico; nunca se expone el id interno.
 */
@Service
public class InstructorProfileService {

	static final int MAX_DISPLAY_NAME = 80;
	static final int MAX_SPECIALTIES = 300;
	static final int MAX_BIO = 1000;
	static final int MAX_BRANCHES_PER_REQUEST = 10;
	/** Solicitudes de sede por dia y cuenta (frena el abuso del formulario). */
	static final int REQUESTS_PER_DAY = 10;

	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AccountQueryService accountQueryService;
	private final ClassViewerGuard viewerGuard;
	private final InstructorRatingService ratingService;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public InstructorProfileService(JdbcTemplate jdbc, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, AccountQueryService accountQueryService,
			ClassViewerGuard viewerGuard, InstructorRatingService ratingService, AuditLogService auditLogService,
			Clock clock) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.accountQueryService = accountQueryService;
		this.viewerGuard = viewerGuard;
		this.ratingService = ratingService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	// -------------------------------------------------------------- solicitar

	@Transactional
	public MyInstructor apply(UUID userId, Set<UUID> branchIds, InstructorProfileText rawText) {
		if (branchIds == null || branchIds.isEmpty() || branchIds.size() > MAX_BRANCHES_PER_REQUEST) {
			throw new BusinessRuleException("BRANCHES_INVALID", "Sedes no válidas",
					"Elige entre 1 y " + MAX_BRANCHES_PER_REQUEST + " sedes.");
		}
		InstructorProfileText text = text(rawText);
		if (text.displayName() == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Falta el nombre profesional",
					"Escribe el nombre con el que te verán los miembros.");
		}
		List<BranchSummary> branches = branchQueryService.summariesOf(branchIds);
		if (branches.size() != branchIds.size() || branches.stream().anyMatch(b -> !b.active())) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede no válida",
					"Alguna de las sedes no existe o está inactiva.");
		}
		// Las solicitudes de una misma cuenta se procesan de una en una.
		jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) AS l",
				Integer.class, "instructor_applications:" + userId);
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startOfDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
		Integer today = jdbc.queryForObject(
				"SELECT count(*) FROM instructor_authorizations WHERE instructor_user_id = ? AND requested_at >= ?",
				Integer.class, userId, Timestamp.from(startOfDay));
		if (today != null && today + branchIds.size() > REQUESTS_PER_DAY) {
			throw TooManyRequestsException.dailyLimit(
					"Llegaste al límite de " + REQUESTS_PER_DAY + " solicitudes de sede por día.");
		}
		// Se revisa ANTES de insertar: violar el indice unico abortaria la transaccion.
		Integer open = named.queryForObject("""
				SELECT count(*) FROM instructor_authorizations
				WHERE instructor_user_id = :user AND branch_id IN (:branches) AND status IN ('PENDING', 'APPROVED')""",
				Map.of("user", userId, "branches", branchIds), Integer.class);
		if (open != null && open > 0) {
			throw new ConflictException("INSTRUCTOR_REQUEST_EXISTS", "Solicitud existente",
					"Ya tienes una solicitud pendiente o una aprobación vigente en alguna de esas sedes.");
		}

		// Si ya es instructor interno, conserva ese tipo; si no, queda EXTERNO.
		jdbc.update("""
				INSERT INTO instructor_profiles (user_id, instructor_type, display_name, specialties, professional_bio,
				                                 created_at, updated_at)
				VALUES (?, 'EXTERNAL', ?, ?, ?, ?, ?)
				ON CONFLICT (user_id) DO UPDATE SET display_name = EXCLUDED.display_name,
				    specialties = EXCLUDED.specialties, professional_bio = EXCLUDED.professional_bio,
				    updated_at = EXCLUDED.updated_at""", userId, text.displayName(), text.specialties(), text.bio(),
				Timestamp.from(now), Timestamp.from(now));
		for (UUID branchId : new LinkedHashSet<>(branchIds)) {
			UUID id = jdbc.queryForObject("""
					INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, requested_at,
					                                       created_at, updated_at)
					VALUES (?, ?, 'PENDING', ?, ?, ?) RETURNING id""", UUID.class, userId, branchId, Timestamp.from(now),
					Timestamp.from(now), Timestamp.from(now));
			auditLogService.record(userId, "INSTRUCTOR_APPLIED", "instructor_authorization", id, branchId, null, null);
		}
		return mine(userId);
	}

	// ---------------------------------------------------------------- propio

	/** Mi perfil de instructor y el estado de cada sede (404 si nunca lo he sido). */
	@Transactional(readOnly = true)
	public MyInstructor mine(UUID userId) {
		List<Map<String, Object>> profile = jdbc.queryForList("""
				SELECT instructor_type, display_name, specialties, professional_bio FROM instructor_profiles
				WHERE user_id = ?""", userId);
		if (profile.isEmpty()) {
			throw profileNotFound();
		}
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT DISTINCT ON (branch_id) branch_id, status, reason, requested_at, decided_at
				FROM instructor_authorizations WHERE instructor_user_id = ?
				ORDER BY branch_id, requested_at DESC, id DESC""", userId);
		Map<UUID, String> branchNames = branchQueryService
				.summariesOf(rows.stream().map(r -> (UUID) r.get("branch_id")).toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		List<MyBranchStatus> branches = new ArrayList<>(rows.stream().map(r -> new MyBranchStatus(
				(UUID) r.get("branch_id"), branchNames.get((UUID) r.get("branch_id")), (String) r.get("status"),
				(String) r.get("reason"), ((Timestamp) r.get("requested_at")).toInstant(),
				r.get("decided_at") == null ? null : ((Timestamp) r.get("decided_at")).toInstant())).toList());
		branches.sort((a, b) -> String.valueOf(a.branchName()).compareToIgnoreCase(String.valueOf(b.branchName())));
		Map<String, Object> p = profile.get(0);
		return new MyInstructor((String) p.get("instructor_type"), (String) p.get("display_name"),
				(String) p.get("specialties"), (String) p.get("professional_bio"), branches,
				ratingService.summaryOf(userId));
	}

	@Transactional
	public MyInstructor updateProfile(UUID userId, InstructorProfileText rawText) {
		InstructorProfileText text = text(rawText);
		if (text.displayName() == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Falta el nombre profesional",
					"Escribe el nombre con el que te verán los miembros.");
		}
		int updated = jdbc.update("""
				UPDATE instructor_profiles SET display_name = ?, specialties = ?, professional_bio = ?, updated_at = ?
				WHERE user_id = ?""", text.displayName(), text.specialties(), text.bio(),
				Timestamp.from(clock.instant()), userId);
		if (updated == 0) {
			throw profileNotFound();
		}
		return mine(userId);
	}

	// ------------------------------------------------------------ directorio

	/** Instructores aprobados en una sede, por nombre. Miembros activos y personal de clases. */
	@Transactional(readOnly = true)
	public List<DirectoryEntry> directory(UUID viewerId, UUID branchId) {
		viewerGuard.requireViewer(viewerId);
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new ResourceNotFoundException("BRANCH_NOT_FOUND", "Sede no encontrada",
					"No existe una sede activa con ese identificador.");
		}
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT p.user_id, p.instructor_type, p.display_name, p.specialties, p.professional_bio
				FROM instructor_profiles p
				WHERE EXISTS (SELECT 1 FROM instructor_authorizations a
				              WHERE a.instructor_user_id = p.user_id AND a.branch_id = ? AND a.status = 'APPROVED')""",
				branchId);
		List<UUID> ids = rows.stream().map(r -> (UUID) r.get("user_id")).toList();
		Map<UUID, String> aliases = accountQueryService.aliasesOf(ids);
		Map<UUID, List<String>> branchesOf = approvedBranchNames(ids);
		Map<UUID, RatingSummary> ratings = ratingService.summariesOf(ids);
		return rows.stream().map(r -> {
			UUID id = (UUID) r.get("user_id");
			String type = (String) r.get("instructor_type");
			String alias = aliases.get(id);
			String display = r.get("display_name") == null ? alias : (String) r.get("display_name");
			return new DirectoryEntry(alias, display, type,
					"EXTERNAL".equals(type) ? "Instructor externo" : "Instructor del gimnasio",
					(String) r.get("specialties"), (String) r.get("professional_bio"), branchesOf.getOrDefault(id, List.of()),
					ratings.get(id));
		}).filter(e -> e.alias() != null)
				.sorted((a, b) -> a.displayName().compareToIgnoreCase(b.displayName())).toList();
	}

	/** Valida y limpia los textos del perfil (todos opcionales aqui). */
	public static InstructorProfileText text(InstructorProfileText raw) {
		if (raw == null) {
			return new InstructorProfileText(null, null, null);
		}
		return new InstructorProfileText(limit(raw.displayName(), MAX_DISPLAY_NAME, "nombre profesional"),
				limit(raw.specialties(), MAX_SPECIALTIES, "especialidades"),
				limit(raw.bio(), MAX_BIO, "biografía"));
	}

	private Map<UUID, List<String>> approvedBranchNames(List<UUID> instructorIds) {
		if (instructorIds.isEmpty()) {
			return Map.of();
		}
		List<Map<String, Object>> rows = named.queryForList("""
				SELECT instructor_user_id, branch_id FROM instructor_authorizations
				WHERE instructor_user_id IN (:ids) AND status = 'APPROVED'""", Map.of("ids", instructorIds));
		Map<UUID, String> names = branchQueryService
				.summariesOf(rows.stream().map(r -> (UUID) r.get("branch_id")).distinct().toList()).stream()
				.filter(BranchSummary::active).collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		return rows.stream().filter(r -> names.containsKey((UUID) r.get("branch_id")))
				.collect(Collectors.groupingBy(r -> (UUID) r.get("instructor_user_id"),
						Collectors.mapping(r -> names.get((UUID) r.get("branch_id")),
								Collectors.collectingAndThen(Collectors.toList(),
										list -> list.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList()))));
	}

	private static String limit(String value, int max, String field) {
		String clean = PlainText.clean(value);
		if (clean != null && clean.length() > max) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Texto demasiado largo",
					"El campo " + field + " admite hasta " + max + " caracteres.");
		}
		return clean;
	}

	private static ResourceNotFoundException profileNotFound() {
		return new ResourceNotFoundException("INSTRUCTOR_PROFILE_NOT_FOUND", "Sin perfil de instructor",
				"Aún no tienes un perfil de instructor. Puedes solicitarlo desde la sección Clases.");
	}

	/** reason: motivo si la sede te rechazo o revoco. */
	public record MyBranchStatus(UUID branchId, String branchName, String status, String reason, Instant requestedAt,
			Instant decidedAt) {
	}

	/** rating: mi promedio (nulo hasta tener al menos 3 calificaciones). Nunca el detalle por clase. */
	public record MyInstructor(String instructorType, String displayName, String specialties, String bio,
			List<MyBranchStatus> branches, RatingSummary rating) {
	}

	/**
	 * Lo que ve un miembro. alias = identificador publico (para ver sus franjas).
	 * rating: promedio de mancuernas, nulo hasta tener al menos 3 calificaciones.
	 */
	public record DirectoryEntry(String alias, String displayName, String instructorType, String typeLabel,
			String specialties, String bio, List<String> branches, RatingSummary rating) {
	}

}
