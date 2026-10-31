package co.gymplatform.identity.domain;

/** Estado de la cuenta (no de la membresia). Coincide con "users_status_valid". */
public enum UserStatus {
	PENDING_VERIFICATION,
	ACTIVE,
	LOCKED,
	DISABLED,
	ANONYMIZED
}
