package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.audit.AuditLog;
import com.proctorlab.platform.billing.BillingApi.BillingOverview;
import com.proctorlab.platform.billing.BillingApi.CardRequest;
import com.proctorlab.platform.billing.BillingApi.PaymentSummary;
import com.proctorlab.platform.billing.BillingApi.PaymentView;
import com.proctorlab.platform.billing.BillingApi.Quote;
import com.proctorlab.platform.billing.BillingApi.SessionBilling;
import com.proctorlab.platform.billing.PaymentProvider.Charge;
import com.proctorlab.platform.billing.PaymentProvider.Outcome;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Paying for sessions, before they open. A session owes its quote (today's: its invited candidates, its exam's environment
 * and time allowed) less what was already paid; inviting more candidates makes the difference due. Candidates may start while
 * seats remain: those paid for, or the first session's free ones. Organizations under a contract never pay here.
 */
@Service
@Transactional(noRollbackFor = ProblemException.class)
public class Payments {

	static final String CONTRACT = "CONTRACT";

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final PriceList prices;

	private final PaymentProvider provider;

	private final InvoiceRenderer invoices;

	private final AuditLog audit;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	Payments(JdbcClient jdbc, JsonMapper json, PriceList prices, PaymentProvider provider, InvoiceRenderer invoices, AuditLog audit,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.prices = prices;
		this.provider = provider;
		this.invoices = invoices;
		this.audit = audit;
		this.events = events;
		this.clock = clock;
	}

	// ── What a session owes ──

	/** What decides a session's price, read from its exam snapshot, its invitations and its organization. */
	record SessionFacts(UUID id, String institution, String title, String examTitle, int duration, String security, @Nullable String template,
			int candidates, String plan, String organization, @Nullable String billingEmail, boolean firstSession) {
	}

	private SessionFacts facts(UUID sessionId, @Nullable String institution) {
		return jdbc.sql("""
				select s.id, s.institution_id, coalesce(nullif(s.title, ''), s.exam_snapshot->>'title') as title,
				       s.exam_snapshot->>'title' as exam_title, (s.exam_snapshot->>'durationMinutes')::int as duration,
				       s.exam_snapshot->>'securityLevel' as security,
				       (select env.template from jsonb_array_elements(s.exam_snapshot->'items') item
				        join environments env on env.id = (item->'content'->>'environmentId')::uuid
				        where item->'content'->>'type' = 'CODING' limit 1) as template,
				       (select count(*) from session_candidates sc where sc.session_id = s.id) as candidates,
				       i.plan, i.name, i.billing_email,
				       s.id = (select first.id from exam_sessions first where first.institution_id = s.institution_id
				               order by first.created_at, first.id limit 1) as first_session
				from exam_sessions s join institutions i on i.id = s.institution_id
				where s.id = :session and (cast(:institution as varchar) is null or s.institution_id = :institution)
				""")
			.param("session", sessionId).param("institution", institution)
			.query((rs, n) -> new SessionFacts(rs.getObject("id", UUID.class), rs.getString("institution_id"), rs.getString("title"),
					rs.getString("exam_title"), rs.getInt("duration"), rs.getString("security"), rs.getString("template"), rs.getInt("candidates"),
					rs.getString("plan"), rs.getString("name"), rs.getString("billing_email"), rs.getBoolean("first_session")))
			.optional()
			.orElseThrow(() -> new NotFoundException("Session not found", "No session " + sessionId + " in your organization."));
	}

	private Quote quote(SessionFacts f) {
		return prices.quote(f.template() == null ? PriceList.NONE : f.template(), f.duration(), f.candidates(), "SECURE_CLIENT".equals(f.security()),
				f.firstSession() ? prices.freeCandidates() : 0);
	}

	@Transactional(readOnly = true)
	public SessionBilling state(UUID sessionId) {
		return state(facts(sessionId, tenant()));
	}

	private SessionBilling state(SessionFacts f) {
		Quote quote = quote(f);
		record Paid(BigDecimal amount, BigDecimal total, int seats) {
		}
		Paid paid = jdbc.sql("""
				select coalesce(sum(amount), 0) as amount, coalesce(sum(total), 0) as total, coalesce(max(seats), 0) as seats
				from payments where session_id = :session and status = 'SUCCEEDED'
				""")
			.param("session", f.id())
			.query((rs, n) -> new Paid(rs.getBigDecimal("amount"), rs.getBigDecimal("total"), rs.getInt("seats"))).single();
		BigDecimal dueAmount = quote.subtotal().subtract(paid.amount()).max(BigDecimal.ZERO);
		BigDecimal dueVat = PriceList.money(dueAmount.multiply(quote.vatRate()));
		int free = f.firstSession() ? Math.min(prices.freeCandidates(), f.candidates()) : 0;
		String status;
		int seats;
		if (CONTRACT.equals(f.plan())) {
			status = CONTRACT;
			seats = -1;
		}
		else if (f.candidates() == 0) {
			status = "NO_CANDIDATES";
			seats = 0;
		}
		else if (dueAmount.signum() == 0) {
			status = paid.amount().signum() == 0 ? "FREE" : "PAID";
			seats = Math.max(f.candidates(), paid.seats());
		}
		else {
			status = "DUE";
			seats = Math.max(free, paid.seats());
		}
		return new SessionBilling(status, f.plan(), quote, paid.total(), dueAmount, dueVat, dueAmount.add(dueVat), seats,
				summaries("session_id = :id", f.id()));
	}

	/**
	 * Before a candidate starts: a seat must remain in the session (paid for, or free). Refused otherwise, so that an
	 * organization cannot run a session it has not paid for.
	 */
	public void requireSeat(UUID sessionId) {
		SessionFacts f = facts(sessionId, null);
		if (CONTRACT.equals(f.plan())) {
			return;
		}
		SessionBilling billing = state(f);
		int started = jdbc.sql("select count(*) from attempts where session_id = :session").param("session", sessionId).query(Integer.class).single();
		if (started >= billing.seats()) {
			throw ProblemException.conflict("Session not open yet",
					"This session is not open to more candidates yet: its organizer has not completed it. Try again a little later.");
		}
	}

	// ── Paying ──

	/** A payment for what the session owes now (an earlier unfinished one is cancelled). */
	public PaymentView checkout(UUID sessionId) {
		SessionFacts f = facts(sessionId, tenant());
		SessionBilling billing = state(f);
		if (!"DUE".equals(billing.status())) {
			throw ProblemException.conflict("Nothing to pay", switch (billing.status()) {
				case CONTRACT -> "Your organization's contract covers its sessions.";
				case "NO_CANDIDATES" -> "Invite the candidates first: the price depends on how many there are.";
				default -> "This session is already paid for.";
			});
		}
		jdbc.sql("update payments set status = 'CANCELED' where session_id = :session and status in ('PENDING', 'REQUIRES_ACTION', 'FAILED')")
			.param("session", sessionId).update();
		UUID id = UUID.randomUUID();
		BigDecimal previously = billing.quote().subtotal().subtract(billing.dueAmount());
		jdbc.sql("""
				insert into payments (id, institution_id, session_id, session_title, exam_title, seats, quote, previously_paid, amount, vat, total,
				                      currency, status, provider, created_by, created_at)
				values (:id, :institution, :session, :title, :exam, :seats, cast(:quote as jsonb), :previously, :amount, :vat, :total, :currency,
				        'PENDING', :provider, :by, :now)
				""")
			.param("id", id).param("institution", f.institution()).param("session", sessionId).param("title", f.title())
			.param("exam", f.examTitle()).param("seats", f.candidates()).param("quote", json.writeValueAsString(billing.quote()))
			.param("previously", previously).param("amount", billing.dueAmount()).param("vat", billing.dueVat()).param("total", billing.due())
			.param("currency", billing.quote().currency()).param("provider", provider.name()).param("by", CurrentUser.id())
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return view(id);
	}

	@Transactional(readOnly = true)
	public PaymentView payment(UUID paymentId) {
		return view(paymentId);
	}

	/** Pays with a card (the test gateway's cards here). A declined card leaves the payment open for another try. */
	public PaymentView pay(UUID paymentId, CardRequest card) {
		Row row = row(paymentId, true);
		if (!"PENDING".equals(row.status()) && !"FAILED".equals(row.status())) {
			throw ProblemException.conflict(switch (row.status()) {
				case "SUCCEEDED" -> "Already paid";
				case "REQUIRES_ACTION" -> "Waiting for the code";
				default -> "Payment cancelled";
			}, "This payment is " + row.status().toLowerCase().replace('_', ' ') + ".");
		}
		Charge charge = provider.charge(new PaymentProvider.ChargeRequest(row.total(), row.currency(), card.number(), card.expiry(), card.cvc(),
				card.holder(), "ProctorLab session " + row.sessionTitle()));
		jdbc.sql("update payments set card_brand = :brand, card_last4 = :last4 where id = :id")
			.param("brand", charge.brand()).param("last4", charge.last4()).param("id", paymentId).update();
		return settle(row, charge);
	}

	/** The code the bank asked for. */
	public PaymentView confirm(UUID paymentId, String code) {
		Row row = row(paymentId, true);
		if (!"REQUIRES_ACTION".equals(row.status()) || row.reference() == null) {
			throw ProblemException.conflict("No code expected", "This payment does not wait for a code.");
		}
		return settle(row, provider.confirm(row.reference(), code));
	}

	private PaymentView settle(Row row, Charge charge) {
		if (charge.outcome() == Outcome.SUCCEEDED) {
			Instant now = clock.instant();
			long next = jdbc.sql("select nextval('invoice_number_seq')").query(Long.class).single();
			String invoice = "INV-%d-%06d".formatted(Year.from(now.atZone(ZoneOffset.UTC)).getValue(), next);
			jdbc.sql("""
					update payments set status = 'SUCCEEDED', provider_reference = :reference, paid_at = :now, invoice_number = :invoice,
					  failure_reason = null where id = :id
					""")
				.param("reference", charge.reference()).param("now", Timestamp.from(now)).param("invoice", invoice).param("id", row.id()).update();
			audit.record("SESSION_PAID", "SESSION", row.sessionId(), Map.of("invoice", invoice, "total", row.total().toPlainString()));
			SessionFacts f = facts(row.sessionId(), row.institution());
			events.publishEvent(new SessionPaid(row.id(), row.sessionId(), row.institution(), f.billingEmail(), f.organization(), invoice, row.total(),
					row.currency(), row.sessionTitle()));
		}
		else {
			jdbc.sql("update payments set status = :status, provider_reference = :reference, failure_reason = :reason where id = :id")
				.param("status", charge.outcome() == Outcome.REQUIRES_ACTION ? "REQUIRES_ACTION" : "FAILED")
				.param("reference", charge.reference()).param("reason", charge.failureReason()).param("id", row.id()).update();
		}
		return view(row.id());
	}

	// ── The organization's payments and invoices ──

	@Transactional(readOnly = true)
	public BillingOverview overview() {
		String institution = tenant();
		record Org(String name, String plan, @Nullable String email) {
		}
		Org org = jdbc.sql("select name, plan, billing_email from institutions where id = :id").param("id", institution)
			.query((rs, n) -> new Org(rs.getString("name"), rs.getString("plan"), rs.getString("billing_email"))).single();
		return new BillingOverview(org.name(), org.plan(), org.email(), prices.view().currency(),
				summaries("institution_id = :id and status <> 'CANCELED'", institution));
	}

	/** A paid session's invoice, as a PDF. */
	@Transactional(readOnly = true)
	public Invoice invoice(UUID paymentId) {
		Row row = row(paymentId, false);
		if (!"SUCCEEDED".equals(row.status())) {
			throw new NotFoundException("No invoice", "This payment has not succeeded: it has no invoice.");
		}
		SessionFacts f = facts(row.sessionId(), row.institution());
		String country = jdbc.sql("select country from institutions where id = :id").param("id", row.institution()).query(String.class).single();
		byte[] pdf = invoices.render(new InvoiceRenderer.Invoice(row.invoice(), row.paidAt(), f.organization(), f.billingEmail(), country,
				row.sessionTitle(), row.examTitle(), json.readValue(row.quote(), Quote.class), row.previouslyPaid(), row.amount(), row.vat(),
				row.total(), row.currency(), row.card(), provider.testMode()));
		return new Invoice(row.invoice(), pdf);
	}

	public record Invoice(String number, byte[] pdf) {
	}

	// ── Rows ──

	private record Row(UUID id, String institution, UUID sessionId, String sessionTitle, String examTitle, int seats, String quote,
			BigDecimal previouslyPaid, BigDecimal amount, BigDecimal vat, BigDecimal total, String currency, String status,
			@Nullable String reference, @Nullable String card, @Nullable String failure, @Nullable String invoice, @Nullable Instant paidAt) {
	}

	private Row row(UUID paymentId, boolean lock) {
		return jdbc.sql("""
				select id, institution_id, session_id, session_title, exam_title, seats, quote::text as quote, previously_paid, amount, vat, total,
				       currency, status, provider_reference, card_brand, card_last4, failure_reason, invoice_number, paid_at
				from payments where id = :id and institution_id = :institution
				""" + (lock ? " for update" : ""))
			.param("id", paymentId).param("institution", tenant())
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("institution_id"), rs.getObject("session_id", UUID.class),
					rs.getString("session_title"), rs.getString("exam_title"), rs.getInt("seats"), rs.getString("quote"),
					rs.getBigDecimal("previously_paid"), rs.getBigDecimal("amount"), rs.getBigDecimal("vat"), rs.getBigDecimal("total"),
					rs.getString("currency"), rs.getString("status"), rs.getString("provider_reference"),
					card(rs.getString("card_brand"), rs.getString("card_last4")), rs.getString("failure_reason"), rs.getString("invoice_number"),
					rs.getTimestamp("paid_at") == null ? null : rs.getTimestamp("paid_at").toInstant()))
			.optional()
			.orElseThrow(() -> new NotFoundException("Payment not found", "No payment " + paymentId + " in your organization."));
	}

	private static @Nullable String card(@Nullable String brand, @Nullable String last4) {
		return last4 == null ? null : (brand == null ? "Card" : brand) + " •••• " + last4;
	}

	private PaymentView view(UUID paymentId) {
		Row row = row(paymentId, false);
		SessionFacts f = facts(row.sessionId(), row.institution());
		return new PaymentView(row.id(), row.status(), row.sessionId(), row.sessionTitle(), row.examTitle(), f.organization(), f.billingEmail(),
				json.readValue(row.quote(), Quote.class), row.previouslyPaid(), row.amount(), row.vat(), row.total(), row.currency(), row.seats(),
				row.card(), row.failure(), row.invoice(), row.paidAt(), provider.testMode(), provider.testMode() ? TestCardProvider.CARDS : List.of());
	}

	private List<PaymentSummary> summaries(String where, Object value) {
		return jdbc.sql("""
				select id, status, session_id, session_title, total, currency, invoice_number, card_brand, card_last4, created_at, paid_at
				from payments where %s order by created_at desc
				""".formatted(where))
			.param("id", value)
			.query((rs, n) -> new PaymentSummary(rs.getObject("id", UUID.class), rs.getString("status"), rs.getObject("session_id", UUID.class),
					rs.getString("session_title"), rs.getBigDecimal("total"), rs.getString("currency"), rs.getString("invoice_number"),
					card(rs.getString("card_brand"), rs.getString("card_last4")), rs.getTimestamp("created_at").toInstant(),
					rs.getTimestamp("paid_at") == null ? null : rs.getTimestamp("paid_at").toInstant()))
			.list();
	}

	private static String tenant() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

}
