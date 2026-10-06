package com.proctorlab.platform.verification;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OrtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.proctorlab.platform.verification.FaceAnalyzer.Face;
import com.proctorlab.platform.verification.Verdicts.Issues;
import com.proctorlab.platform.verification.Verdicts.Status;
import com.proctorlab.platform.verification.Verdicts.Verdict;

/**
 * The check-in's computer vision, for the proctoring module: the live selfie, the identity document, each side of the room,
 * and the face at the computer. A photo that cannot be analysed (the models unavailable) is never held against the candidate:
 * it goes to a proctor (REVIEW).
 */
@Service
public class CheckInVision {

	private static final Logger log = LoggerFactory.getLogger(CheckInVision.class);

	private final FaceAnalyzer faces;

	private final ObjectDetector objects;

	private final OpenVocabularyDetector openVocabulary;

	private final VerificationProperties properties;

	CheckInVision(FaceAnalyzer faces, ObjectDetector objects, OpenVocabularyDetector openVocabulary, VerificationProperties properties) {
		this.openVocabulary = openVocabulary;
		this.faces = faces;
		this.objects = objects;
		this.properties = properties;
	}

	/** The selfie's verdict and, when a face was found facing the camera, its description to compare other photos with. */
	public record SelfieAnalysis(Verdict verdict, float[] embedding) {
	}

	/** The room side's verdict and its fingerprint, to notice the same side sent twice. */
	public record RoomAnalysis(Verdict verdict, long fingerprint) {
	}

	/** Three frames: facing the camera, then the head turned to one side, then to the other. */
	public SelfieAnalysis selfie(List<byte[]> frames) {
		Issues issues = new Issues();
		try {
			List<List<Face>> found = new ArrayList<>();
			List<Integer> widths = new ArrayList<>();
			BufferedImage front = null;
			for (byte[] frame : frames) {
				BufferedImage image = decode(frame, issues);
				if (image == null) {
					return new SelfieAnalysis(Verdict.of(issues.list(), null), null);
				}
				if (front == null) {
					front = image;
					Rules.quality(Images.quality(image), properties, issues);
				}
				found.add(faces.detect(image));
				widths.add(image.getWidth());
			}
			Rules.liveness(found, widths, issues);
			if (issues.failed()) {
				return new SelfieAnalysis(Verdict.of(issues.list(), null), null);
			}
			float[] reference = faces.embed(front, found.getFirst().getFirst());
			// The turned frames must show the same person as the front one (no swapping people between prompts).
			double lowest = 1;
			for (int i = 1; i < frames.size(); i++) {
				BufferedImage image = Images.decode(frames.get(i));
				lowest = Math.min(lowest, FaceAnalyzer.similarity(reference, faces.embed(image, found.get(i).getFirst())));
			}
			if (frames.size() > 1 && lowest < properties.faceMatchReview()) {
				issues.add("NOT_THE_SAME_PERSON", Status.FAILED, "The photos do not all show the same person. Take the selfie again, alone.");
			}
			return new SelfieAnalysis(Verdict.of(issues.list(), frames.size() > 1 ? lowest : null), issues.failed() ? null : reference);
		}
		catch (OrtException | IOException | RuntimeException e) {
			return new SelfieAnalysis(unavailable(e), null);
		}
	}

	/** A photo of the identity document, compared with the selfie. */
	public Verdict document(byte[] photo, float[] selfie) {
		Issues issues = new Issues();
		try {
			BufferedImage image = decode(photo, issues);
			if (image == null) {
				return Verdict.of(issues.list(), null);
			}
			Rules.quality(Images.quality(image), properties, issues);
			if (issues.failed()) {
				return Verdict.of(issues.list(), null);
			}
			Face face = Rules.document(faces.detect(image), image.getWidth(), issues);
			if (face == null) {
				return Verdict.of(issues.list(), null);
			}
			double similarity = FaceAnalyzer.similarity(selfie, faces.embed(image, face));
			Rules.match(similarity, properties, "on your document", issues);
			return Verdict.of(issues.list(), similarity);
		}
		catch (OrtException | RuntimeException e) {
			return unavailable(e);
		}
	}

	/** One side of the room. {@code deskSide}: the side with the exam computer, whose screen is expected. */
	public RoomAnalysis room(byte[] photo, boolean deskSide, Map<String, Long> otherSides) {
		Issues issues = new Issues();
		try {
			BufferedImage image = decode(photo, issues);
			if (image == null) {
				return new RoomAnalysis(Verdict.of(issues.list(), null), 0);
			}
			Images.Quality quality = Images.quality(image);
			Rules.quality(quality, properties, issues);
			Rules.notRepeated(quality.hash(), otherSides, issues);
			if (!issues.failed()) {
				// YOLOX for COCO's classes, OWL-ViT for what they miss (the back of a phone, a small remote); one box per object.
				List<ObjectDetector.Detection> found = new ArrayList<>(objects.detect(image));
				found.addAll(openVocabulary.detect(image));
				Rules.room(ObjectDetector.suppress(found, 0.45), image.getWidth(), image.getHeight(), deskSide, issues);
			}
			return new RoomAnalysis(Verdict.of(issues.list(), null), quality.hash());
		}
		catch (OrtException | RuntimeException e) {
			return new RoomAnalysis(unavailable(e), 0);
		}
	}

	/** A webcam photo of the person at the computer, compared with the selfie taken on the phone. */
	public Verdict face(byte[] photo, float[] selfie) {
		Issues issues = new Issues();
		try {
			BufferedImage image = decode(photo, issues);
			if (image == null) {
				return Verdict.of(issues.list(), null);
			}
			List<Face> found = faces.detect(image);
			if (found.isEmpty()) {
				issues.add("NO_FACE", Status.FAILED, "We cannot see your face. Sit in front of the camera, in good light.");
				return Verdict.of(issues.list(), null);
			}
			if (found.size() > 1) {
				issues.add("SEVERAL_FACES", Status.FAILED, "Someone else is in front of the camera. You must be alone.");
				return Verdict.of(issues.list(), null);
			}
			double similarity = FaceAnalyzer.similarity(selfie, faces.embed(image, found.getFirst()));
			Rules.match(similarity, properties, "at the computer", issues);
			return Verdict.of(issues.list(), similarity);
		}
		catch (OrtException | RuntimeException e) {
			return unavailable(e);
		}
	}

	private static BufferedImage decode(byte[] photo, Issues issues) {
		try {
			return Images.decode(photo);
		}
		catch (IOException e) {
			issues.add("NOT_A_PHOTO", Status.FAILED, "This file is not a photo we can read. Take the photo again.");
			return null;
		}
	}

	private static Verdict unavailable(Exception e) {
		log.warn("A check-in photo could not be analysed: {}", e.toString());
		return Verdict.of(List.of(Verdicts.Issue.of("NOT_ANALYSED", Status.REVIEW,
				"This photo could not be checked automatically. A proctor will look at it.")), null);
	}

}
