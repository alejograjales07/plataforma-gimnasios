package co.gymplatform.identity.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Datos personales (tabla "user_private_data", migracion V2). Separados de la
 * cuenta para restringir su acceso. Nunca se exponen en perfiles publicos.
 */
@Entity
@Table(name = "user_private_data")
public class UserPrivateData {

	/** Mismo identificador que la cuenta (relacion 1:1). */
	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "first_names", nullable = false, length = 100)
	private String firstNames;

	@Column(name = "last_names", nullable = false, length = 100)
	private String lastNames;

	@Enumerated(EnumType.STRING)
	@Column(name = "document_type", nullable = false, length = 10)
	private DocumentType documentType;

	@Column(name = "document_number", nullable = false, length = 30)
	private String documentNumber;

	@Column(name = "birth_date", nullable = false)
	private LocalDate birthDate;

	/** Formato E.164, por ejemplo +573001234567. */
	@Column(name = "phone", length = 16)
	private String phone;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected UserPrivateData() {
	}

	public UserPrivateData(UUID userId, String firstNames, String lastNames, DocumentType documentType,
			String documentNumber, LocalDate birthDate, String phone) {
		this.userId = userId;
		this.firstNames = firstNames;
		this.lastNames = lastNames;
		this.documentType = documentType;
		this.documentNumber = documentNumber;
		this.birthDate = birthDate;
		this.phone = phone;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getFirstNames() {
		return firstNames;
	}

	public String getLastNames() {
		return lastNames;
	}

	public DocumentType getDocumentType() {
		return documentType;
	}

	public String getDocumentNumber() {
		return documentNumber;
	}

	public LocalDate getBirthDate() {
		return birthDate;
	}

	public String getPhone() {
		return phone;
	}

}
