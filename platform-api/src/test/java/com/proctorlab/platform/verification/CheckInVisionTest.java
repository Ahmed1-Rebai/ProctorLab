package com.proctorlab.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.proctorlab.platform.verification.Verdicts.Issue;
import com.proctorlab.platform.verification.Verdicts.Status;

/**
 * The real models on real photos (see src/test/resources/verification/README.md). The models are downloaded once into
 * ~/.cache/proctorlab-models (about 75 MB) and checked against their SHA-256.
 */
class CheckInVisionTest {

	private static ModelStore store;

	private static CheckInVision vision;

	@BeforeAll
	static void load() {
		VerificationProperties properties = new VerificationProperties(null, null, null, null, null, null, null, null, null);
		store = new ModelStore(properties);
		vision = new CheckInVision(new FaceAnalyzer(store, properties), new ObjectDetector(store, properties), new OpenVocabularyDetector(store),
				properties);
	}

	@AfterAll
	static void close() throws Exception {
		store.close();
	}

	private static byte[] photo(String name) throws IOException {
		try (InputStream in = CheckInVisionTest.class.getResourceAsStream("/verification/" + name)) {
			return in.readAllBytes();
		}
	}

	/** The photo mirrored: a head turned one way becomes turned the other way. */
	private static byte[] mirrored(String name) throws IOException {
		BufferedImage image = Images.decode(photo(name));
		BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				out.setRGB(image.getWidth() - 1 - x, y, image.getRGB(x, y));
			}
		}
		return Images.jpeg(out);
	}

	private static List<String> codes(Verdicts.Verdict verdict) {
		return verdict.issues().stream().map(Issue::code).toList();
	}

	@Test
	void aSelfieThatTurnsBothWaysIsAliveAndGivesTheReference() throws IOException {
		var live = vision.selfie(List.of(photo("person-c-front.jpg"), photo("person-c-turned.jpg"), mirrored("person-c-turned.jpg")));
		assertThat(live.verdict().status()).as(codes(live.verdict()).toString()).isEqualTo(Status.PASSED);
		assertThat(live.embedding()).hasSize(128);

		var still = vision.selfie(List.of(photo("person-c-front.jpg"), photo("person-c-front.jpg"), photo("person-c-front.jpg")));
		assertThat(codes(still.verdict())).containsExactly("NOT_TURNED");
		assertThat(still.embedding()).isNull();
	}

	@Test
	void theDocumentMatchesItsOwnerAndNobodyElse() throws IOException {
		float[] owner = vision.selfie(List.of(photo("person-a-1.jpg"))).embedding();
		float[] other = vision.selfie(List.of(photo("person-b.jpg"))).embedding();

		var match = vision.document(photo("document-a.jpg"), owner);
		assertThat(match.status()).as(codes(match).toString()).isEqualTo(Status.PASSED);
		assertThat(match.score()).isGreaterThan(0.5);

		var mismatch = vision.document(photo("document-a.jpg"), other);
		assertThat(codes(mismatch)).containsExactly("NO_MATCH");
		assertThat(mismatch.score()).isLessThan(0.3);

		assertThat(codes(vision.document(photo("person-a-2.jpg"), owner))).as("a selfie instead of the document").containsExactly("NOT_A_DOCUMENT");
		assertThat(codes(vision.document(photo("room-empty.jpg"), owner))).containsExactly("NO_FACE_ON_DOCUMENT");
	}

	@Test
	void theFaceAtTheComputerIsTheSelfiesFace() throws IOException {
		float[] selfie = vision.selfie(List.of(photo("person-a-1.jpg"))).embedding();
		assertThat(vision.face(photo("person-a-2.jpg"), selfie).status()).isEqualTo(Status.PASSED);
		assertThat(codes(vision.face(photo("person-b.jpg"), selfie))).containsExactly("NO_MATCH");
	}

	@Test
	void theRoomShowsWhatMustGo() throws IOException {
		var empty = vision.room(photo("room-empty.jpg"), false, Map.of());
		assertThat(empty.verdict().status()).as(codes(empty.verdict()).toString()).isEqualTo(Status.PASSED);

		var phone = vision.room(photo("room-phone.jpg"), false, Map.of());
		assertThat(codes(phone.verdict())).contains("PHONE");

		// The desk: a laptop, two monitors, a phone and a notebook. One screen is the exam computer; the rest must go.
		var desk = vision.room(photo("room-desk.jpg"), true, Map.of());
		assertThat(codes(desk.verdict())).contains("SCREEN");
		assertThat(desk.verdict().status()).isEqualTo(Status.FAILED);

		var again = vision.room(photo("room-empty.jpg"), false, Map.of("NORTH", empty.fingerprint()));
		assertThat(codes(again.verdict())).containsExactly("SAME_AS_NORTH");
	}

	/** The empty room at a phone photo's size (1600 × 1200), with this object pasted small into it ({@code width} pixels wide). */
	private static byte[] roomWith(String object, int width, int x, int y) throws IOException {
		BufferedImage room = Images.scaled(Images.decode(photo("room-empty.jpg")), 1600, 1200);
		if (object != null) {
			BufferedImage thing = Images.decode(photo(object));
			java.awt.Graphics2D g = room.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(thing, x, y, width, thing.getHeight() * width / thing.getWidth(), null);
			g.dispose();
		}
		return Images.jpeg(room);
	}

	@Test
	void smallThingsAcrossTheRoomAreFoundToo() throws IOException {
		// What COCO's phone class hardly knows: a phone seen from the back (OWL-ViT finds it, in the photo's tiles). Refused,
		// or at least shown to a proctor.
		var back = vision.room(roomWith("phone-back.jpg", 120, 300, 800), false, Map.of());
		assertThat(back.verdict().status()).as(codes(back.verdict()).toString()).isNotEqualTo(Status.PASSED);
		assertThat(codes(back.verdict())).containsAnyOf("PHONE", "DEVICE");
		// A remote and a television a few percent of the photo wide.
		assertThat(codes(vision.room(roomWith("remote.jpg", 110, 700, 850), false, Map.of()).verdict())).contains("DEVICE");
		assertThat(codes(vision.room(roomWith("tv.jpg", 300, 1150, 380), false, Map.of()).verdict())).contains("SCREEN");
		// And nothing in an empty room of that size.
		var empty = vision.room(roomWith(null, 0, 0, 0), false, Map.of());
		assertThat(empty.verdict().status()).as(codes(empty.verdict()).toString()).isEqualTo(Status.PASSED);
	}

	@Test
	void whatIsNotAPhotoIsRefused() {
		assertThat(codes(vision.document("not an image".getBytes(), new float[128]))).containsExactly("NOT_A_PHOTO");
	}

}
