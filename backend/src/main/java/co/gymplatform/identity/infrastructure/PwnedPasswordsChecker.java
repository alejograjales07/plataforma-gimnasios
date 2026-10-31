package co.gymplatform.identity.infrastructure;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import co.gymplatform.identity.application.BreachedPasswordChecker;
import co.gymplatform.identity.application.IdentityProperties;

/**
 * Consulta el servicio gratuito "Pwned Passwords" (Have I Been Pwned) con
 * k-anonimato: solo se envian los 5 primeros caracteres del hash SHA-1 de la
 * contrasena; la contrasena NUNCA sale del servidor.
 *
 * Si el servicio no responde, se permite continuar y se deja constancia en el
 * log (Diseno 04): una caida externa no debe impedir registrarse.
 */
@Component
public class PwnedPasswordsChecker implements BreachedPasswordChecker {

	private static final Logger log = LoggerFactory.getLogger(PwnedPasswordsChecker.class);
	private static final String RANGE_URL = "https://api.pwnedpasswords.com/range/";

	private final IdentityProperties properties;
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(3))
			.build();

	public PwnedPasswordsChecker(IdentityProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean isBreached(String password) {
		if (!properties.breachedPasswordCheck()) {
			return false;
		}
		String sha1 = sha1Hex(password);
		String prefix = sha1.substring(0, 5);
		String suffix = sha1.substring(5);
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(RANGE_URL + prefix))
					.timeout(Duration.ofSeconds(3))
					.header("Add-Padding", "true")
					.header("User-Agent", "gym-platform")
					.GET()
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				log.warn("Pwned Passwords respondio {}; se omite la verificacion", response.statusCode());
				return false;
			}
			return response.body().lines()
					.map(line -> line.split(":", 2))
					.anyMatch(parts -> parts.length == 2
							&& parts[0].equalsIgnoreCase(suffix)
							&& Long.parseLong(parts[1].strip()) > 0);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			log.warn("Verificacion de contrasena filtrada interrumpida; se omite");
			return false;
		}
		catch (Exception ex) {
			log.warn("No se pudo consultar Pwned Passwords ({}); se omite la verificacion",
					ex.getClass().getSimpleName());
			return false;
		}
	}

	private static String sha1Hex(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().withUpperCase().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-1 no disponible", ex);
		}
	}

}
