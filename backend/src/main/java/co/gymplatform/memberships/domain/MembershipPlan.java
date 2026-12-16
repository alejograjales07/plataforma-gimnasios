package co.gymplatform.memberships.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Producto que vende el gimnasio (tabla "membership_plans", migracion V6).
 *
 * Los planes no se borran: se desactivan. Cambiar un plan no altera las
 * membresias ya vendidas, porque cada una guarda su propia copia (snapshot).
 * Las reglas de forma (duracion, entradas, sedes) las valida el servicio
 * antes de llegar aqui, y la base de datos las vuelve a exigir.
 */
@Entity
@Table(name = "membership_plans")
public class MembershipPlan {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "code", nullable = false, length = 40, updatable = false)
	private String code;

	@Column(name = "name", nullable = false, length = 80)
	private String name;

	@Column(name = "description", length = 1000)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "plan_type", nullable = false, length = 15, updatable = false)
	private PlanType planType;

	@Enumerated(EnumType.STRING)
	@Column(name = "duration_unit", nullable = false, length = 10)
	private DurationUnit durationUnit;

	@Column(name = "duration_value", nullable = false)
	private short durationValue;

	@Column(name = "visits_included")
	private Short visitsIncluded;

	@Enumerated(EnumType.STRING)
	@Column(name = "branch_access", nullable = false, length = 20)
	private BranchAccess branchAccess;

	/** Solo se usa con SELECTED_BRANCHES. */
	@ElementCollection
	@CollectionTable(name = "membership_plan_branches", joinColumns = @JoinColumn(name = "plan_id"))
	@Column(name = "branch_id", nullable = false)
	private Set<UUID> branchIds = new HashSet<>();

	@Column(name = "includes_group_classes", nullable = false)
	private boolean includesGroupClasses;

	@Column(name = "price_cop", nullable = false)
	private long priceCop;

	@Column(name = "is_active", nullable = false)
	private boolean active;

	/** Se puede comprar en linea (V20, Diseno 10). Apagado por defecto. */
	@Column(name = "sold_online", nullable = false)
	private boolean soldOnline;

	@Column(name = "sort_order", nullable = false)
	private short sortOrder;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected MembershipPlan() {
	}

	public MembershipPlan(String code, PlanType planType, PlanTerms terms) {
		this.code = code;
		this.planType = planType;
		this.active = true;
		apply(terms);
	}

	/** Reemplaza las condiciones editables. */
	public void update(PlanTerms terms) {
		apply(terms);
	}

	public void activate() {
		this.active = true;
	}

	public void deactivate() {
		this.active = false;
	}

	public void changeOnlineSale(boolean enabled) {
		this.soldOnline = enabled;
	}

	public boolean isSoldOnline() {
		return soldOnline;
	}

	/**
	 * Condiciones del plan como datos simples. Sirve para la auditoria
	 * (antes/despues) y para la copia que guarda cada membresia vendida.
	 */
	public Map<String, Object> describe() {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("code", code);
		data.put("name", name);
		data.put("planType", planType.name());
		data.put("durationUnit", durationUnit.name());
		data.put("durationValue", (int) durationValue);
		data.put("visitsIncluded", getVisitsIncluded());
		data.put("branchAccess", branchAccess.name());
		data.put("branchIds", new TreeSet<>(branchIds));
		data.put("includesGroupClasses", includesGroupClasses);
		data.put("priceCop", priceCop);
		data.put("sortOrder", (int) sortOrder);
		return data;
	}

	private void apply(PlanTerms terms) {
		this.name = terms.name().strip();
		this.description = terms.description() == null || terms.description().isBlank() ? null
				: terms.description().strip();
		this.durationUnit = terms.durationUnit();
		this.durationValue = (short) terms.durationValue();
		this.visitsIncluded = terms.visitsIncluded() == null ? null : terms.visitsIncluded().shortValue();
		this.branchAccess = terms.branchAccess();
		// Se modifica la misma coleccion (no se reemplaza) para que Hibernate
		// solo inserte o borre las sedes que cambiaron.
		this.branchIds.retainAll(terms.branchIds());
		this.branchIds.addAll(terms.branchIds());
		this.includesGroupClasses = terms.includesGroupClasses();
		this.priceCop = terms.priceCop();
		this.sortOrder = (short) terms.sortOrder();
	}

	public UUID getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public PlanType getPlanType() {
		return planType;
	}

	public DurationUnit getDurationUnit() {
		return durationUnit;
	}

	public int getDurationValue() {
		return durationValue;
	}

	public Integer getVisitsIncluded() {
		return visitsIncluded == null ? null : visitsIncluded.intValue();
	}

	public BranchAccess getBranchAccess() {
		return branchAccess;
	}

	public Set<UUID> getBranchIds() {
		return Set.copyOf(branchIds);
	}

	public boolean isIncludesGroupClasses() {
		return includesGroupClasses;
	}

	public long getPriceCop() {
		return priceCop;
	}

	public boolean isActive() {
		return active;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
