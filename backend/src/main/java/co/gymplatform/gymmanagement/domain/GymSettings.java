package co.gymplatform.gymmanagement.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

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

	/** Dias despues del vencimiento en que la membresia sigue activa (V6). Por defecto 0. */
	@Column(name = "grace_days", nullable = false)
	private short graceDays;

	// ---- Reglas editables (V15, Diseno 08) ----

	@Column(name = "class_booking_window_days", nullable = false)
	private short classBookingWindowDays = (short) GymRules.DEFAULTS.classBookingWindowDays();

	@Column(name = "class_cancel_before_hours", nullable = false)
	private short classCancelBeforeHours = (short) GymRules.DEFAULTS.classCancelBeforeHours();

	@Column(name = "max_active_reservations", nullable = false)
	private short maxActiveReservations = (short) GymRules.DEFAULTS.maxActiveReservations();

	@Column(name = "class_sessions_ahead_weeks", nullable = false)
	private short classSessionsAheadWeeks = (short) GymRules.DEFAULTS.classSessionsAheadWeeks();

	@Column(name = "personal_cancel_before_hours", nullable = false)
	private short personalCancelBeforeHours = (short) GymRules.DEFAULTS.personalCancelBeforeHours();

	@Column(name = "instructor_slots_ahead_days", nullable = false)
	private short instructorSlotsAheadDays = (short) GymRules.DEFAULTS.instructorSlotsAheadDays();

	@Column(name = "rating_window_days", nullable = false)
	private short ratingWindowDays = (short) GymRules.DEFAULTS.ratingWindowDays();

	@Column(name = "expiring_soon_days", nullable = false)
	private short expiringSoonDays = (short) GymRules.DEFAULTS.expiringSoonDays();

	// ---- Recordatorios y conservacion de avisos (V17, Diseno 09) ----

	@Column(name = "membership_reminder_first_days", nullable = false)
	private short membershipReminderFirstDays = (short) GymRules.DEFAULTS.membershipReminderFirstDays();

	@Column(name = "membership_reminder_second_days", nullable = false)
	private short membershipReminderSecondDays = (short) GymRules.DEFAULTS.membershipReminderSecondDays();

	@Column(name = "class_reminder_hours", nullable = false)
	private short classReminderHours = (short) GymRules.DEFAULTS.classReminderHours();

	@Column(name = "notification_retention_days", nullable = false)
	private short notificationRetentionDays = (short) GymRules.DEFAULTS.notificationRetentionDays();

	// ---- Acceso a la comunidad (V18, Diseno 10) ----

	@Column(name = "community_requires_active_membership", nullable = false)
	private boolean communityRequiresActiveMembership = GymRules.DEFAULTS.communityRequiresActiveMembership();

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

	/**
	 * Cambia los datos editables desde el panel. Los rangos los validan el
	 * servicio y, ademas, las restricciones de la base de datos (V6, V15 y V17).
	 */
	public void update(String newName, String newLegalName, String newTaxId, String newTimezone,
			String newContactEmail, String newContactPhone, int newGraceDays, GymRules rules) {
		if (newName == null || newName.isBlank()) {
			throw new IllegalArgumentException("El nombre del gimnasio es obligatorio");
		}
		this.name = newName.strip();
		this.legalName = newLegalName;
		this.taxId = newTaxId;
		this.timezone = ZoneId.of(newTimezone).getId();
		this.contactEmail = newContactEmail;
		this.contactPhone = newContactPhone;
		this.graceDays = (short) newGraceDays;
		this.classBookingWindowDays = (short) rules.classBookingWindowDays();
		this.classCancelBeforeHours = (short) rules.classCancelBeforeHours();
		this.maxActiveReservations = (short) rules.maxActiveReservations();
		this.classSessionsAheadWeeks = (short) rules.classSessionsAheadWeeks();
		this.personalCancelBeforeHours = (short) rules.personalCancelBeforeHours();
		this.instructorSlotsAheadDays = (short) rules.instructorSlotsAheadDays();
		this.ratingWindowDays = (short) rules.ratingWindowDays();
		this.expiringSoonDays = (short) rules.expiringSoonDays();
		this.membershipReminderFirstDays = (short) rules.membershipReminderFirstDays();
		this.membershipReminderSecondDays = (short) rules.membershipReminderSecondDays();
		this.classReminderHours = (short) rules.classReminderHours();
		this.notificationRetentionDays = (short) rules.notificationRetentionDays();
		this.communityRequiresActiveMembership = rules.communityRequiresActiveMembership();
	}

	public GymRules rules() {
		return new GymRules(classBookingWindowDays, classCancelBeforeHours, maxActiveReservations,
				classSessionsAheadWeeks, personalCancelBeforeHours, instructorSlotsAheadDays, ratingWindowDays,
				expiringSoonDays, membershipReminderFirstDays, membershipReminderSecondDays, classReminderHours,
				notificationRetentionDays, communityRequiresActiveMembership);
	}

	/** Para la auditoria (antes / despues). Son datos del negocio, no de personas. */
	public Map<String, Object> describe() {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("name", name);
		data.put("legalName", legalName);
		data.put("taxId", taxId);
		data.put("timezone", timezone);
		data.put("contactEmail", contactEmail);
		data.put("contactPhone", contactPhone);
		data.put("graceDays", (int) graceDays);
		data.put("rules", rules());
		return data;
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
