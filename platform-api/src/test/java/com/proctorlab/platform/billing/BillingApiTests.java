package com.proctorlab.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.ApiTestSupport;

/**
 * Paying per session: an organization that signed up pays for a session before its candidates can start; its first session
 * is free up to 30 candidates; the test gateway's cards; invoices. Organizations under a contract never pay.
 */
class BillingApiTests extends ApiTestSupport {

	@Autowired
	JdbcClient jdbc;

	private String school;

	private Person teacher;

	private String examId;

	@BeforeEach
	void anExamOfOneHour() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		examId = createExam(teacher, 60);
		addQuestion(teacher, examId, 1, "a");
	}

	/** As an organization that signed up (created by a sign-up, not an administrator). */
	private void payPerSession() {
		jdbc.sql("update institutions set plan = 'PAY_PER_SESSION', billing_email = 'billing@acme.test' where id = :id")
			.param("id", school).update();
	}

	private String openSession(String... candidates) throws Exception {
		clock.advance(Duration.ofSeconds(1)); // the organization's first session is the one created first
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(3)));
		if (candidates.length > 0) {
			invite(teacher, sessionId, candidates);
		}
		return sessionId;
	}

	private ResultActions start(String sessionId, Person student) throws Exception {
		return mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId))));
	}

	private ResultActions billing(String sessionId) throws Exception {
		return mvc.perform(get("/api/sessions/{id}/billing", sessionId).with(teacher.token()));
	}

	private String checkout(String sessionId) throws Exception {
		return JsonPath.read(mvc.perform(post("/api/sessions/{id}/checkout", sessionId).with(teacher.token()))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private ResultActions pay(String paymentId, String number, String expiry) throws Exception {
		return mvc.perform(post("/api/payments/{id}/pay", paymentId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"number\": \"%s\", \"expiry\": \"%s\", \"cvc\": \"123\", \"holder\": \"Sami Trabelsi\"}".formatted(number, expiry)));
	}

	@Test
	void organizationsUnderAContractNeverPayHere() throws Exception {
		Person student = person(school, "student");
		String sessionId = openSession(student.email());
		billing(sessionId).andExpect(jsonPath("$.status").value("CONTRACT")).andExpect(jsonPath("$.seats").value(-1));
		mvc.perform(post("/api/sessions/{id}/checkout", sessionId).with(teacher.token())).andExpect(status().isConflict());
		start(sessionId, student).andExpect(status().isCreated());
	}

	@Test
	void theFirstSessionIsFreeUpToThirtyCandidates() throws Exception {
		person(school, "student");
		payPerSession();
		Person student = person(school, "student");
		String sessionId = openSession(student.email(), "b@acme.test", "c@acme.test");
		billing(sessionId)
			.andExpect(jsonPath("$.status").value("FREE"))
			.andExpect(jsonPath("$.quote.lines[?(@.label == 'Welcome offer')].amount").value(org.hamcrest.Matchers.contains(-1.65)))
			.andExpect(jsonPath("$.quote.total").value(0.0));
		start(sessionId, student).andExpect(status().isCreated());
	}

	@Test
	void candidatesStartOnceTheSessionIsPaidAndMoreCandidatesCostTheDifference() throws Exception {
		payPerSession();
		openSession(); // the free first session
		Person first = person(school, "student");
		Person second = person(school, "student");
		Person third = person(school, "student");
		String sessionId = openSession(first.email(), second.email());

		// 2 candidates × (0.500 + 1 h × 0.050) = 1.100, VAT 0.209.
		billing(sessionId).andExpect(jsonPath("$.status").value("DUE")).andExpect(jsonPath("$.due").value(1.309))
			.andExpect(jsonPath("$.seats").value(0));
		start(sessionId, first).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Session not open yet"));

		String paymentId = checkout(sessionId);
		mvc.perform(get("/api/payments/{id}", paymentId).with(teacher.token()))
			.andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.total").value(1.309))
			.andExpect(jsonPath("$.testMode").value(true)).andExpect(jsonPath("$.testCards.length()").value(4));
		pay(paymentId, "4000 0000 0000 0002", "12/30").andExpect(jsonPath("$.status").value("FAILED"))
			.andExpect(jsonPath("$.failureReason").value(startsWith("Your card was declined")))
			.andExpect(jsonPath("$.card").value("Visa •••• 0002"));
		pay(paymentId, "4242 4242 4242 4242", "12/30").andExpect(jsonPath("$.status").value("SUCCEEDED"))
			.andExpect(jsonPath("$.invoiceNumber").value(matchesPattern("INV-\\d{4}-\\d{6}")));
		billing(sessionId).andExpect(jsonPath("$.status").value("PAID")).andExpect(jsonPath("$.seats").value(2));
		start(sessionId, first).andExpect(status().isCreated());

		// The invoice.
		byte[] pdf = mvc.perform(get("/api/billing/invoices/{id}/pdf", paymentId).with(teacher.token())).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
			assertThat(text).contains("Invoice", "billing@acme.test", "Platform", "2 candidates × 0.500 TND", "Total paid 1.309 TND",
					"Visa •••• 4242", "no money moved");
		}

		// A third candidate: only the difference is due, and the two paid seats stay open.
		invite(teacher, sessionId, third.email());
		billing(sessionId).andExpect(jsonPath("$.status").value("DUE")).andExpect(jsonPath("$.dueAmount").value(0.55))
			.andExpect(jsonPath("$.seats").value(2));
		start(sessionId, second).andExpect(status().isCreated());
		start(sessionId, third).andExpect(status().isConflict());
		String difference = checkout(sessionId);
		pay(difference, "4242424242424242", "01/31").andExpect(jsonPath("$.status").value("SUCCEEDED"))
			.andExpect(jsonPath("$.previouslyPaid").value(1.1)).andExpect(jsonPath("$.total").value(0.655));
		start(sessionId, third).andExpect(status().isCreated());
		mvc.perform(get("/api/billing").with(teacher.token()))
			.andExpect(jsonPath("$.plan").value("PAY_PER_SESSION"))
			.andExpect(jsonPath("$.payments.length()").value(2))
			.andExpect(jsonPath("$.payments[0].invoiceNumber").isString());
	}

	@Test
	void theBanksCodeAndTheCardChecks() throws Exception {
		payPerSession();
		openSession();
		String sessionId = openSession("a@acme.test");
		String paymentId = checkout(sessionId);
		pay(paymentId, "4111 1111 1111 1112", "12/30").andExpect(jsonPath("$.failureReason").value("This card number is not valid."));
		pay(paymentId, "4242 4242 4242 4242", "01/20").andExpect(jsonPath("$.failureReason").value("This card has expired."));
		pay(paymentId, "4111 1111 1111 1111", "12/30").andExpect(jsonPath("$.failureReason").value(startsWith("This is a test checkout")));
		pay(paymentId, "4000 0000 0000 9995", "12/30").andExpect(jsonPath("$.failureReason").value(startsWith("Your card has insufficient funds")));

		pay(paymentId, "4000 0027 6000 3184", "12/30").andExpect(jsonPath("$.status").value("REQUIRES_ACTION"));
		confirm(paymentId, "000000").andExpect(jsonPath("$.status").value("FAILED"));
		pay(paymentId, "4000 0027 6000 3184", "12/30").andExpect(jsonPath("$.status").value("REQUIRES_ACTION"));
		confirm(paymentId, "123456").andExpect(jsonPath("$.status").value("SUCCEEDED"));
		pay(paymentId, "4242 4242 4242 4242", "12/30").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Already paid"));
	}

	private ResultActions confirm(String paymentId, String code) throws Exception {
		return mvc.perform(post("/api/payments/{id}/confirm", paymentId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\": \"%s\"}".formatted(code)));
	}

	@Test
	void onlyTheOrganizationsStaffPay() throws Exception {
		payPerSession();
		openSession();
		String sessionId = openSession();
		billing(sessionId).andExpect(jsonPath("$.status").value("NO_CANDIDATES"));
		mvc.perform(post("/api/sessions/{id}/checkout", sessionId).with(teacher.token())).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value(startsWith("Invite the candidates first")));
		invite(teacher, sessionId, "a@acme.test");
		String paymentId = checkout(sessionId);
		mvc.perform(post("/api/sessions/{id}/checkout", sessionId).with(person(school, "student").token())).andExpect(status().isForbidden());
		mvc.perform(get("/api/payments/{id}", paymentId).with(person(institution(), "teacher").token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/sessions/{id}/billing", sessionId).with(person(institution(), "teacher").token())).andExpect(status().isNotFound());
	}

	@Test
	void estimatesForAnyoneAndForTheOrganizationsOwnExams() throws Exception {
		mvc.perform(post("/api/pricing/estimate").contentType(MediaType.APPLICATION_JSON)
				.content("{\"workload\": \"JAVA_MAVEN\", \"durationMinutes\": 120, \"candidates\": 120, \"secureClient\": true}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.total").value(210.387));
		mvc.perform(get("/api/pricing")).andExpect(jsonPath("$.workloads[0].id").value("JAVA_MAVEN"));
		payPerSession();
		mvc.perform(post("/api/exams/{id}/estimate", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON).content("{\"candidates\": 40}"))
			.andExpect(jsonPath("$.firstSession").value(true)).andExpect(jsonPath("$.plan").value("PAY_PER_SESSION"))
			.andExpect(jsonPath("$.quote.workload").value("NONE")).andExpect(jsonPath("$.quote.candidates").value(40));
	}

}
