package co.gymplatform.memberships.domain;

import java.time.Instant;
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
 * Decision de recepcion sobre una cuenta (tabla "member_verifications", V7).
 * Una decision se puede corregir (por ejemplo, un rechazo que luego se
 * aclara), pero nunca se borra; el historial queda en la auditoria.
 */
@Entity
@Table(name = "member_verifications")
public class MemberVerification {

	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 15)
	private VerificationStatus status;

	@Column(name = "external_client_id", length = 60)
	private String externalClientId;

	@Column(name = "reviewed_by", nullable = false)
	private UUID reviewedBy;

	@Column(name = "reviewed_at", nullable = false)
	private Instant reviewedAt;

	@Column(name = "review_branch_id", nullable = false)
	private UUID reviewBranchId;

	@Column(name = "notes", length = 500)
	private String notes;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected MemberVerification() {
	}

	public MemberVerification(UUID userId) {
		this.userId = userId;
	}

	/** Registra (o corrige) la decision. */
	public void decide(VerificationStatus decision, UUID reviewer, UUID branchId, Instant now, String externalId,
			String notes) {
		if (decision == VerificationStatus.PENDING) {
			throw new IllegalArgumentException("Una decision es VERIFIED o REJECTED");
		}
		this.status = decision;
		this.reviewedBy = reviewer;
		this.reviewBranchId = branchId;
		this.reviewedAt = now;
		this.externalClientId = externalId;
		this.notes = notes;
	}

	public UUID getUserId() {
		return userId;
	}

	public VerificationStatus getStatus() {
		return status;
	}

	public String getExternalClientId() {
		return externalClientId;
	}

	public UUID getReviewedBy() {
		return reviewedBy;
	}

	public Instant getReviewedAt() {
		return reviewedAt;
	}

	public UUID getReviewBranchId() {
		return reviewBranchId;
	}

	public String getNotes() {
		return notes;
	}

}
