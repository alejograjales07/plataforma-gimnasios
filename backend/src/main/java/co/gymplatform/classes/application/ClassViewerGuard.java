package co.gymplatform.classes.application;

import java.util.UUID;

import org.springframework.stereotype.Component;

import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.memberships.application.MembershipStatusService;

/**
 * Quien puede VER la seccion Clases (horarios, instructores): miembros con
 * membresia vigente de cualquier sede, o personal de clases. Reservar exige
 * ademas acceso a la sede (eso lo revisa cada servicio de reservas).
 */
@Component
public class ClassViewerGuard {

	private final AuthorizationQueryService authorizationQueryService;
	private final MembershipStatusService membershipStatusService;

	public ClassViewerGuard(AuthorizationQueryService authorizationQueryService,
			MembershipStatusService membershipStatusService) {
		this.authorizationQueryService = authorizationQueryService;
		this.membershipStatusService = membershipStatusService;
	}

	/** 403 MEMBERSHIP_REQUIRED si no es miembro activo ni personal de clases. */
	public void requireViewer(UUID viewerId) {
		boolean staff = authorizationQueryService.hasPermissionAnywhere(viewerId, Permissions.CLASSES_MANAGE)
				|| authorizationQueryService.hasPermissionAnywhere(viewerId, Permissions.CLASSES_ATTENDEES_READ);
		if (!staff) {
			membershipStatusService.requireActiveMember(viewerId);
		}
	}

}
