package co.gymplatform.memberships.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Un periodo concreto que un cliente adquirio de un plan (tabla
 * "memberships", migracion V8). Cada compra o renovacion es una fila nueva.
 *
 * - Guarda una COPIA de las condiciones del plan: cambiar el plan despues no
 *   altera lo que el cliente ya pago.
 * - No se borra: se anula con motivo (y la base de datos lo exige).
 * - Fechas de calendario en la zona del gimnasio; end_date es inclusiva.
 */
@Entity
@Table(name = "memberships")
public class Membership {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "plan_id", nullable = false, updatable = false)
	private UUID planId;

	@Column(name = "sold_at_branch_id", updatable = false)
	private UUID soldAtBranchId;

	@Column(name = "home_branch_id")
	private UUID homeBranchId;

	@Column(name = "plan_name_snapshot", nullable = false, length = 80, updatable = false)
	private String planNameSnapshot;

	@Column(name = "price_cop_snapshot", nullable = false, updatable = false)
	private long priceCopSnapshot;

	/** JSON con las condiciones del plan al momento de la compra. */
	@Column(name = "plan_snapshot", nullable = false, updatable = false, columnDefinition = "jsonb")
	@ColumnTransformer(write = "CAST(? AS jsonb)")
	private String planSnapshot;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "visits_included", updatable = false)
	private Short visitsIncluded;

	@Column(name = "visits_used", nullable = false)
	private short visitsUsed;

	@Enumerated(EnumType.STRING)
	@Column(name = "origin", nullable = false, length = 15, updatable = false)
	private MembershipOrigin origin;

	@Column(name = "payment_reference", length = 100, updatable = false)
	private String paymentReference;

	@Column(name = "registered_by", updatable = false)
	private UUID registeredBy;

	@Column(name = "cancelled_at")
	private Instant cancelledAt;

	@Column(name = "cancelled_by")
	private UUID cancelledBy;

	@Column(name = "cancellation_reason", length = 500)
	private String cancellationReason;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Membership() {
	}

	/** Venta en recepcion. */
	public static Membership soldAtReception(UUID userId, MembershipPlan plan, String planSnapshotJson,
			UUID soldAtBranchId, UUID homeBranchId, LocalDate startDate, int visitsUsed, String paymentReference,
			UUID registeredBy) {
		Membership m = new Membership();
		m.userId = userId;
		m.planId = plan.getId();
		m.planNameSnapshot = plan.getName();
		m.priceCopSnapshot = plan.getPriceCop();
		m.planSnapshot = planSnapshotJson;
		m.soldAtBranchId = soldAtBranchId;
		m.homeBranchId = homeBranchId;
		m.startDate = startDate;
		m.endDate = MembershipCalendar.endDate(startDate, plan.getDurationUnit(), plan.getDurationValue());
		m.visitsIncluded = plan.getVisitsIncluded() == null ? null : plan.getVisitsIncluded().shortValue();
		m.visitsUsed = (short) visitsUsed;
		m.origin = MembershipOrigin.RECEPTION;
		m.paymentReference = paymentReference;
		m.registeredBy = registeredBy;
		return m;
	}

	/**
	 * Compra en linea confirmada por la pasarela (Diseno 10, seccion 4). La
	 * sede de venta es la que eligio el miembro; no hay empleado que registre.
	 */
	public static Membership soldOnline(UUID userId, MembershipPlan plan, String planSnapshotJson, UUID branchId,
			UUID homeBranchId, LocalDate startDate, String gatewayReference) {
		Membership m = soldAtReception(userId, plan, planSnapshotJson, branchId, homeBranchId, startDate, 0,
				gatewayReference, null);
		m.origin = MembershipOrigin.ONLINE_PAYMENT;
		return m;
	}

	public void cancel(UUID by, Instant now, String reason) {
		if (isCancelled()) {
			throw new IllegalStateException("La membresia ya estaba anulada");
		}
		this.cancelledAt = now;
		this.cancelledBy = by;
		this.cancellationReason = reason;
	}

	public boolean isCancelled() {
		return cancelledAt != null;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public UUID getPlanId() {
		return planId;
	}

	public UUID getSoldAtBranchId() {
		return soldAtBranchId;
	}

	public UUID getHomeBranchId() {
		return homeBranchId;
	}

	public String getPlanNameSnapshot() {
		return planNameSnapshot;
	}

	public long getPriceCopSnapshot() {
		return priceCopSnapshot;
	}

	public String getPlanSnapshot() {
		return planSnapshot;
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

	public Integer getVisitsIncluded() {
		return visitsIncluded == null ? null : visitsIncluded.intValue();
	}

	public int getVisitsUsed() {
		return visitsUsed;
	}

	public MembershipOrigin getOrigin() {
		return origin;
	}

	public String getPaymentReference() {
		return paymentReference;
	}

	public Instant getCancelledAt() {
		return cancelledAt;
	}

	public String getCancellationReason() {
		return cancellationReason;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
