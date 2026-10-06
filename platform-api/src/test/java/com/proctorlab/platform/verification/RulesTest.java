package com.proctorlab.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.proctorlab.platform.verification.FaceAnalyzer.Face;
import com.proctorlab.platform.verification.ObjectDetector.Detection;
import com.proctorlab.platform.verification.Verdicts.Issue;
import com.proctorlab.platform.verification.Verdicts.Issues;
import com.proctorlab.platform.verification.Verdicts.Status;

class RulesTest {

	private static final VerificationProperties PROPERTIES = new VerificationProperties(null, null, null, null, null, null, null, null, null);

	/** A face of the given width whose nose is {@code turn} eye distances off the middle of the eyes. */
	private static Face face(float width, double turn) {
		float eyes = width * 0.4f;
		float left = 100;
		float nose = (float) (left + eyes / 2 + turn * eyes);
		return new Face(80, 50, width, width * 1.2f, 0.95f, new float[] { left, 120, left + eyes, 120, nose, 150, left + 5, 180, left + eyes - 5, 180 });
	}

	private static List<String> codes(Issues issues) {
		return issues.list().stream().map(Issue::code).toList();
	}

	@Test
	void aLiveSelfieFacesTheCameraThenTurnsToBothSides() {
		Issues ok = new Issues();
		Rules.liveness(List.of(List.of(face(300, 0.02)), List.of(face(300, -0.4)), List.of(face(300, 0.35))), List.of(1000, 1000, 1000), ok);
		assertThat(ok.list()).isEmpty();

		Issues sameSide = new Issues();
		Rules.liveness(List.of(List.of(face(300, 0)), List.of(face(300, 0.4)), List.of(face(300, 0.3))), List.of(1000, 1000, 1000), sameSide);
		assertThat(codes(sameSide)).containsExactly("NOT_TURNED");

		Issues still = new Issues();
		Rules.liveness(List.of(List.of(face(300, 0)), List.of(face(300, 0.05)), List.of(face(300, -0.05))), List.of(1000, 1000, 1000), still);
		assertThat(codes(still)).containsExactly("NOT_TURNED");
	}

	@Test
	void aSelfieNeedsOneFaceCloseAndStraight() {
		Issues none = new Issues();
		Rules.liveness(List.of(List.of()), List.of(1000), none);
		assertThat(codes(none)).containsExactly("NO_FACE");

		Issues two = new Issues();
		Rules.liveness(List.of(List.of(face(300, 0), face(200, 0))), List.of(1000), two);
		assertThat(codes(two)).containsExactly("SEVERAL_FACES");

		Issues far = new Issues();
		Rules.liveness(List.of(List.of(face(100, 0.4))), List.of(1000), far);
		assertThat(codes(far)).containsExactly("TOO_FAR", "LOOK_STRAIGHT");
	}

	@Test
	void theDocumentMustShowAFaceThatIsNotTheCandidatesOwn() {
		Issues none = new Issues();
		assertThat(Rules.document(List.of(), 1000, none)).isNull();
		assertThat(codes(none)).containsExactly("NO_FACE_ON_DOCUMENT");

		Issues selfie = new Issues();
		assertThat(Rules.document(List.of(face(500, 0)), 1000, selfie)).isNull();
		assertThat(codes(selfie)).containsExactly("NOT_A_DOCUMENT");

		Issues card = new Issues();
		assertThat(Rules.document(List.of(face(90, 0), face(30, 0)), 1000, card)).isNotNull();
		assertThat(card.list()).isEmpty();
	}

	@Test
	void facesMatchAboveTheThresholdAndAProctorDecidesJustBelowIt() {
		Issues same = new Issues();
		Rules.match(0.6, PROPERTIES, "on your document", same);
		assertThat(same.list()).isEmpty();
		Issues unsure = new Issues();
		Rules.match(0.31, PROPERTIES, "on your document", unsure);
		assertThat(unsure.list()).extracting(Issue::status).containsExactly(Status.REVIEW);
		Issues other = new Issues();
		Rules.match(0.12, PROPERTIES, "on your document", other);
		assertThat(other.list()).extracting(Issue::code).containsExactly("NO_MATCH");
	}

	private static Detection d(String label, double score) {
		return new Detection(label, (float) score, 10, 10, 100, 80);
	}

	@Test
	void aRoomSideMustBeFreeOfPeoplePhonesScreensAndBooks() {
		Issues empty = new Issues();
		Rules.room(List.of(d("bed", 0.9), d("chair", 0.8)), 640, 480, false, empty);
		assertThat(empty.list()).isEmpty();

		Issues busy = new Issues();
		Rules.room(List.of(d("person", 0.9), d("cell phone", 0.8), d("book", 0.7), d("tv", 0.9)), 640, 480, false, busy);
		assertThat(codes(busy)).containsExactly("PERSON", "PHONE", "BOOKS_OR_NOTES", "SCREEN");
		assertThat(busy.list()).allMatch(i -> i.status() == Status.FAILED && !i.boxes().isEmpty());
		assertThat(busy.list().getFirst().boxes().getFirst().x()).isEqualTo(10.0 / 640);
	}

	@Test
	void theDeskMayShowTheExamComputerButNotASecondScreen() {
		Issues one = new Issues();
		Rules.room(List.of(d("laptop", 0.9), d("keyboard", 0.8)), 640, 480, true, one);
		assertThat(one.list()).isEmpty();

		Issues two = new Issues();
		Rules.room(List.of(new Detection("tv", 0.9f, 0, 0, 300, 200), d("laptop", 0.85)), 640, 480, true, two);
		assertThat(codes(two)).containsExactly("SCREEN");
	}

	@Test
	void anUncertainObjectGoesToAProctor() {
		Issues issues = new Issues();
		Rules.room(List.of(d("cell phone", 0.5)), 640, 480, false, issues);
		assertThat(issues.list()).extracting(Issue::status).containsExactly(Status.REVIEW);
	}

	@Test
	void theSameSideTwiceIsRefused() {
		Issues issues = new Issues();
		Rules.notRepeated(0b1010_1111L, Map.of("NORTH", 0b1010_1110L, "EAST", ~0b1010_1111L), issues);
		assertThat(codes(issues)).containsExactly("SAME_AS_NORTH");
	}

	@Test
	void darkOrBlurryPhotosAreTakenAgain() {
		Issues dark = new Issues();
		Rules.quality(new Images.Quality(20, 500, 0), PROPERTIES, dark);
		assertThat(codes(dark)).containsExactly("TOO_DARK");
		Issues blurry = new Issues();
		Rules.quality(new Images.Quality(120, 5, 0), PROPERTIES, blurry);
		assertThat(codes(blurry)).containsExactly("BLURRY");
	}

}
