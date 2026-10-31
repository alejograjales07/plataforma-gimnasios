package co.gymplatform.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Un token de renovacion (tabla "user_sessions", migracion V4).
 * Cada rotacion crea una fila nueva de la misma FAMILIA y revoca la anterior
 * con motivo ROTATED; asi se detecta si alguien reutiliza un token viejo.
 */
@Entity
@Table(name = "user_sessions")
public class UserSession {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "refresh_token_hash", nullable = false, length = 64)
	private String refreshTokenHash;

	@Column(name = "family_id", nullable = false)
	private UUID familyId;

	@Column(name = "device_name", length = 100)
	private String deviceName;

	@Column(name = "user_agent", length = 300)
	private String userAgent;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "last_used_at", nullable = false)
	private Instant lastUsedAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "revoked_reason", length = 30)
	private SessionRevocationReason revokedReason;

	protected UserSession() {
	}

	public UserSession(UUID userId, String refreshTokenHash, UUID familyId, String deviceName, String userAgent,
			Instant now, Instant expiresAt) {
		this.userId = userId;
		this.refreshTokenHash = refreshTokenHash;
		this.familyId = familyId;
		this.deviceName = deviceName;
		this.userAgent = userAgent;
		this.createdAt = now;
		this.lastUsedAt = now;
		this.expiresAt = expiresAt;
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public boolean isExpired(Instant now) {
		return !now.isBefore(expiresAt);
	}

	public void revoke(Instant now, SessionRevocationReason reason) {
		if (revokedAt == null) {
			this.revokedAt = now;
			this.revokedReason = reason;
		}
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public UUID getFamilyId() {
		return familyId;
	}

	public String getDeviceName() {
		return deviceName;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getLastUsedAt() {
		return lastUsedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public SessionRevocationReason getRevokedReason() {
		return revokedReason;
	}

}
