package co.gymplatform.identity.application;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.domain.DocumentType;
import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.domain.UserPrivateData;
import co.gymplatform.identity.domain.UserStatus;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.identity.infrastructure.UserPrivateDataRepository;
import co.gymplatform.identity.infrastructure.UserRepository;

/**
 * Servicio PUBLICO para la vinculacion presencial (Diseno 03, seccion 8).
 *
 * Privacidad por diseno:
 * - Solo busca por correo o alias EXACTOS: no hay busquedas parciales ni listados.
 * - Nunca devuelve el numero de documento guardado. Recepcion digita el
 *   numero que ve en el documento FISICO y el servidor solo responde si
 *   coincide. Asi la busqueda no sirve para extraer cedulas.
 * - Los permisos y la auditoria los aplica quien llama (modulo memberships).
 */
@Service
public class MemberIdentityService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;
	private final UserPrivateDataRepository privateDataRepository;

	public MemberIdentityService(UserRepository userRepository, ProfileRepository profileRepository,
			UserPrivateDataRepository privateDataRepository) {
		this.userRepository = userRepository;
		this.profileRepository = profileRepository;
		this.privateDataRepository = privateDataRepository;
	}

	/** Un correo (si contiene "@") o un alias, exactos y sin distinguir mayusculas. */
	@Transactional(readOnly = true)
	public Optional<MemberCandidate> findCandidate(String emailOrAlias) {
		if (emailOrAlias == null || emailOrAlias.isBlank()) {
			return Optional.empty();
		}
		String value = emailOrAlias.strip().toLowerCase(Locale.ROOT);
		Optional<UUID> userId = value.contains("@")
				? userRepository.findByEmail(value).map(User::getId)
				: profileRepository.findByAlias(value).map(Profile::getUserId);
		return userId.flatMap(this::candidateOf);
	}

	/**
	 * ¿El documento fisico coincide con el registrado? Se ignoran puntos,
	 * espacios y guiones ("1.094.123.456" = "1094123456").
	 */
	@Transactional(readOnly = true)
	public boolean documentMatches(UUID userId, DocumentType type, String number) {
		if (type == null || number == null) {
			return false;
		}
		String typed = normalizeDocument(number);
		return privateDataRepository.findById(userId)
				.filter(data -> data.getDocumentType() == type)
				.map(data -> MessageDigest.isEqual(typed.getBytes(StandardCharsets.UTF_8),
						data.getDocumentNumber().getBytes(StandardCharsets.UTF_8)))
				.orElse(false);
	}

	/**
	 * Alias y nombre completo de varias personas, para listas de trabajo del
	 * personal (por ejemplo, los inscritos de una clase). Nunca documento,
	 * telefono ni correo (Diseno 02, regla 7). El permiso lo exige quien llama.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, RosterName> rosterNamesOf(Collection<UUID> userIds) {
		Map<UUID, RosterName> names = new HashMap<>();
		if (userIds.isEmpty()) {
			return names;
		}
		Map<UUID, String> aliases = new HashMap<>();
		profileRepository.findAllById(userIds).forEach(p -> aliases.put(p.getUserId(), p.getAlias()));
		privateDataRepository.findAllById(userIds).forEach(d -> names.put(d.getUserId(),
				new RosterName(aliases.get(d.getUserId()), d.getFirstNames() + " " + d.getLastNames())));
		return names;
	}

	/**
	 * Telefonos de contacto de varias personas (las que no lo registraron no
	 * aparecen). DATO PRIVADO: quien llama debe exigir members.private.read.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, String> phonesOf(Collection<UUID> userIds) {
		Map<UUID, String> phones = new HashMap<>();
		if (!userIds.isEmpty()) {
			privateDataRepository.findAllById(userIds).stream().filter(d -> d.getPhone() != null)
					.forEach(d -> phones.put(d.getUserId(), d.getPhone()));
		}
		return phones;
	}

	/**
	 * Datos del comprador para la pasarela de pagos, SOLO cuando la propia
	 * persona paga en linea (decision del 2026-12-14): correo y nombre de la
	 * cuenta, y el telefono si lo registro. Nunca el documento.
	 */
	@Transactional(readOnly = true)
	public Optional<PayerData> payerOf(UUID userId) {
		User user = userRepository.findById(userId).orElse(null);
		UserPrivateData data = privateDataRepository.findById(userId).orElse(null);
		if (user == null || data == null) {
			return Optional.empty();
		}
		return Optional.of(new PayerData(user.getEmail(), data.getFirstNames() + " " + data.getLastNames(),
				data.getPhone()));
	}

	static String normalizeDocument(String number) {
		return number.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
	}

	private Optional<MemberCandidate> candidateOf(UUID userId) {
		User user = userRepository.findById(userId).orElse(null);
		UserPrivateData data = privateDataRepository.findById(userId).orElse(null);
		if (user == null || data == null) {
			return Optional.empty();
		}
		String alias = profileRepository.findById(userId).map(Profile::getAlias).orElse(null);
		String number = data.getDocumentNumber();
		String lastDigits = number.length() <= 3 ? number : number.substring(number.length() - 3);
		return Optional.of(new MemberCandidate(userId, alias, user.getStatus() == UserStatus.ACTIVE,
				data.getFirstNames(), data.getLastNames(), data.getDocumentType(), lastDigits));
	}

	/**
	 * Lo minimo para que recepcion confirme que habla con la persona correcta:
	 * nombres (para comparar con el documento fisico), tipo de documento y
	 * sus 3 ultimos caracteres. Nunca el numero completo.
	 */
	public record RosterName(String alias, String fullName) {
	}

	/** Datos personales: no se imprimen en los registros. */
	public record PayerData(String email, String fullName, String phone) {

		@Override
		public String toString() {
			return "PayerData[***]";
		}

	}

	public record MemberCandidate(UUID userId, String alias, boolean accountActive, String firstNames,
			String lastNames, DocumentType documentType, String documentLastDigits) {
	}

}
