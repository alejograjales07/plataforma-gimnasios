package co.gymplatform.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Registro de que una persona acepto una version de la politica de
 * tratamiento de datos (tabla "data_policy_acceptances", migracion V2).
 */
@Entity
@Table(name = "data_policy_acceptances")
public class DataPolicyAcceptance {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(name = "policy_version", nullable = false, length = 20)
	private String policyVersion;

	@Column(name = "accepted_at", nullable = false)
	private Instant acceptedAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected DataPolicyAcceptance() {
	}

	public DataPolicyAcceptance(UUID userId, String policyVersion, Instant acceptedAt) {
		this.userId = userId;
		this.policyVersion = policyVersion;
		this.acceptedAt = acceptedAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getPolicyVersion() {
		return policyVersion;
	}

	public Instant getAcceptedAt() {
		return acceptedAt;
	}

}
