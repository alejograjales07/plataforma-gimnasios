package co.gymplatform.payments.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.payments.application.gateway.Payer;
import co.gymplatform.memberships.application.MembershipSalesService;
import co.gymplatform.memberships.application.MembershipSalesService.OnlineQuote;
import co.gymplatform.payments.application.gateway.CheckoutOrder;
import co.gymplatform.payments.application.gateway.CheckoutPages;
import co.gymplatform.payments.application.gateway.PaymentGateway;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.ServiceUnavailableException;

/**
 * Ordenes de compra en linea (Diseno 10, seccion 4).
 *
 * - El precio lo fija el servidor con el plan; la app solo elige plan y sede.
 * - Una sola orden pendiente por persona; vence a los 60 minutos.
 * - El enlace de pago lleva un token aleatorio de un solo destinatario: solo
 *   se guarda su huella SHA-256 y solo se entrega al crear la orden.
 * - Cada persona solo ve sus propias ordenes (404 para las ajenas).
 */
@Service
public class PaymentOrderService {

	private static final SecureRandom RANDOM = new SecureRandom();

	static final String COLUMNS = """
			id, user_id, plan_id, branch_id, plan_name_snapshot, amount_cop, currency, gateway, status,
			checkout_token_hash, gateway_reference, membership_id, failure_reason, created_at, expires_at, completed_at""";

	private final JdbcTemplate jdbc;
	private final MembershipSalesService salesService;
	private final BranchQueryService branchQueryService;
	private final MemberIdentityService memberIdentityService;
	private final Map<String, PaymentGateway> gateways;
	private final String activeGateway;
	private final Duration orderTtl;
	private final String publicBaseUrl;
	private final Clock clock;

	public PaymentOrderService(JdbcTemplate jdbc, MembershipSalesService salesService,
			BranchQueryService branchQueryService, MemberIdentityService memberIdentityService,
			List<PaymentGateway> gateways,
			@Value("${gym.payments.gateway:SIMULATED}") String activeGateway,
			@Value("${gym.payments.order-ttl:60m}") Duration orderTtl,
			@Value("${gym.payments.public-base-url:http://localhost:8081}") String publicBaseUrl, Clock clock) {
		this.jdbc = jdbc;
		this.salesService = salesService;
		this.branchQueryService = branchQueryService;
		this.memberIdentityService = memberIdentityService;
		this.gateways = gateways.stream().collect(Collectors.toMap(PaymentGateway::code, Function.identity()));
		this.activeGateway = activeGateway.toUpperCase();
		this.orderTtl = orderTtl;
		this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
				: publicBaseUrl;
		this.clock = clock;
	}

	@Transactional
	public CreatedOrder create(UUID userId, UUID planId, UUID branchId) {
		PaymentGateway gateway = gateways.get(activeGateway);
		if (gateway == null || !gateway.enabled()) {
			throw new ServiceUnavailableException("ONLINE_PAYMENTS_UNAVAILABLE", "Pagos en línea no disponibles",
					"Por ahora no se puede pagar en línea. Puedes pagar en recepción.");
		}
		OnlineQuote quote = salesService.quoteOnline(userId, planId, branchId);
		Instant now = clock.instant();
		Timestamp ts = Timestamp.from(now);
		// Una pendiente simulada que ya vencio no bloquea una nueva. Las de una
		// pasarela real las vence PaymentStatusService despues de preguntarle
		// (la persona pudo pagar justo al final); mientras tanto se pueden cancelar.
		jdbc.update("""
				UPDATE payment_orders SET status = 'EXPIRED', completed_at = ?
				WHERE user_id = ? AND status = 'PENDING' AND expires_at <= ? AND gateway = 'SIMULATED'""", ts, userId,
				ts);
		Boolean pending = jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM payment_orders WHERE user_id = ? AND status = 'PENDING')", Boolean.class,
				userId);
		if (Boolean.TRUE.equals(pending)) {
			throw new ConflictException("ORDER_PENDING", "Tienes un pago en curso",
					"Termina o cancela tu pago pendiente antes de iniciar otro.");
		}
		String token = newToken();
		UUID id = jdbc.queryForObject("""
				INSERT INTO payment_orders (user_id, plan_id, branch_id, plan_name_snapshot, amount_cop, gateway,
				                            checkout_token_hash, created_at, expires_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, userId, quote.planId(),
				quote.branchId(), quote.planName(), quote.priceCop(), gateway.code(), hash(token), ts,
				Timestamp.from(now.plus(orderTtl)));
		return new CreatedOrder(find(userId, id), publicBaseUrl + "/pay/" + id + "?t=" + token);
	}

	/**
	 * El miembro cancela su pago pendiente (por ejemplo, para elegir otro plan).
	 * Si la pasarela aprueba despues, el pago se respeta igual
	 * (PaymentConfirmationService).
	 */
	@Transactional
	public OrderView cancel(UUID userId, UUID orderId) {
		List<Order> found = jdbc.query(
				"SELECT " + COLUMNS + " FROM payment_orders WHERE id = ? AND user_id = ? FOR UPDATE", ROW, orderId,
				userId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Pago no encontrado",
					"No tienes un pago con ese identificador.");
		}
		if (!"PENDING".equals(found.get(0).status())) {
			throw new ConflictException("ORDER_NOT_PENDING", "El pago ya terminó",
					"Solo se puede cancelar un pago que sigue pendiente.");
		}
		jdbc.update("UPDATE payment_orders SET status = 'CANCELLED', completed_at = ? WHERE id = ?",
				Timestamp.from(clock.instant()), orderId);
		return find(userId, orderId);
	}

	/**
	 * Marca como vencidas las ordenes simuladas pendientes cuyo enlace ya
	 * expiro. Devuelve cuantas. Las de PayU pasan por PaymentStatusService.
	 */
	@Transactional
	public int expireDue() {
		Timestamp now = Timestamp.from(clock.instant());
		return jdbc.update("""
				UPDATE payment_orders SET status = 'EXPIRED', completed_at = ?
				WHERE status = 'PENDING' AND expires_at <= ? AND gateway = 'SIMULATED'""", now, now);
	}

	/** Vence una orden concreta si sigue pendiente. */
	@Transactional
	public boolean expireOne(UUID orderId) {
		return jdbc.update("""
				UPDATE payment_orders SET status = 'EXPIRED', completed_at = ?
				WHERE id = ? AND status = 'PENDING'""", Timestamp.from(clock.instant()), orderId) == 1;
	}

	/** Ordenes de pasarelas reales pendientes y vencidas (para preguntarles antes de vencerlas). */
	@Transactional(readOnly = true)
	public List<UUID> dueExternalOrders(int limit) {
		return jdbc.queryForList("""
				SELECT id FROM payment_orders
				WHERE status = 'PENDING' AND expires_at <= ? AND gateway <> 'SIMULATED'
				ORDER BY expires_at LIMIT ?""", UUID.class, Timestamp.from(clock.instant()), limit);
	}

	/** Uso interno (sin dueno): la orden o vacio. */
	@Transactional(readOnly = true)
	public Optional<Order> byId(UUID orderId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM payment_orders WHERE id = ?", ROW, orderId).stream()
				.findFirst();
	}

	@Transactional(readOnly = true)
	public List<OrderView> mine(UUID userId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM payment_orders WHERE user_id = ? ORDER BY created_at DESC LIMIT 20",
				ROW, userId).stream().map(this::view).toList();
	}

	@Transactional(readOnly = true)
	public OrderView get(UUID userId, UUID orderId) {
		return find(userId, orderId);
	}

	/** HTML de la pagina de pago. Token invalido = "no encontrado" (no se revela si la orden existe). */
	@Transactional(readOnly = true)
	public String checkoutPage(UUID orderId, String token) {
		Order order = byToken(orderId, token);
		if (order == null) {
			return CheckoutPages.message("Pago no encontrado", "Este enlace de pago no existe o ya no es válido.");
		}
		if (!"PENDING".equals(order.status()) || !order.expiresAt().isAfter(clock.instant())) {
			return CheckoutPages.message("Pago no disponible",
					"Este pago ya se procesó o venció. Vuelve a la app para ver su estado.");
		}
		return gateways.get(order.gateway()).checkoutPage(checkout(order), token);
	}

	/** La orden si el token corresponde; si no, null. */
	@Transactional(readOnly = true)
	public Order byToken(UUID orderId, String token) {
		if (token == null || token.isBlank()) {
			return null;
		}
		List<Order> found = jdbc.query("SELECT " + COLUMNS + " FROM payment_orders WHERE id = ?", ROW, orderId);
		if (found.isEmpty() || !MessageDigest.isEqual(found.get(0).tokenHash().getBytes(StandardCharsets.UTF_8),
				hash(token).getBytes(StandardCharsets.UTF_8))) {
			return null;
		}
		return found.get(0);
	}

	private OrderView find(UUID userId, UUID orderId) {
		List<Order> found = jdbc.query("SELECT " + COLUMNS + " FROM payment_orders WHERE id = ? AND user_id = ?", ROW,
				orderId, userId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Pago no encontrado",
					"No tienes un pago con ese identificador.");
		}
		return view(found.get(0));
	}

	private CheckoutOrder checkout(Order order) {
		Payer payer = memberIdentityService.payerOf(order.userId())
				.map(p -> new Payer(p.email(), p.fullName(), p.phone())).orElse(null);
		return new CheckoutOrder(order.id(), order.planName(), order.amountCop(), order.currency(),
				branchName(order.branchId()), payer);
	}

	private OrderView view(Order o) {
		return new OrderView(o.id(), o.planId(), o.planName(), o.branchId(), branchName(o.branchId()), o.amountCop(),
				o.currency(), o.gateway(), o.status(), o.membershipId(), o.createdAt(), o.expiresAt(), o.completedAt());
	}

	private String branchName(UUID branchId) {
		return branchQueryService.summariesOf(List.of(branchId)).stream().findFirst()
				.map(BranchQueryService.BranchSummary::name).orElse(null);
	}

	private static String newToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String hash(String token) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 no disponible", ex);
		}
	}

	static final RowMapper<Order> ROW = (rs, i) -> new Order(rs.getObject("id", UUID.class),
			rs.getObject("user_id", UUID.class), rs.getObject("plan_id", UUID.class),
			rs.getObject("branch_id", UUID.class), rs.getString("plan_name_snapshot"), rs.getLong("amount_cop"),
			rs.getString("currency"), rs.getString("gateway"), rs.getString("status"),
			rs.getString("checkout_token_hash"), rs.getString("gateway_reference"),
			rs.getObject("membership_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
			rs.getTimestamp("expires_at").toInstant(),
			rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant());

	/** Uso interno (incluye la huella del token). */
	public record Order(UUID id, UUID userId, UUID planId, UUID branchId, String planName, long amountCop,
			String currency, String gateway, String status, String tokenHash, String gatewayReference,
			UUID membershipId, Instant createdAt, Instant expiresAt, Instant completedAt) {

		/** No se imprime la huella del token en los registros. */
		@Override
		public String toString() {
			return "Order[id=" + id + ", status=" + status + "]";
		}

	}

	/** Lo que ve el miembro. membershipId: la membresia creada cuando se aprueba. */
	public record OrderView(UUID id, UUID planId, String planName, UUID branchId, String branchName, long amountCop,
			String currency, String gateway, String status, UUID membershipId, Instant createdAt, Instant expiresAt,
			Instant completedAt) {
	}

	/** checkoutUrl solo se entrega una vez: al crear la orden. */
	public record CreatedOrder(OrderView order, String checkoutUrl) {
	}

}
