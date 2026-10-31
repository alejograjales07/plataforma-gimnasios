package co.gymplatform.identity.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.AuthorizationQueryService.RoleGrants;
import co.gymplatform.identity.infrastructure.UserSessionRepository;

/**
 * Convierte un JWT valido (firma y expiracion ya verificadas) en la persona
 * autenticada. Ademas comprueba en la base de datos, EN CADA PETICION, que:
 * - la sesion (sid) siga vigente (no se cerro sesion ni se revoco);
 * - la cuenta siga activa;
 * y carga sus permisos actuales. Asi, cerrar sesion o quitar un rol tiene
 * efecto inmediato, sin esperar a que el token expire.
 */
@Component
public class JwtToUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

	private final UserSessionRepository sessionRepository;
	private final AuthorizationQueryService authorizationQueryService;
	private final Clock clock;

	public JwtToUserConverter(UserSessionRepository sessionRepository,
			AuthorizationQueryService authorizationQueryService, Clock clock) {
		this.sessionRepository = sessionRepository;
		this.authorizationQueryService = authorizationQueryService;
		this.clock = clock;
	}

	@Override
	public AbstractAuthenticationToken convert(Jwt jwt) {
		UUID userId;
		UUID sessionId;
		try {
			userId = UUID.fromString(jwt.getSubject());
			sessionId = UUID.fromString(jwt.getClaimAsString(AccessTokenService.SESSION_CLAIM));
		}
		catch (RuntimeException ex) {
			throw new InvalidBearerTokenException("Token con formato no valido");
		}
		if (!sessionRepository.isActive(sessionId, userId, clock.instant())) {
			throw new InvalidBearerTokenException("La sesion ya no es valida");
		}
		RoleGrants grants = authorizationQueryService.grantsOf(userId);
		List<GrantedAuthority> authorities = new ArrayList<>();
		grants.permissions().forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission)));
		grants.roles().forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
		AuthenticatedUser user = new AuthenticatedUser(userId, sessionId, grants.roles(), grants.permissions());
		return new UserAuthenticationToken(user, jwt, authorities);
	}

}
