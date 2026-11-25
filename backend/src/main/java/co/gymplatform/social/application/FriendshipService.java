package co.gymplatform.social.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.identity.application.ProfileService.PublicProfile;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.ratelimit.RateLimiter;
import co.gymplatform.social.domain.Relationship;

/**
 * Amistades y bloqueos (Diseno 06, seccion 6). Entre miembros de cualquier sede.
 *
 * - Todo se identifica por ALIAS (publico); los ids internos no salen de la API.
 * - Con un bloqueo de por medio, la otra persona "no existe" (404).
 * - Rechazar, cancelar o eliminar borra el vinculo.
 * - Si ambos se invitan, quedan amigos.
 *
 * Se usa SQL directo (igual que SocialGraph) para que lecturas y escrituras de
 * una misma operacion vean siempre los mismos datos.
 */
@Service
public class FriendshipService {

	static final int REQUESTS_PER_DAY = 20;
	static final int MAX_LIST = 500;

	private final CommunityGuard communityGuard;
	private final ProfileService profileService;
	private final AccountQueryService accountQueryService;
	private final MembershipStatusService membershipStatusService;
	private final SocialGraph socialGraph;
	private final RateLimiter rateLimiter;
	private final JdbcTemplate jdbc;
	private final CommunityNotifier communityNotifier;
	private final Clock clock;

	public FriendshipService(CommunityGuard communityGuard, ProfileService profileService,
			AccountQueryService accountQueryService, MembershipStatusService membershipStatusService,
			SocialGraph socialGraph, RateLimiter rateLimiter, JdbcTemplate jdbc, CommunityNotifier communityNotifier,
			Clock clock) {
		this.communityGuard = communityGuard;
		this.profileService = profileService;
		this.accountQueryService = accountQueryService;
		this.membershipStatusService = membershipStatusService;
		this.socialGraph = socialGraph;
		this.rateLimiter = rateLimiter;
		this.jdbc = jdbc;
		this.communityNotifier = communityNotifier;
		this.clock = clock;
	}

	// ------------------------------------------------------------- solicitudes

	@Transactional
	public RelationshipView sendRequest(UUID me, String alias) {
		communityGuard.requireCanParticipate(me);
		PublicProfile other = resolveVisibleMember(me, alias);
		switch (socialGraph.relationship(me, other.userId())) {
			case FRIENDS -> throw new ConflictException("ALREADY_FRIENDS", "Ya son amigos",
					"Ya eres amigo de " + other.alias() + ".");
			case REQUEST_SENT -> throw new ConflictException("REQUEST_ALREADY_SENT", "Solicitud pendiente",
					"Ya le enviaste una solicitud a " + other.alias() + ".");
			case REQUEST_RECEIVED -> {
				// Ambos quieren ser amigos: se acepta la que ya existia.
				accept(other.userId(), me);
				return new RelationshipView(other.alias(), Relationship.FRIENDS);
			}
			default -> {
				// SELF y NONE: SELF ya se descarto en resolveVisibleMember.
			}
		}
		if (rateLimiter.tryAcquire("friend-request|" + me, REQUESTS_PER_DAY, Duration.ofDays(1)).isPresent()) {
			throw new TooManyRequestsException(
					"Llegaste al límite de " + REQUESTS_PER_DAY + " solicitudes de amistad por día.");
		}
		try {
			jdbc.update("INSERT INTO friendships (requester_id, addressee_id, created_at) VALUES (?, ?, ?)", me,
					other.userId(), Timestamp.from(clock.instant()));
		}
		catch (DuplicateKeyException ex) {
			// La otra persona envio una solicitud en el mismo instante.
			throw new ConflictException("REQUEST_ALREADY_EXISTS", "Solicitud existente",
					"Ya existe una solicitud entre ustedes. Actualiza e inténtalo de nuevo.");
		}
		communityNotifier.friendRequest(me, other.userId());
		return new RelationshipView(other.alias(), Relationship.REQUEST_SENT);
	}

	@Transactional
	public RelationshipView acceptRequest(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		if (!accept(other.userId(), me)) {
			throw requestNotFound();
		}
		return new RelationshipView(other.alias(), Relationship.FRIENDS);
	}

	@Transactional
	public void rejectRequest(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		int deleted = jdbc.update(
				"DELETE FROM friendships WHERE requester_id = ? AND addressee_id = ? AND status = 'PENDING'",
				other.userId(), me);
		if (deleted == 0) {
			throw requestNotFound();
		}
	}

	@Transactional
	public void cancelRequest(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		int deleted = jdbc.update(
				"DELETE FROM friendships WHERE requester_id = ? AND addressee_id = ? AND status = 'PENDING'", me,
				other.userId());
		if (deleted == 0) {
			throw requestNotFound();
		}
	}

	@Transactional(readOnly = true)
	public List<PersonView> receivedRequests(UUID me) {
		communityGuard.requireMember(me);
		return withAliases(jdbc.query("""
				SELECT requester_id AS person, created_at AS since FROM friendships
				WHERE addressee_id = ? AND status = 'PENDING' ORDER BY created_at DESC LIMIT ?""",
				(rs, i) -> new IdAndTime(rs.getObject("person", UUID.class), rs.getTimestamp("since").toInstant()),
				me, MAX_LIST));
	}

	@Transactional(readOnly = true)
	public List<PersonView> sentRequests(UUID me) {
		communityGuard.requireMember(me);
		return withAliases(jdbc.query("""
				SELECT addressee_id AS person, created_at AS since FROM friendships
				WHERE requester_id = ? AND status = 'PENDING' ORDER BY created_at DESC LIMIT ?""",
				(rs, i) -> new IdAndTime(rs.getObject("person", UUID.class), rs.getTimestamp("since").toInstant()),
				me, MAX_LIST));
	}

	// ---------------------------------------------------------------- amigos

	@Transactional(readOnly = true)
	public List<PersonView> friends(UUID me) {
		communityGuard.requireMember(me);
		return withAliases(jdbc.query("""
				SELECT CASE WHEN requester_id = ? THEN addressee_id ELSE requester_id END AS person,
				       responded_at AS since
				FROM friendships
				WHERE status = 'ACCEPTED' AND (requester_id = ? OR addressee_id = ?)
				ORDER BY responded_at DESC LIMIT ?""",
				(rs, i) -> new IdAndTime(rs.getObject("person", UUID.class), rs.getTimestamp("since").toInstant()),
				me, me, me, MAX_LIST));
	}

	@Transactional
	public void removeFriend(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		int deleted = jdbc.update("""
				DELETE FROM friendships WHERE status = 'ACCEPTED'
				  AND ((requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?))""",
				me, other.userId(), other.userId(), me);
		if (deleted == 0) {
			throw new ResourceNotFoundException("NOT_FRIENDS", "No son amigos",
					"No tienes una amistad con " + other.alias() + ".");
		}
	}

	// -------------------------------------------------------------- bloqueos

	/** Bloquear: corta la amistad y las solicitudes. Repetirlo no hace nada. */
	@Transactional
	public void block(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		if (other.userId().equals(me)) {
			throw new BusinessRuleException("SELF_BLOCK", "No aplica", "No puedes bloquearte a ti mismo.");
		}
		jdbc.update("""
				INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)
				ON CONFLICT (blocker_id, blocked_id) DO NOTHING""", me, other.userId(), Timestamp.from(clock.instant()));
		jdbc.update("""
				DELETE FROM friendships
				WHERE (requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?)""",
				me, other.userId(), other.userId(), me);
	}

	/** Desbloquear. Si no estaba bloqueado, no hace nada. */
	@Transactional
	public void unblock(UUID me, String alias) {
		communityGuard.requireMember(me);
		PublicProfile other = resolveExisting(alias);
		jdbc.update("DELETE FROM user_blocks WHERE blocker_id = ? AND blocked_id = ?", me, other.userId());
	}

	@Transactional(readOnly = true)
	public List<PersonView> blocked(UUID me) {
		communityGuard.requireMember(me);
		return withAliases(jdbc.query("""
				SELECT blocked_id AS person, created_at AS since FROM user_blocks
				WHERE blocker_id = ? ORDER BY created_at DESC LIMIT ?""",
				(rs, i) -> new IdAndTime(rs.getObject("person", UUID.class), rs.getTimestamp("since").toInstant()),
				me, MAX_LIST));
	}

	// ---------------------------------------------------------------- ayudas

	/** Acepta la solicitud pendiente y le avisa a quien la envio. */
	private boolean accept(UUID requester, UUID addressee) {
		boolean accepted = jdbc.update("""
				UPDATE friendships SET status = 'ACCEPTED', responded_at = ?
				WHERE requester_id = ? AND addressee_id = ? AND status = 'PENDING'""",
				Timestamp.from(clock.instant()), requester, addressee) == 1;
		if (accepted) {
			communityNotifier.friendAccepted(requester, addressee);
		}
		return accepted;
	}

	/**
	 * Alguien a quien puedo enviar una solicitud: existe, esta vinculado, no
	 * soy yo y no hay bloqueo. Si no, 404 (no se revela por que).
	 */
	private PublicProfile resolveVisibleMember(UUID me, String alias) {
		PublicProfile other = resolveExisting(alias);
		if (other.userId().equals(me)) {
			throw new BusinessRuleException("SELF_FRIENDSHIP", "No aplica", "No puedes enviarte una solicitud a ti mismo.");
		}
		if (!membershipStatusService.isVerified(other.userId()) || socialGraph.isBlockedEitherWay(me, other.userId())) {
			throw memberNotFound();
		}
		return other;
	}

	private PublicProfile resolveExisting(String alias) {
		return profileService.findByAlias(alias).orElseThrow(FriendshipService::memberNotFound);
	}

	private List<PersonView> withAliases(List<IdAndTime> rows) {
		Map<UUID, String> aliases = accountQueryService.aliasesOf(rows.stream().map(IdAndTime::id).toList());
		return rows.stream().filter(r -> aliases.containsKey(r.id()))
				.map(r -> new PersonView(aliases.get(r.id()), r.since())).toList();
	}

	private static ResourceNotFoundException memberNotFound() {
		return new ResourceNotFoundException("MEMBER_NOT_FOUND", "Miembro no encontrado",
				"No encontramos a ningún miembro con ese alias.");
	}

	private static ResourceNotFoundException requestNotFound() {
		return new ResourceNotFoundException("REQUEST_NOT_FOUND", "Solicitud no encontrada",
				"No hay una solicitud pendiente con esa persona.");
	}

	private record IdAndTime(UUID id, Instant since) {
	}

	/** Una persona en mis listas: solo su alias y desde cuando. */
	public record PersonView(String alias, Instant since) {
	}

	public record RelationshipView(String alias, Relationship relationship) {
	}

}
