package co.gymplatform.payments.application.gateway;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Firmas y formatos de PayU (documentacion de WebCheckout). */
final class PayuSignatures {

	private PayuSignatures() {
	}

	/**
	 * Firma del formulario de pago: ApiKey~merchantId~referenceCode~amount~currency,
	 * con MD5 (el de los ejemplos de PayU) o SHA256.
	 */
	static String formSignature(String algorithm, String apiKey, String merchantId, String reference, String amount,
			String currency) {
		String text = apiKey + "~" + merchantId + "~" + reference + "~" + amount + "~" + currency;
		return "SHA256".equals(algorithm) ? sha256(text) : md5(text);
	}

	/**
	 * Valor de la pagina de confirmacion para la firma: si el segundo decimal es
	 * cero se deja uno (150.00 -> 150.0); si no, dos (150.26 -> 150.26).
	 */
	static String newValue(String value) {
		String plain = new BigDecimal(value.trim()).setScale(2, RoundingMode.HALF_EVEN).toPlainString();
		return plain.endsWith("0") ? plain.substring(0, plain.length() - 1) : plain;
	}

	/** Cadena firmada en la confirmacion: ApiKey~merchant_id~reference_sale~new_value~currency~state_pol. */
	static String confirmationPayload(String apiKey, String merchantId, String reference, String value,
			String currency, String statePol) {
		return apiKey + "~" + merchantId + "~" + reference + "~" + newValue(value) + "~" + currency + "~" + statePol;
	}

	static String md5(String text) {
		return hash("MD5", text);
	}

	static String sha256(String text) {
		return hash("SHA-256", text);
	}

	/** Comparacion en tiempo constante, sin distinguir mayusculas. */
	static boolean same(String expected, String received) {
		return received != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
				received.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
	}

	/** Monto en pesos enteros; -1 si trae centavos (no coincidira con ninguna orden). */
	static long wholePesos(BigDecimal value) {
		BigDecimal normalized = value.stripTrailingZeros();
		return normalized.scale() <= 0 ? normalized.longValueExact() : -1;
	}

	private static String hash(String algorithm, String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(algorithm + " no disponible", ex);
		}
	}

}
