package com.proctorlab.platform.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.SecureClientTestSupport;

/**
 * Certificates: a candidate who reaches the passing score gets one, drawn on the exam's template, which anyone with its ID can
 * check; one who does not, gets none. Teachers design the template.
 */
class CertificateApiTests extends SecureClientTestSupport {

	private String school;

	private Person teacher;

	private Person student;

	private String examId;

	/** 3 points, answer b. */
	private String easy;

	/** 1 point, answer a. */
	private String hard;

	@BeforeEach
	void examWithAPassMark() throws Exception {
		waitForBucket();
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		examId = createExam(teacher, 30);
		easy = addQuestion(teacher, examId, 3, "b");
		hard = addQuestion(teacher, examId, 1, "a");
		setResult("{\"passingScore\": 70, \"certificate\": true}").andExpect(status().isOk())
			.andExpect(jsonPath("$.result.passingScore").value(70))
			.andExpect(jsonPath("$.result.certificate").value(true));
	}

	private ResultActions setResult(String result) throws Exception {
		return mvc.perform(put("/api/exams/{id}", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"title": "Java basics", "durationMinutes": 30, "securityLevel": "BROWSER", "result": %s}
					""".formatted(result)));
	}

	/** The student takes the exam, answering the easy question (3 of 4 points, 75 %) or not. */
	private String takeExam(boolean answerEasy, boolean answerHard) throws Exception {
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		String attemptId = idOf(mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId))))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		answer(attemptId, easy, answerEasy ? "b" : "c");
		answer(attemptId, hard, answerHard ? "a" : "c");
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token())).andExpect(status().isOk());
		return attemptId;
	}

	private void answer(String attemptId, String itemId, String option) throws Exception {
		mvc.perform(put("/api/attempts/{id}/answers/{itemId}", attemptId, itemId).with(student.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"selected\": [\"%s\"]}".formatted(option)))
			.andExpect(status().isNoContent());
	}

	/** The PDF's text, on one line (a field's text wraps at its width). */
	private static String text(byte[] pdf) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
		}
	}

	@Test
	void aCandidateWhoPassesGetsACertificateThatAnyoneCanCheck() throws Exception {
		String attemptId = takeExam(true, false);

		String mine = mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value(matchesPattern("PL(-[0-9A-HJKMNP-TV-Z]{4}){4}")))
			.andExpect(jsonPath("$.examTitle").value("Java basics"))
			.andExpect(jsonPath("$.candidateName").value("Test student"))
			.andExpect(jsonPath("$.percent").value(75.0))
			.andExpect(jsonPath("$.passingScore").value(70))
			.andExpect(jsonPath("$.verifyUrl").value(startsWith("http://localhost:5173/verify/PL-")))
			.andReturn().getResponse().getContentAsString();
		String code = JsonPath.read(mine, "$.code");
		mvc.perform(get("/api/my/certificates").with(student.token()))
			.andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].code").value(code));

		// Anyone with the ID, without signing in, in any case.
		mvc.perform(get("/api/certificates/{code}", code.toLowerCase()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.candidateName").value("Test student"))
			.andExpect(jsonPath("$.examTitle").value("Java basics"))
			.andExpect(jsonPath("$.teacherName").value("Test teacher"))
			.andExpect(jsonPath("$.percent").value(75.0));
		byte[] pdf = mvc.perform(get("/api/certificates/{code}/pdf", code)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();
		String printed = text(pdf);
		// (The title is letter-spaced: its letters come out one by one.)
		assertThat(printed).contains("Java basics", "This certifies that", "Test student", "with a score of 75%, above the required 70%",
				"Certificate ID " + code, "Test teacher");
		mvc.perform(get("/api/certificates/{code}", "PL-0000-0000-0000-0000")).andExpect(status().isNotFound());

		// Issued once: the same certificate afterwards, and its staff see it.
		mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token())).andExpect(jsonPath("$.code").value(code));
		String sessionId = JsonPath.read(mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andReturn().getResponse().getContentAsString(), "$.sessionId");
		mvc.perform(get("/api/sessions/{id}/certificates", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$[0].attemptId").value(attemptId)).andExpect(jsonPath("$[0].code").value(code));
		mvc.perform(get("/api/sessions/{id}/certificates", sessionId).with(person(institution(), "teacher").token()))
			.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void belowThePassingScoreThereIsNone() throws Exception {
		String attemptId = takeExam(false, true); // 1 of 4: 25 %
		mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/my/certificates").with(student.token())).andExpect(jsonPath("$").isEmpty());
		// Someone else's attempt is not found either.
		mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(person(school, "student").token())).andExpect(status().isNotFound());
	}

	@Test
	void aPassMarkChangedAfterwardsCountsForThoseWhoNowPass() throws Exception {
		String attemptId = takeExam(true, false); // 75 %
		String code = JsonPath.read(mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.code");
		setResult("{\"passingScore\": 80, \"certificate\": true}").andExpect(status().isOk());
		// Issued while 70 % passed: a certificate stays issued.
		mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token())).andExpect(jsonPath("$.code").value(code));

		Person other = person(school, "student");
		student = other;
		String second = takeExam(true, false); // 75 % < 80 %
		mvc.perform(get("/api/attempts/{id}/certificate", second).with(student.token())).andExpect(status().isNotFound());
		setResult("{\"passingScore\": 75, \"certificate\": true}").andExpect(status().isOk());
		mvc.perform(get("/api/attempts/{id}/certificate", second).with(student.token())).andExpect(status().isOk())
			.andExpect(jsonPath("$.passingScore").value(75));
	}

	@Test
	void withoutTheCertificateOptionNoneIsIssued() throws Exception {
		setResult("{\"passingScore\": 50, \"certificate\": false}").andExpect(status().isOk());
		String attemptId = takeExam(true, true);
		mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token())).andExpect(status().isNotFound());
		setResult("{\"passingScore\": null, \"certificate\": true}").andExpect(status().isBadRequest());
	}

	@Test
	void teachersDesignTheTemplate() throws Exception {
		mvc.perform(get("/api/exams/{id}/certificate-template", examId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.background").value("BUILT_IN"))
			.andExpect(jsonPath("$.pageWidth").value(842.0))
			.andExpect(jsonPath("$.saved").value(false))
			.andExpect(jsonPath("$.fields[?(@.id == 'name')].text").value(org.hamcrest.Matchers.contains("{{candidateName}}")))
			.andExpect(jsonPath("$.placeholders[?(@.key == 'certificateId')]").isNotEmpty());
		mvc.perform(get("/api/exams/{id}/certificate-template/background", examId).with(teacher.token()))
			.andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("image/png"));

		// A design made elsewhere (1600 × 1200): the page takes its proportions, the fields start centred.
		BufferedImage design = new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = design.createGraphics();
		g.setColor(new Color(0xF4F7FB));
		g.fillRect(0, 0, 1600, 1200);
		g.dispose();
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(design, "png", png);
		mvc.perform(multipart("/api/exams/{id}/certificate-template/background", examId).file(new MockMultipartFile("file", "design.png",
				"image/png", png.toByteArray())).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.background").value("image/png"))
			.andExpect(jsonPath("$.pageHeight").value(631.5))
			.andExpect(jsonPath("$.fields[0].align").value("CENTER"));

		mvc.perform(put("/api/exams/{id}/certificate-template", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fields": [
						  {"id": "name", "type": "TEXT", "text": "Awarded to {{ studentName }} for {{examTitle}}", "x": 0.1, "y": 0.4,
						   "width": 0.8, "fontSize": 30, "font": "SERIF", "bold": true, "color": "#112233", "align": "CENTER", "letterSpacing": 0},
						  {"id": "qr", "type": "QR", "x": 0.8, "y": 0.7, "width": 0.1, "fontSize": 10, "font": "SANS", "bold": false,
						   "color": "#000000", "align": "LEFT", "letterSpacing": 0}]}
						"""))
			.andExpect(status().isOk()).andExpect(jsonPath("$.fields.length()").value(2)).andExpect(jsonPath("$.saved").value(true));
		byte[] preview = mvc.perform(get("/api/exams/{id}/certificate-template/preview", examId).with(teacher.token()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(text(preview)).contains("Awarded to Amira Ben Salem for Java Fundamentals");

		// The candidate's certificate uses the saved template.
		String attemptId = takeExam(true, false);
		String code = JsonPath.read(mvc.perform(get("/api/attempts/{id}/certificate", attemptId).with(student.token()))
			.andReturn().getResponse().getContentAsString(), "$.code");
		assertThat(text(mvc.perform(get("/api/certificates/{code}/pdf", code)).andReturn().getResponse().getContentAsByteArray()))
			.contains("Awarded to Test student for Java basics");

		// Back to the built-in design.
		mvc.perform(delete("/api/exams/{id}/certificate-template/background", examId).with(teacher.token()))
			.andExpect(jsonPath("$.background").value("BUILT_IN")).andExpect(jsonPath("$.pageHeight").value(595.0));
	}

	@Test
	void onlyDesignsAreAcceptedAndOnlyTeachersMayChangeThem() throws Exception {
		mvc.perform(multipart("/api/exams/{id}/certificate-template/background", examId)
				.file(new MockMultipartFile("file", "design.png", "image/png", "<svg>not really</svg>".getBytes())).with(teacher.token()))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Not a PNG, JPEG or PDF"));
		mvc.perform(multipart("/api/exams/{id}/certificate-template/background", examId)
				.file(new MockMultipartFile("file", "design.pdf", "application/pdf", "%PDF-1.7 broken".getBytes())).with(teacher.token()))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Unreadable file"));
		mvc.perform(get("/api/exams/{id}/certificate-template", examId).with(student.token())).andExpect(status().isForbidden());
		mvc.perform(get("/api/exams/{id}/certificate-template", examId).with(person(institution(), "teacher").token()))
			.andExpect(status().isNotFound());
		mvc.perform(put("/api/exams/{id}/certificate-template", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"fields\": [{\"id\": \"x\", \"type\": \"TEXT\", \"text\": \"a\", \"x\": 2, \"y\": 0, \"width\": 0.5, \"fontSize\": 10,"
						+ " \"font\": \"SANS\", \"bold\": false, \"color\": \"red\", \"align\": \"LEFT\", \"letterSpacing\": 0}]}"))
			.andExpect(status().isBadRequest());
	}

}
