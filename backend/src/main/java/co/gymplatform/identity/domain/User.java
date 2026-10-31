package co.gymplatform.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Cuenta de usuario (tabla "users", migracion V2). Solo datos para autenticar:
 * los datos personales estan en UserPrivateData.
 */
@Entity
@Table(name = "users")
public class User {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	/** Siempre en minusculas. */
	@Column(name = "email", nullable = false, length = 254)
	private String email;

	/** Hash Argon2id con prefijo de algoritmo. NUNCA la contrasena. */
	@Column(name = "password_hash", nullable = false, length = 255)
	private String passwordHash;

	@Column(name = "email_verified_at")
	private Instant emailVerifiedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private UserStatus status;

	@Column(name = "failed_login_attempts", nullable = false)
	private int failedLoginAttempts;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "last_login_at")
	private Instant lastLoginAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected User() {
	}

	/** Cuenta nueva: queda pendiente hasta verificar el correo. */
	public User(String normalizedEmail, String passwordHash) {
		this.email = normalizedEmail;
		this.passwordHash = passwordHash;
		this.status = UserStatus.PENDING_VERIFICATION;
		this.failedLoginAttempts = 0;
	}

	/** Confirma el correo: la cuenta pendiente pasa a activa. */
	public void markEmailVerified(Instant now) {
		if (status == UserStatus.PENDING_VERIFICATION) {
			this.status = UserStatus.ACTIVE;
			this.emailVerifiedAt = now;
		}
	}

	public boolean isPendingVerification() {
		return status == UserStatus.PENDING_VERIFICATION;
	}

	/** Bloqueo TEMPORAL por intentos fallidos (no confundir con el estado LOCKED). */
	public boolean isTemporarilyLocked(Instant now) {
		return lockedUntil != null && now.isBefore(lockedUntil);
	}

	/** Cuenta un fallo; al llegar al maximo, bloquea temporalmente y reinicia el contador. */
	public void registerFailedLogin(Instant now, int maxFailedAttempts, java.time.Duration lockDuration) {
		failedLoginAttempts++;
		if (failedLoginAttempts >= maxFailedAttempts) {
			lockedUntil = now.plus(lockDuration);
			failedLoginAttempts = 0;
		}
	}

	public void registerSuccessfulLogin(Instant now) {
		failedLoginAttempts = 0;
		lockedUntil = null;
		lastLoginAt = now;
	}

	/** Nueva contrasena: ademas se levanta cualquier bloqueo temporal. */
	public void changePassword(String newPasswordHash) {
		this.passwordHash = newPasswordHash;
		this.failedLoginAttempts = 0;
		this.lockedUntil = null;
	}

	/** Permite actualizar el hash si los parametros de seguridad cambiaron (Diseno 04). */
	public void replacePasswordHash(String newPasswordHash) {
		this.passwordHash = newPasswordHash;
	}

	public UUID getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Instant getEmailVerifiedAt() {
		return emailVerifiedAt;
	}

	public UserStatus getStatus() {
		return status;
	}

	public int getFailedLoginAttempts() {
		return failedLoginAttempts;
	}

	public Instant getLockedUntil() {
		return lockedUntil;
	}

	public Instant getLastLoginAt() {
		return lastLoginAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
