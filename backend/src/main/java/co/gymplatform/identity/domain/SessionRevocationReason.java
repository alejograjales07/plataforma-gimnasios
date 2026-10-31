package co.gymplatform.identity.domain;

/** Motivo de cierre de una sesion. Coincide con "us_revoked_reason_valid". */
public enum SessionRevocationReason {
	LOGOUT,
	LOGOUT_ALL,
	PASSWORD_CHANGED,
	TOKEN_REUSE,
	ACCOUNT_DISABLED,
	/** El token de renovacion se cambio por uno nuevo (rotacion normal). */
	ROTATED
}
