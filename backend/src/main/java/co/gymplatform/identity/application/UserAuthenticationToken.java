package co.gymplatform.identity.application;

import java.util.Collection;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Autenticacion de Spring Security cuyo "principal" es AuthenticatedUser. */
public class UserAuthenticationToken extends AbstractAuthenticationToken {

	private final AuthenticatedUser user;
	private final Jwt jwt;

	public UserAuthenticationToken(AuthenticatedUser user, Jwt jwt,
			Collection<? extends GrantedAuthority> authorities) {
		super(authorities);
		this.user = user;
		this.jwt = jwt;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return jwt;
	}

	@Override
	public AuthenticatedUser getPrincipal() {
		return user;
	}

}
