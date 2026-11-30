package co.gymplatform.memberships.application;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.GymRules;
import co.gymplatform.memberships.application.MembershipNotices.Reminder;
import co.gymplatform.notifications.application.Notifier;

/**
 * Recordatorios de vencimiento (Diseno 09, seccion 6).
 *
 * Con las reglas por defecto (3 y 1 dias antes), "dias" = dias que faltan
 * para el ultimo dia cubierto:
 * - Primer aviso: faltan entre 2 y 3 dias.
 * - Segundo aviso: faltan entre 0 y 1 dias.
 * - Membresia terminada: termino en los ultimos 3 dias.
 * Los rangos permiten ponerse al dia si el servidor estuvo apagado el dia
 * exacto; la clave unica de cada aviso evita repetirlo.
 *
 * Solo la ULTIMA membresia de cada persona (sin renovacion pagada, misma
 * regla que la lista "por vencer" de recepcion), no anulada, de mas de 7
 * dias (un pase de un dia no recibe recordatorios) y, si es ticketera, con
 * entradas disponibles.
 */
@Service
public class MembershipReminderService {

	/** No se crean recordatorios antes de esta hora del gimnasio. */
	static final LocalTime START = LocalTime.of(8, 0);

	/** Las membresias de esta duracion o menos no reciben recordatorios. */
	static final int MAX_DAYS_WITHOUT_REMINDERS = 7;

	/** Dias hacia atras en que aun se avisa una membresia ya terminada. */
	static final int EXPIRED_CATCH_UP_DAYS = 3;

	/** Tope por tipo de aviso en cada ejecucion; el resto sale en la siguiente. */
	static final int MAX_PER_RUN = 500;

	private static final String CANDIDATES = """
			SELECT m.id, m.user_id, m.plan_name_snapshot, m.end_date
			FROM memberships m JOIN users u ON u.id = m.user_id
			WHERE m.cancelled_at IS NULL AND u.status = 'ACTIVE'
			  AND m.end_date BETWEEN ? AND ?
			  AND m.end_date - m.start_date + 1 > ?
			  AND (m.visits_included IS NULL OR m.visits_used < m.visits_included)
			  AND NOT EXISTS (SELECT 1 FROM memberships n
			                  WHERE n.user_id = m.user_id AND n.cancelled_at IS NULL AND n.start_date > m.end_date)
			  AND NOT EXISTS (SELECT 1 FROM notifications x WHERE x.dedup_key = ? || m.id::text || ?)
			ORDER BY m.end_date, m.id
			LIMIT ?""";

	private final JdbcTemplate jdbc;
	private final Notifier notifier;
	private final GymSettingsQueryService gymSettings;
	private final Clock clock;

	public MembershipReminderService(JdbcTemplate jdbc, Notifier notifier, GymSettingsQueryService gymSettings,
			Clock clock) {
		this.jdbc = jdbc;
		this.notifier = notifier;
		this.gymSettings = gymSettings;
		this.clock = clock;
	}

	/** Lo llama la tarea programada: antes de las 8:00 (hora del gimnasio) no hace nada. */
	@Transactional
	public int runIfDue() {
		ZonedDateTime now = clock.instant().atZone(gymSettings.gymZone());
		return isWithinHours(now.toLocalTime()) ? remind(now.toLocalDate()) : 0;
	}

	static boolean isWithinHours(LocalTime localTime) {
		return !localTime.isBefore(START);
	}

	/** @return cuantos avisos nuevos se crearon. */
	@Transactional
	public int remind(LocalDate today) {
		GymRules rules = gymSettings.rules();
		int first = rules.membershipReminderFirstDays();
		int second = rules.membershipReminderSecondDays();
		int created = upcoming(today, second + 1, first, "FIRST");
		if (second > 0) {
			created += upcoming(today, 0, second, "SECOND");
		}
		int graceDays = gymSettings.graceDays();
		for (Reminder reminder : candidates(today.minusDays(EXPIRED_CATCH_UP_DAYS), today.minusDays(1),
				"MEMBERSHIP_EXPIRED:", "")) {
			created += notifier.notify(MembershipNotices.expired(reminder, today, graceDays)) ? 1 : 0;
		}
		return created;
	}

	private int upcoming(LocalDate today, int minDays, int maxDays, String stage) {
		int created = 0;
		for (Reminder reminder : candidates(today.plusDays(minDays), today.plusDays(maxDays), "MEMBERSHIP_REMINDER:",
				":" + stage)) {
			int daysLeft = (int) (reminder.endDate().toEpochDay() - today.toEpochDay());
			created += notifier.notify(MembershipNotices.expiring(reminder, daysLeft, stage)) ? 1 : 0;
		}
		return created;
	}

	private List<Reminder> candidates(LocalDate fromEnd, LocalDate toEnd, String keyPrefix, String keySuffix) {
		return jdbc.query(CANDIDATES,
				(rs, row) -> new Reminder(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
						rs.getString("plan_name_snapshot"), rs.getDate("end_date").toLocalDate()),
				Date.valueOf(fromEnd), Date.valueOf(toEnd), MAX_DAYS_WITHOUT_REMINDERS, keyPrefix, keySuffix,
				MAX_PER_RUN);
	}

}
