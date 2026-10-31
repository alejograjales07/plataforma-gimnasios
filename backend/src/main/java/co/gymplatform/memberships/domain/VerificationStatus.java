package co.gymplatform.memberships.domain;

/**
 * Estado de vinculacion de una cuenta. PENDING no se guarda: una cuenta sin
 * fila en member_verifications esta pendiente (migracion V7).
 */
public enum VerificationStatus {
	PENDING,
	VERIFIED,
	REJECTED
}
