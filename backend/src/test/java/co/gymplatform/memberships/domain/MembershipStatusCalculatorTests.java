package co.gymplatform.memberships.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.gymplatform.memberships.domain.MembershipStatusCalculator.Evaluation;

/** Estado efectivo con fechas fijas (prueba unitaria, sin Spring ni base de datos). */
class MembershipStatusCalculatorTests {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final UUID CLIENTE = UUID.randomUUID();
	private static final UUID SEDE = UUID.randomUUID();

	private static final MembershipPlan MENSUAL = new MembershipPlan("MENSUAL", PlanType.TIME_BASED,
			new PlanTerms("Mensual", null, DurationUnit.MONTHS, 1, null, BranchAccess.HOME_BRANCH, Set.of(), false,
					90000, 1));

	private static final MembershipPlan TICKETERA = new MembershipPlan("TICKETERA", PlanType.VISIT_PACK,
			new PlanTerms("Ticketera", null, DurationUnit.DAYS, 30, 15, BranchAccess.ALL_BRANCHES, Set.of(), false,
					70000, 2));

	private static Membership sold(MembershipPlan plan, String start, int visitsUsed) {
		return Membership.soldAtReception(CLIENTE, plan, "{}", SEDE, SEDE, LocalDate.parse(start), visitsUsed, null,
				UUID.randomUUID());
	}

	private static Evaluation at(String today, int graceDays, Membership... memberships) {
		return MembershipStatusCalculator.evaluate(true, List.of(memberships), LocalDate.parse(today), graceDays);
	}

	@Test
	void sinVincularSiempreEstaPendienteAunqueTengaMembresias() {
		Evaluation e = MembershipStatusCalculator.evaluate(false, List.of(sold(MENSUAL, "2026-10-31", 0)),
				LocalDate.parse("2026-11-01"), 0);
		assertThat(e.status()).isEqualTo(EffectiveStatus.PENDING_VERIFICATION);
		assertThat(e.current()).isNull();
	}

	@Test
	void vinculadoSinMembresiasNoTieneNinguna() {
		assertThat(at("2026-11-01", 0).status()).isEqualTo(EffectiveStatus.NONE);
	}

	@Test
	void laMensualidadDel31DeOctubreDaAccesoHastaEl30DeNoviembreInclusive() {
		Membership m = sold(MENSUAL, "2026-10-31", 0);

		assertThat(at("2026-10-30", 0, m).status()).isEqualTo(EffectiveStatus.SCHEDULED);
		assertThat(at("2026-10-31", 0, m).status()).isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(at("2026-11-30", 0, m).status()).isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(at("2026-12-01", 0, m).status()).isEqualTo(EffectiveStatus.EXPIRED);
	}

	@Test
	void losDiasDeGraciaExtiendenElAccesoSoloEsosDias() {
		Membership m = sold(MENSUAL, "2026-10-31", 0);

		assertThat(at("2026-12-02", 2, m).status()).isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(at("2026-12-03", 2, m).status()).isEqualTo(EffectiveStatus.EXPIRED);
	}

	@Test
	void conRenovacionAnticipadaMuestraLaActualLaSiguienteYHastaCuandoEstaPagado() {
		Membership noviembre = sold(MENSUAL, "2026-10-31", 0);
		Membership diciembre = sold(MENSUAL, "2026-12-01", 0);

		Evaluation e = at("2026-11-15", 0, diciembre, noviembre);
		assertThat(e.current()).isSameAs(noviembre);
		assertThat(e.next()).isSameAs(diciembre);
		assertThat(e.paidThrough()).isEqualTo(LocalDate.parse("2026-12-31"));

		assertThat(at("2026-12-01", 0, noviembre, diciembre).current()).isSameAs(diciembre);
	}

	@Test
	void unaMembresiaAnuladaNoCuenta() {
		Membership anulada = sold(MENSUAL, "2026-10-31", 0);
		anulada.cancel(UUID.randomUUID(), Instant.now(), "Registrada por error");

		assertThat(at("2026-11-10", 0, anulada).status()).isEqualTo(EffectiveStatus.NONE);
	}

	@Test
	void unaTicketeraSinEntradasDejaDeEstarVigenteAunqueNoHayaVencido() {
		assertThat(at("2026-11-10", 0, sold(TICKETERA, "2026-10-31", 14)).status())
				.isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(at("2026-11-10", 0, sold(TICKETERA, "2026-10-31", 15)).status())
				.isEqualTo(EffectiveStatus.EXPIRED);
		// 30 dias contando el de compra: vigente el 29-nov, vencida el 30-nov.
		assertThat(at("2026-11-29", 0, sold(TICKETERA, "2026-10-31", 0)).status())
				.isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(at("2026-11-30", 0, sold(TICKETERA, "2026-10-31", 0)).status())
				.isEqualTo(EffectiveStatus.EXPIRED);
	}

	@Test
	void elAccesoTerminaALaMedianocheDeBogotaNoALaDeOtraZona() {
		Membership m = sold(MENSUAL, "2026-10-31", 0);
		// 30-nov 23:59:59 en Bogota = 1-dic 04:59:59 UTC.
		Clock antesDeMedianoche = Clock.fixed(Instant.parse("2026-12-01T04:59:59Z"), ZoneOffset.UTC);
		Clock medianoche = Clock.fixed(Instant.parse("2026-12-01T05:00:00Z"), ZoneOffset.UTC);

		LocalDate hoyAntes = LocalDate.now(antesDeMedianoche.withZone(BOGOTA));
		LocalDate hoyDespues = LocalDate.now(medianoche.withZone(BOGOTA));

		assertThat(MembershipStatusCalculator.evaluate(true, List.of(m), hoyAntes, 0).status())
				.isEqualTo(EffectiveStatus.ACTIVE);
		assertThat(MembershipStatusCalculator.evaluate(true, List.of(m), hoyDespues, 0).status())
				.isEqualTo(EffectiveStatus.EXPIRED);
	}

}
