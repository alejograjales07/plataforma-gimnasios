package co.gymplatform.gymmanagement.domain;

import java.time.Instant;
import java.time.ZoneId;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * Configuracion del gimnasio de esta instalacion (tabla "gym_settings",
 * migracion V1). Siempre existe como maximo un registro, con id = 1.
 */
@Entity
@Table(name = "gym_settings")
public class GymSettings {

	/** Unico identificador permitido por la restriccion "gym_settings_single_row". */
	public static final short SINGLETON_ID = 1;

	@Id
	@Column(name = "id")
	private Short id;

	@Column(name = "name", nullable = false, length = 120)
	private String name;

	@Column(name = "legal_name", length = 200)
	private String legalName;

	@Column(name = "tax_id", length = 30)
	private String taxId;

	@Column(name = "timezone", nullable = false, length = 50)
	private String timezone;

	/** Columna char(2) en PostgreSQL: se indica para que la validacion de Hibernate coincida. */
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "country_code", nullable = false, length = 2)
	private String countryCode;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "currency", nullable = false, length = 3)
	private String currency;

	@Column(name = "contact_email", length = 254)
	private String contactEmail;

	@Column(name = "contact_phone", length = 30)
	private String contactPhone;

	/** Dias despues del vencimiento en que la membresia sigue activa (V6). Imperial Gym: 0. */
	@Column(name = "grace_days", nullable = false)
	private short graceDays;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	/** Constructor exigido por JPA. No usar en el codigo de la aplicacion. */
	protected GymSettings() {
	}

	public GymSettings(String name, String timezone) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("El nombre del gimnasio es obligatorio");
		}
		this.id = SINGLETON_ID;
		this.name = name.strip();
		this.timezone = ZoneId.of(timezone).getId(); // falla si la zona horaria no existe
		this.countryCode = "CO";
		this.currency = "COP";
	}

	/** Zona horaria del gimnasio, usada para calcular fechas de calendario. */
	public ZoneId zoneId() {
		return ZoneId.of(timezone);
	}

	public int getGraceDays() {
		return graceDays;
	}

	public Short getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getLegalName() {
		return legalName;
	}

	public String getTaxId() {
		return taxId;
	}

	public String getTimezone() {
		return timezone;
	}

	public String getCountryCode() {
		return countryCode;
	}

	public String getCurrency() {
		return currency;
	}

	public String getContactEmail() {
		return contactEmail;
	}

	public String getContactPhone() {
		return contactPhone;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
