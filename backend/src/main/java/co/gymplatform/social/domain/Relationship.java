package co.gymplatform.social.domain;

/** Relacion de quien mira con la persona del perfil. */
public enum Relationship {
	SELF,
	FRIENDS,
	/** Yo le envie una solicitud y esta pendiente. */
	REQUEST_SENT,
	/** Me envio una solicitud y esta pendiente. */
	REQUEST_RECEIVED,
	NONE
}
