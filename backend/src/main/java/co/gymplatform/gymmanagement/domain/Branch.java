package co.gymplatform.gymmanagement.domain;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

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
 * Sede del gimnasio (tabla "branches", migracion V1).
 *
 * La entidad protege sus propias reglas: no se puede crear una sede sin
 * nombre o con un slug invalido, y el estado solo cambia mediante metodos
 * con significado de negocio (activate / deactivate), no con setters libres.
 */
@Entity
@Table(name = "branches")
public class Branch {

	/** Mismo formato que la restriccion CHECK "branches_slug_format". */
	private static final Pattern SLUG_FORMAT = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "name", nullable = false, length = 120)
	private String name;

	@Column(name = "slug", nullable = false, length = 60)
	private String slug;

	@Column(name = "address", length = 200)
	private String address;

	@Column(name = "city", length = 80)
	private String city;

	@Column(name = "phone", length = 30)
	private String phone;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private BranchStatus status;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	/** Constructor exigido por JPA. No usar en el codigo de la aplicacion. */
	protected Branch() {
	}

	public Branch(String name, String slug, String address, String city, String phone) {
		this.name = requireText(name, "name");
		this.slug = requireValidSlug(slug);
		this.address = blankToNull(address);
		this.city = blankToNull(city);
		this.phone = blankToNull(phone);
		this.status = BranchStatus.ACTIVE;
	}

	public void activate() {
		this.status = BranchStatus.ACTIVE;
	}

	public void deactivate() {
		this.status = BranchStatus.INACTIVE;
	}

	public boolean isActive() {
		return status == BranchStatus.ACTIVE;
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getSlug() {
		return slug;
	}

	public String getAddress() {
		return address;
	}

	public String getCity() {
		return city;
	}

	public String getPhone() {
		return phone;
	}

	public BranchStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	private static String requireText(String value, String field) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("El campo '" + field + "' es obligatorio");
		}
		return value.strip();
	}

	private static String requireValidSlug(String slug) {
		String value = requireText(slug, "slug");
		if (!SLUG_FORMAT.matcher(value).matches()) {
			throw new IllegalArgumentException(
					"El slug solo admite minúsculas, números y guiones simples (ej.: sede-centro)");
		}
		return value;
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
