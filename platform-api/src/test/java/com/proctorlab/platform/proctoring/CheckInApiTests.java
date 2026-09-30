package com.proctorlab.platform.proctoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.SecureClientTestSupport;

class CheckInApiTests extends SecureClientTestSupport {

	private String school;

	private Person teacher;

	private Person student;

	private String sessionId;

	private String questionId;

	private String token;

	private String attemptId;

	/** A 30-minute Secure Client exam in a 2-hour session, started by the student. */
	@BeforeEach
	void startedInTheSecureClient() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		String examId = createExam(teacher, 30, "SECURE_CLIENT");
		questionId = addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();
		sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		token = clientToken(student, sessionId);
		attemptId = startInSecureClient(token, accessCode(teacher, sessionId));
	}

	@Test
	void theExamWaitsForTheCheckInAndItsTimeStartsAtApproval() throws Exception {
		attempt().andExpect(jsonPath("$.status").value("CHECKING_IN")).andExpect(jsonPath("$.deadline").doesNotExist());
		answer().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Check-in not approved"));
		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$[0].status").value("CHECKING_IN"));

		submitCheckIn(token, attemptId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
		clock.advance(Duration.ofMinutes(10)); // the proctor takes a while: the candidate loses no time
		approve().andExpect(status().isOk());

		Instant approvedAt = clock.instant();
		attempt()
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.startedAt").value(approvedAt.toString()))
			.andExpect(jsonPath("$.deadline").value(approvedAt.plus(Duration.ofMinutes(30)).toString()));
		answer().andExpect(status().isNoContent());
		asClient(token, get("/api/attempts/{id}/checkin", attemptId))
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.calibration.points.length()").value(5));
	}

	@Test
	void theProctorComparesThePhotos() throws Exception {
		submitCheckIn(token, attemptId).andExpect(status().isOk());
		String list = mvc.perform(get("/api/sessions/{id}/checkins", sessionId).with(person(school, "proctor").token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].attemptId").value(attemptId))
			.andExpect(jsonPath("$[0].email").value(student.email()))
			.andExpect(jsonPath("$[0].status").value("PENDING"))
			.andReturn().getResponse().getContentAsString();
		assertThat(download(JsonPath.read(list, "$[0].selfieUrl"))).isEqualTo(fakeJpeg(1500));
		assertThat(download(JsonPath.read(list, "$[0].idCardUrl"))).isEqualTo(fakeJpeg(1500));
	}

	@Test
	void aRejectedCheckInIsDoneAgain() throws Exception {
		submitCheckIn(token, attemptId).andExpect(status().isOk());
		mvc.perform(post("/api/attempts/{id}/checkin/reject", attemptId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"The ID photo is blurred.\"}"))
			.andExpect(status().isOk());
		asClient(token, get("/api/attempts/{id}/checkin", attemptId))
			.andExpect(jsonPath("$.status").value("REJECTED"))
			.andExpect(jsonPath("$.rejectReason").value("The ID photo is blurred."));
		approve().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Already reviewed"));

		submitCheckIn(token, attemptId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.rejectReason").doesNotExist());
		approve().andExpect(status().isOk());
		submitCheckIn(token, attemptId).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Already approved"));
	}

	@Test
	void theCheckInNeedsTheRightPhotosAndAFullCalibration() throws Exception {
		asClient(token, post("/api/attempts/{id}/monitoring", attemptId)).andExpect(status().isOk());
		String eventPhoto = uploadPhoto(token, attemptId, null);
		String selfie = uploadPhoto(token, attemptId, "SELFIE");
		checkIn(eventPhoto, selfie, CALIBRATION).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail", containsString("selfie")));
		checkIn(selfie, selfie, CALIBRATION).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail", containsString("ID photo")));
		String idCard = uploadPhoto(token, attemptId, "ID_CARD");
		String fourPoints = CALIBRATION.replaceFirst("\\{\"target\": \"CENTER\"[^}]*},", "");
		checkIn(selfie, idCard, fourPoints).andExpect(status().isBadRequest());
		String twiceTheCentre = CALIBRATION.replace("TOP_LEFT", "CENTER");
		checkIn(selfie, idCard, twiceTheCentre).andExpect(status().isBadRequest());
		checkIn(selfie, idCard, CALIBRATION).andExpect(status().isOk());
	}

	@Test
	void onlyStaffOfTheInstitutionReview() throws Exception {
		submitCheckIn(token, attemptId).andExpect(status().isOk());
		mvc.perform(get("/api/sessions/{id}/checkins", sessionId).with(student.token())).andExpect(status().isForbidden());
		mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(student.token())).andExpect(status().isForbidden());
		asClient(token, post("/api/attempts/{id}/checkin/approve", attemptId)).andExpect(status().isForbidden());
		Person outsider = person(institution(), "teacher");
		mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/sessions/{id}/checkins", sessionId).with(outsider.token()))
			.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void noExamStartsAfterTheSessionEnds() throws Exception {
		submitCheckIn(token, attemptId).andExpect(status().isOk());
		clock.advance(Duration.ofHours(3));
		approve().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Session closed"));
	}

	private ResultActions checkIn(String selfie, String idCard, String calibration) throws Exception {
		return asClient(token, put("/api/attempts/{id}/checkin", attemptId).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"consentVersion": "2026-11", "selfieEvidenceId": "%s", "idCardEvidenceId": "%s", "calibration": %s}
					""".formatted(selfie, idCard, calibration)));
	}

	private ResultActions approve() throws Exception {
		return mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(teacher.token()));
	}

	private ResultActions attempt() throws Exception {
		return asClient(token, get("/api/attempts/{id}", attemptId));
	}

	private ResultActions answer() throws Exception {
		return asClient(token, put("/api/attempts/{id}/answers/{itemId}", attemptId, questionId)
			.contentType(MediaType.APPLICATION_JSON).content("{\"selected\": [\"b\"]}"));
	}

}
