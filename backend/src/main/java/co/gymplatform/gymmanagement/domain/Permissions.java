package co.gymplatform.gymmanagement.domain;

/**
 * Codigos de permiso (tabla "permissions", migracion V3).
 * Usar estas constantes evita errores de escritura en los servicios.
 */
public final class Permissions {

	public static final String PROFILE_SELF_MANAGE = "profile.self.manage";
	public static final String MEMBERS_PRIVATE_READ = "members.private.read";
	public static final String MEMBERS_LINK = "members.link";
	public static final String MEMBERSHIPS_MANUAL_ADJUST = "memberships.manual_adjust";
	public static final String MEMBERSHIPS_REGISTER = "memberships.register";
	public static final String CHECKINS_REGISTER = "checkins.register";
	public static final String NEWS_PUBLISH = "news.publish";
	public static final String CLASSES_MANAGE = "classes.manage";
	public static final String CLASSES_ATTENDEES_READ = "classes.attendees.read";
	public static final String INSTRUCTOR_AVAILABILITY_MANAGE = "instructor.availability.manage";
	public static final String INSTRUCTORS_AUTHORIZE = "instructors.authorize";
	public static final String MODERATION_MANAGE = "moderation.manage";
	public static final String STAFF_ROLES_ASSIGN = "staff.roles.assign";
	public static final String BRANCHES_MANAGE = "branches.manage";
	public static final String PLANS_MANAGE = "plans.manage";
	public static final String GYM_SETTINGS_MANAGE = "gym.settings.manage";
	public static final String AUDIT_READ = "audit.read";
	public static final String REPORTS_READ = "reports.read";

	private Permissions() {
	}

}
