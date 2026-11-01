package co.gymplatform.social.domain;

/** Origen de una noticia (columna news_posts.source). */
public enum NewsSource {
	/** La publico una persona del gimnasio. */
	MANUAL,
	/** La genero el sistema al abrirse una clase nueva (etapa de clases). */
	CLASS_OPENED
}
