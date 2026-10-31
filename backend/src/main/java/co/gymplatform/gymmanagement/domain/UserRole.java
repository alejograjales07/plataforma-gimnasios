package co.gymplatform.gymmanagement.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Asignacion de un rol a una persona (tabla "user_roles", migracion V3).
 * Las asignaciones no se borran: se revocan (Diseno 02).
 */
@Entity
@Table(name = "user_roles")
public class UserRole {

	public static final String MEMBER = "MEMBER";
	public static final String INSTRUCTOR = "INSTRUCTOR";
	public static final String RECEPTIONIST = "RECEPTIONIST";
	public static final String MODERATOR = "MODERATOR";
	public static final String BRANCH_ADMIN = "BRANCH_ADMIN";
	public static final String GYM_ADMIN = "GYM_ADMIN";

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(name = "role_code", nullable = false, length = 30)
	private String roleCode;

	/** Nulo para roles globales (MEMBER, MODERATOR, GYM_ADMIN). */
	@Column(name = "branch_id")
	private UUID branchId;

	/** Nulo cuando lo asigna el propio sistema (registro, instalacion). */
	@Column(name = "granted_by")
	private UUID grantedBy;

	@CreationTimestamp
	@Column(name = "granted_at", nullable = false, updatable = false)
	private Instant grantedAt;

	@Column(name = "revoked_by")
	private UUID revokedBy;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	protected UserRole() {
	}

	public UserRole(UUID userId, String roleCode, UUID branchId, UUID grantedBy) {
		this.userId = userId;
		this.roleCode = roleCode;
		this.branchId = branchId;
		this.grantedBy = grantedBy;
	}

	/** Revoca la asignacion. Se conserva la fila como historial. */
	public void revoke(UUID revokedBy, Instant now) {
		if (!isActive()) {
			throw new IllegalStateException("La asignacion ya estaba revocada");
		}
		this.revokedBy = revokedBy;
		this.revokedAt = now;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getRoleCode() {
		return roleCode;
	}

	public UUID getBranchId() {
		return branchId;
	}

	public UUID getGrantedBy() {
		return grantedBy;
	}

	public Instant getGrantedAt() {
		return grantedAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public boolean isActive() {
		return revokedAt == null;
	}

}
