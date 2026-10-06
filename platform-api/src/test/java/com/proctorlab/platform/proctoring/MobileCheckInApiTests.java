package com.proctorlab.platform.proctoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.SecureClientTestSupport;

/**
 * The check-in on the candidate's phone, with the real models on real photos (see src/test/resources/verification/README.md):
 * pairing, what a phone token may do, each check's verdict and retakes, and how the check-in ends for each exam setting.
 */
class MobileCheckInApiTests extends SecureClientTestSupport {

	private String school;

	private Person teacher;

	private Person student;

	private String sessionId;

	private String token;

	private String attemptId;

	@BeforeEach
	void bucket() throws InterruptedException {
		waitForBucket();
	}

	/** A Secure Client exam with this check-in setting ("null": the default), started by the student. */
	private void startedInTheSecureClient(String checkIn) throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		String examId = idOf(mvc.perform(post("/api/exams").with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Java basics", "durationMinutes": 30, "securityLevel": "SECURE_CLIENT", "checkIn": %s}
						""".formatted(checkIn)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();
		sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		token = clientToken(student, sessionId);
		attemptId = startInSecureClient(token, accessCode(teacher, sessionId));
	}

	@Test
	void anExamAsksForTheRoomAndAProctorUnlessTheTeacherChoosesOtherwise() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		String examId = createExam(teacher, 30, "SECURE_CLIENT");
		mvc.perform(get("/api/exams/{id}", examId).with(teacher.token()))
			.andExpect(jsonPath("$.checkIn.approval").value("PROCTOR"))
			.andExpect(jsonPath("$.checkIn.roomScan").value(true));
		mvc.perform(put("/api/exams/{id}", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Java basics", "durationMinutes": 30, "securityLevel": "SECURE_CLIENT",
						 "checkIn": {"approval": "AUTOMATIC", "roomScan": false}}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.checkIn.approval").value("AUTOMATIC"))
			.andExpect(jsonPath("$.checkIn.roomScan").value(false));
	}

	@Test
	void aPhonePairsOnceWithTheCodeOrTheLink() throws Exception {
		startedInTheSecureClient("null");
		String pairing = pair();
		String code = JsonPath.read(pairing, "$.code");
		assertThat(code).matches("[0-9A-Z]{4}-[0-9A-Z]{4}");
		assertThat((String) JsonPath.read(pairing, "$.url")).startsWith("https://localhost:8443/checkin/");

		// Typed in lower case, without the dash: still the code.
		open("{\"code\": \"%s\"}".formatted(code.replace("-", "").toLowerCase())).andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isString());
		open("{\"code\": \"%s\"}".formatted(code)).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value(startsWith("This code was already used")));
		asClient(token, get("/api/attempts/{id}/checkin/progress", attemptId))
			.andExpect(jsonPath("$.paired").value(true)).andExpect(jsonPath("$.ready").value(false));

		String url = JsonPath.read(pair(), "$.url");
		open("{\"token\": \"%s\"}".formatted(url.substring(url.lastIndexOf('/') + 1))).andExpect(status().isOk());

		String late = JsonPath.read(pair(), "$.code");
		clock.advance(Duration.ofMinutes(16));
		open("{\"code\": \"%s\"}".formatted(late)).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value(startsWith("This code has expired")));
		open("{\"code\": \"0000-0000\"}").andExpect(status().isUnauthorized());
		open("{\"code\": \"1234-5678\", \"token\": \"abc\"}").andExpect(status().isBadRequest());
	}

	@Test
	void aPhoneTokenOpensTheCheckInAndNothingElse() throws Exception {
		startedInTheSecureClient("null");
		String phone = phoneToken();
		asClient(phone, get("/api/mobile-checkin/state")).andExpect(status().isOk())
			.andExpect(jsonPath("$.candidateName").value("Test student"))
			.andExpect(jsonPath("$.examTitle").value("Java basics"))
			.andExpect(jsonPath("$.progress.required").value(hasItem("ROOM_DESK")));

		asClient(phone, get("/api/attempts/{id}", attemptId)).andExpect(status().isForbidden());
		asClient(phone, get("/api/attempts/{id}/checkin/progress", attemptId)).andExpect(status().isForbidden());
		asClient(phone, post("/api/attempts/{id}/checkin/mobile", attemptId)).andExpect(status().isForbidden());
		asClient(phone, get("/api/me")).andExpect(status().isForbidden());
		// And the other way round: neither the computer nor the web app can answer for the phone.
		asClient(token, get("/api/mobile-checkin/state")).andExpect(status().isForbidden());
		mvc.perform(get("/api/mobile-checkin/state").with(student.token())).andExpect(status().isForbidden());
	}

	@Test
	void everyCheckPassesAndTheExamStartsByItself() throws Exception {
		startedInTheSecureClient("{\"approval\": \"AUTOMATIC\", \"roomScan\": false}");
		String phone = phoneToken();

		asClient(phone, upload(multipart("/api/mobile-checkin/selfie"), "frames", photo("person-c-front.jpg")))
			.andExpect(status().isBadRequest());
		document(phone, "PASSPORT", card("person-c-front.jpg"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Selfie first"));

		asClient(phone, selfie()).andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("SELFIE")).andExpect(jsonPath("$.status").value("PASSED"));
		document(phone, "PASSPORT", card("person-c-front.jpg")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PASSED"))
			.andExpect(jsonPath("$.details.documentType").value("PASSPORT"));
		room(phone, "NORTH", photo("room-empty.jpg"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("No room scan"));
		asClient(phone, post("/api/mobile-checkin/finish")).andExpect(status().isOk())
			.andExpect(jsonPath("$.progress.phoneFinished").value(true));

		complete().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Face not checked"));
		deskFace(photo("person-b.jpg")).andExpect(jsonPath("$.status").value("FAILED"))
			.andExpect(jsonPath("$.issues[0].code").value("NO_MATCH")).andExpect(jsonPath("$.triesLeft").value(2));
		complete().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Face not checked"));
		deskFace(photo("person-c-turned.jpg")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PASSED"));

		complete().andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.decidedBy").value("AUTOMATIC"));
		asClient(token, get("/api/attempts/{id}", attemptId))
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.startedAt").value(clock.instant().toString()));
		asClient(phone, selfie()).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Check-in over"));
	}

	@Test
	void aCheckThatStaysUncertainGoesToAProctorEvenWhenAutomatic() throws Exception {
		startedInTheSecureClient("{\"approval\": \"AUTOMATIC\", \"roomScan\": false}");
		String phone = phoneToken();
		asClient(phone, selfie()).andExpect(jsonPath("$.status").value("PASSED"));
		// Someone else's document: refused twice, then kept for a proctor rather than blocking the candidate.
		for (int i = 1; i <= 3; i++) {
			ResultActions result = document(phone, "NATIONAL_ID", photo("document-a.jpg")).andExpect(jsonPath("$.tries").value(i));
			if (i < 3) {
				result.andExpect(jsonPath("$.status").value("FAILED")).andExpect(jsonPath("$.issues[0].code").value("NO_MATCH"))
					.andExpect(jsonPath("$.triesLeft").value(3 - i));
			}
			else {
				result.andExpect(jsonPath("$.status").value("REVIEW"))
					.andExpect(jsonPath("$.issues[*].code").value(hasItem("TRIES_USED")));
			}
		}
		deskFace(photo("person-c-turned.jpg")).andExpect(jsonPath("$.status").value("PASSED"));

		complete().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
		asClient(token, get("/api/attempts/{id}", attemptId)).andExpect(jsonPath("$.status").value("CHECKING_IN"));
	}

	@Test
	void theRoomIsScannedSideBySideAndAProctorSeesEverything() throws Exception {
		startedInTheSecureClient("null");
		String phone = phoneToken();
		asClient(phone, selfie()).andExpect(jsonPath("$.status").value("PASSED"));
		document(phone, "STUDENT_CARD", card("person-c-front.jpg")).andExpect(jsonPath("$.status").value("PASSED"));

		room(phone, "NORTH", photo("room-empty.jpg")).andExpect(jsonPath("$.status").value("PASSED"))
			.andExpect(jsonPath("$.details.heading").value(12));
		room(phone, "SOUTH", photo("room-empty.jpg")).andExpect(jsonPath("$.status").value("FAILED"))
			.andExpect(jsonPath("$.issues[0].code").value("SAME_AS_NORTH"));
		room(phone, "SOUTH", wall(1)).andExpect(jsonPath("$.status").value("PASSED")).andExpect(jsonPath("$.tries").value(2));
		room(phone, "EAST", photo("room-phone.jpg")).andExpect(jsonPath("$.status").value("FAILED"))
			.andExpect(jsonPath("$.issues[*].code").value(hasItem("PHONE")));
		asClient(phone, post("/api/mobile-checkin/finish")).andExpect(status().isConflict());
		// The proctor's dashboard follows the phone: connected, four checks done, one to take again.
		mvc.perform(get("/api/sessions/{id}/monitor", sessionId).with(person(school, "proctor").token()))
			.andExpect(jsonPath("$.seats[0].status").value("CHECKING_IN"))
			.andExpect(jsonPath("$.seats[0].phone.paired").value(true))
			.andExpect(jsonPath("$.seats[0].phone.finished").value(false))
			.andExpect(jsonPath("$.seats[0].phone.done").value(4))
			.andExpect(jsonPath("$.seats[0].phone.toRetake").value(1));
		room(phone, "EAST", wall(2)).andExpect(jsonPath("$.status").value("PASSED"));
		room(phone, "WEST", wall(3)).andExpect(jsonPath("$.status").value("PASSED"));
		room(phone, "DESK", wall(4)).andExpect(jsonPath("$.status").value("PASSED"));
		asClient(phone, post("/api/mobile-checkin/finish")).andExpect(status().isOk());
		deskFace(photo("person-c-turned.jpg")).andExpect(jsonPath("$.status").value("PASSED"));

		complete().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
		String list = mvc.perform(get("/api/sessions/{id}/checkins", sessionId).with(person(school, "proctor").token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].decidedBy").value("PROCTOR"))
			.andExpect(jsonPath("$[0].progress.ready").value(true))
			.andExpect(jsonPath("$[0].progress.checks.length()").value(8))
			.andReturn().getResponse().getContentAsString();
		List<String> selfies = JsonPath.read(list, "$[0].progress.checks[?(@.kind == 'SELFIE')].photoUrls[0]");
		assertThat(download(selfies.getFirst())).isEqualTo(photo("person-c-front.jpg"));
		assertThat(download(JsonPath.read(list, "$[0].idCardUrl"))).isEqualTo(card("person-c-front.jpg"));

		mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(teacher.token())).andExpect(status().isOk());
		asClient(token, get("/api/attempts/{id}", attemptId)).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
	}

	@Test
	void aRejectedCheckInIsDoneAgainOnThePhone() throws Exception {
		startedInTheSecureClient("{\"approval\": \"PROCTOR\", \"roomScan\": false}");
		String phone = phoneToken();
		asClient(phone, selfie()).andExpect(jsonPath("$.status").value("PASSED"));
		document(phone, "PASSPORT", card("person-c-front.jpg")).andExpect(jsonPath("$.status").value("PASSED"));
		deskFace(photo("person-c-turned.jpg")).andExpect(jsonPath("$.status").value("PASSED"));
		complete().andExpect(jsonPath("$.status").value("PENDING"));

		mvc.perform(post("/api/attempts/{id}/checkin/reject", attemptId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"Your document is hidden by your fingers.\"}"))
			.andExpect(status().isOk());
		asClient(token, get("/api/attempts/{id}/checkin/progress", attemptId))
			.andExpect(jsonPath("$.paired").value(false))
			.andExpect(jsonPath("$.checks").isEmpty());
		asClient(phone, get("/api/mobile-checkin/state")).andExpect(jsonPath("$.progress.ready").value(false));
		complete().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Phone check-in not finished"));

		String again = phoneToken();
		asClient(again, selfie()).andExpect(jsonPath("$.status").value("PASSED")).andExpect(jsonPath("$.tries").value(1));
	}

	@Test
	void withoutAPhoneTheWebcamPhotosAreAnalysedForTheProctor() throws Exception {
		startedInTheSecureClient("{\"approval\": \"AUTOMATIC\", \"roomScan\": true}");
		submitCheckIn(token, attemptId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
		mvc.perform(get("/api/sessions/{id}/checkins", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$[0].progress.checks[0].kind").value("SELFIE"))
			.andExpect(jsonPath("$[0].progress.checks[0].details.source").value("COMPUTER"));
	}

	// ── Steps ──────────────────────────────────────────────────────────

	private String pair() throws Exception {
		return asClient(token, post("/api/attempts/{id}/checkin/mobile", attemptId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value(matchesPattern(".{4}-.{4}")))
			.andReturn().getResponse().getContentAsString();
	}

	private ResultActions open(String body) throws Exception {
		return mvc.perform(post("/api/mobile-checkin/sessions").contentType(MediaType.APPLICATION_JSON).content(body)
			.header("User-Agent", "Mozilla/5.0 (iPhone)"));
	}

	private String phoneToken() throws Exception {
		return JsonPath.read(open("{\"code\": \"%s\"}".formatted((String) JsonPath.read(pair(), "$.code")))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
	}

	private static MockMultipartHttpServletRequestBuilder upload(MockMultipartHttpServletRequestBuilder request, String part, byte[] photo) {
		return request.file(new MockMultipartFile(part, "photo.jpg", "image/jpeg", photo));
	}

	/** Facing the camera, then the head turned one way and the other. */
	private static MockMultipartHttpServletRequestBuilder selfie() throws IOException {
		return multipart("/api/mobile-checkin/selfie")
			.file(new MockMultipartFile("frames", "front.jpg", "image/jpeg", photo("person-c-front.jpg")))
			.file(new MockMultipartFile("frames", "left.jpg", "image/jpeg", photo("person-c-turned.jpg")))
			.file(new MockMultipartFile("frames", "right.jpg", "image/jpeg", mirrored("person-c-turned.jpg")));
	}

	private ResultActions document(String phone, String type, byte[] photo) throws Exception {
		return asClient(phone, upload(multipart("/api/mobile-checkin/document"), "photo", photo).param("type", type));
	}

	private ResultActions room(String phone, String side, byte[] photo) throws Exception {
		return asClient(phone, upload(multipart("/api/mobile-checkin/room/{side}", side), "photo", photo).param("heading", "12.4"));
	}

	private ResultActions deskFace(byte[] photo) throws Exception {
		return asClient(token, upload(multipart("/api/attempts/{id}/checkin/desk-face", attemptId), "photo", photo));
	}

	/** Consent and calibration, without photos: the phone took them. */
	private ResultActions complete() throws Exception {
		return asClient(token, put("/api/attempts/{id}/checkin", attemptId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"consentVersion\": \"2026-11\", \"calibration\": %s}".formatted(CALIBRATION)));
	}

	// ── Photos ─────────────────────────────────────────────────────────

	private static byte[] photo(String name) throws IOException {
		try (InputStream in = MobileCheckInApiTests.class.getResourceAsStream("/verification/" + name)) {
			return in.readAllBytes();
		}
	}

	private static BufferedImage image(String name) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(photo(name)));
	}

	private static byte[] jpeg(BufferedImage image) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "jpg", out);
		return out.toByteArray();
	}

	private static byte[] mirrored(String name) throws IOException {
		BufferedImage image = image(name);
		BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(image, image.getWidth(), 0, -image.getWidth(), image.getHeight(), null);
		g.dispose();
		return jpeg(out);
	}

	/** A made-up identity card with this portrait on it (not a real document). */
	private static byte[] card(String portrait) throws IOException {
		BufferedImage card = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = card.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(0xE8EEF4));
		g.fillRect(0, 0, 640, 400);
		g.setColor(new Color(0x1F3A5F));
		g.fillRect(0, 0, 640, 56);
		g.setColor(Color.WHITE);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
		g.drawString("SPECIMEN IDENTITY CARD", 24, 38);
		BufferedImage face = image(portrait);
		int width = 170;
		int height = Math.min(290, face.getHeight() * width / face.getWidth());
		g.drawImage(face, 32, 80, 32 + width, 80 + height, 0, 0, face.getWidth(), height * face.getWidth() / width, null);
		g.setColor(new Color(0x26323F));
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20));
		String[] lines = { "Surname: SPECIMEN", "Given names: TEST", "Born: 01.01.2000", "No: X0000000" };
		for (int i = 0; i < lines.length; i++) {
			g.drawString(lines[i], 240, 120 + i * 44);
		}
		g.dispose();
		return jpeg(card);
	}

	/** A plain, textured wall: sharp, lit, nothing on it, and different for every seed. */
	private static byte[] wall(int seed) throws IOException {
		Random random = new Random(seed);
		BufferedImage wall = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = wall.createGraphics();
		for (int y = 0; y < 480; y += 16) {
			for (int x = 0; x < 640; x += 16) {
				int grey = 90 + random.nextInt(130);
				g.setColor(new Color(grey, grey, Math.min(255, grey + 10)));
				g.fillRect(x, y, 16, 16);
			}
		}
		g.dispose();
		return jpeg(wall);
	}

}
