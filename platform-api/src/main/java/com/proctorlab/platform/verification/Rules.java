package com.proctorlab.platform.verification;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.proctorlab.platform.verification.FaceAnalyzer.Face;
import com.proctorlab.platform.verification.ObjectDetector.Detection;
import com.proctorlab.platform.verification.Verdicts.Box;
import com.proctorlab.platform.verification.Verdicts.Issue;
import com.proctorlab.platform.verification.Verdicts.Issues;
import com.proctorlab.platform.verification.Verdicts.Status;

/**
 * The rules of the check-in, separate from the models so that they can be tested on made-up detections. Every message says
 * what to do, in the candidate's words.
 */
final class Rules {

	private Rules() {
	}

	/** A face facing the camera: the nose within this many eye distances of the middle. */
	static final double STRAIGHT = 0.2;

	/** A head turned on purpose (liveness): at least this far, on each side. */
	static final double TURNED = 0.25;

	/** A selfie's face takes at least this share of the photo's width (closer than arm's length). */
	static final double SELFIE_SIZE = 0.16;

	/** A face taking more of the document photo than this is the person, not the document. */
	static final double DOCUMENT_MAX_SIZE = 0.35;

	/** Two room photos whose difference hashes differ in fewer bits than this show the same thing. */
	static final int SAME_SCENE = 10;

	/** Objects up to this confidence go to a proctor instead of failing the side. */
	static final double SURE = 0.6;

	static void quality(Images.Quality quality, VerificationProperties properties, Issues issues) {
		if (quality.luminance() < properties.minLuminance()) {
			issues.add("TOO_DARK", Status.FAILED, "The photo is too dark. Turn on a light or face a window, then take it again.");
		}
		else if (quality.sharpness() < properties.minSharpness()) {
			issues.add("BLURRY", Status.FAILED, "The photo is blurry. Hold the phone still for a second, then take it again.");
		}
	}

	/** The selfie's three frames: facing the camera, head turned to one side, then to the other, by the same person. */
	static void liveness(List<List<Face>> frames, List<Integer> widths, Issues issues) {
		String[] names = { "facing the camera", "turning to one side", "turning to the other side" };
		for (int i = 0; i < frames.size(); i++) {
			int count = frames.get(i).size();
			if (count == 0) {
				issues.add("NO_FACE", Status.FAILED, "We could not see your face while " + names[i] + ". Keep your face in the oval, in good light.");
				return;
			}
			if (count > 1) {
				issues.add("SEVERAL_FACES", Status.FAILED, "Someone else is in the picture. Make sure you are alone, then start again.");
				return;
			}
		}
		Face front = frames.get(0).getFirst();
		if (front.widthShare(widths.get(0)) < SELFIE_SIZE) {
			issues.add("TOO_FAR", Status.FAILED, "Hold the phone closer: your face should fill the oval.");
		}
		if (Math.abs(front.turn()) > STRAIGHT) {
			issues.add("LOOK_STRAIGHT", Status.FAILED, "Look straight at the camera for the first photo.");
		}
		if (frames.size() >= 3) {
			double a = frames.get(1).getFirst().turn();
			double b = frames.get(2).getFirst().turn();
			if (Math.abs(a) < TURNED || Math.abs(b) < TURNED || Math.signum(a) == Math.signum(b)) {
				issues.add("NOT_TURNED", Status.FAILED, "Turn your head to each side when asked, slowly, keeping your face in view.");
			}
		}
	}

	/** The face on the document (the largest one: some documents also print a small "ghost" copy), or null. */
	static Face document(List<Face> faces, int width, Issues issues) {
		if (faces.isEmpty()) {
			issues.add("NO_FACE_ON_DOCUMENT", Status.FAILED,
					"We could not find the photo on your document. Show the side with your photo, flat and filling the frame, without glare.");
			return null;
		}
		Face largest = faces.getFirst();
		if (largest.widthShare(width) > DOCUMENT_MAX_SIZE) {
			issues.add("NOT_A_DOCUMENT", Status.FAILED, "This looks like a photo of you, not of your document. Photograph the document itself.");
			return null;
		}
		return largest;
	}

	static void match(double similarity, VerificationProperties properties, String what, Issues issues) {
		if (similarity >= properties.faceMatch()) {
			return;
		}
		if (similarity >= properties.faceMatchReview()) {
			issues.add("MATCH_UNSURE", Status.REVIEW, "We are not sure that " + what + " shows you. A proctor will compare the photos.");
		}
		else {
			issues.add("NO_MATCH", Status.FAILED, "The face " + what + " does not match your selfie. "
					+ ("on your document".equals(what) ? "Use your own document, with a clear photo." : "Sit in front of the computer yourself."));
		}
	}

	/** What a photo of one side of the room shows, and what must go. {@code deskSide} may show the exam computer. */
	static void room(List<Detection> detections, int width, int height, boolean deskSide, Issues issues) {
		Map<String, String[]> forbidden = Map.of(
				"person", new String[] { "PERSON", "Someone is in the room. You must be alone for the exam." },
				"cell phone", new String[] { "PHONE", "There is another phone. Put it in another room." },
				"book", new String[] { "BOOKS_OR_NOTES", "There are books or papers. Put them away, out of the room or in a closed drawer." },
				"remote", new String[] { "DEVICE", "There is a remote or a small device. Put it away." },
				"tv", new String[] { "SCREEN", "There is a screen. Turn it off and face it to the wall, or cover it." },
				"laptop", new String[] { "SCREEN", "There is another computer. Close it and put it away." });
		List<Detection> screens = detections.stream().filter(d -> d.label().equals("tv") || d.label().equals("laptop")).toList();
		// The desk may show the exam computer and its monitor (one screen); everything else is checked.
		List<Detection> checked = new ArrayList<>(detections);
		if (deskSide && !screens.isEmpty()) {
			checked.remove(screens.stream().max(java.util.Comparator.comparingDouble(d -> d.width() * d.height())).orElseThrow());
		}
		for (String label : List.of("person", "cell phone", "book", "remote", "tv", "laptop")) {
			List<Detection> found = checked.stream().filter(d -> d.label().equals(label)).toList();
			if (found.isEmpty()) {
				continue;
			}
			String[] rule = forbidden.get(label);
			boolean sure = found.stream().anyMatch(d -> d.score() >= SURE);
			List<Box> boxes = found.stream().map(d -> box(d, width, height)).toList();
			String message = sure ? rule[1] : rule[1] + " (If this is a mistake, a proctor will check the photo.)";
			issues.add(new Issue(rule[0], sure ? Status.FAILED : Status.REVIEW, message, boxes));
		}
	}

	/** The sides as the phone names them to the candidate. */
	private static final Map<String, String> SIDE_NAMES = Map.of("NORTH", "the wall in front of you", "EAST",
			"the wall to your right", "SOUTH", "the wall behind you", "WEST", "the wall to your left", "DESK", "the desk");

	/** The same side photographed twice (or the same photo sent again). */
	static void notRepeated(long hash, Map<String, Long> others, Issues issues) {
		others.forEach((side, other) -> {
			if (Images.distance(hash, other) < SAME_SCENE) {
				issues.add("SAME_AS_" + side, Status.FAILED, "This looks like the same view as " + SIDE_NAMES.getOrDefault(side, "another side")
						+ ". Turn a quarter turn and photograph the next wall.");
			}
		});
	}

	static Box box(Detection d, int width, int height) {
		double x = Math.max(0, d.x() / width);
		double y = Math.max(0, d.y() / height);
		return new Box(d.label(), x, y, Math.min(1 - x, d.width() / width), Math.min(1 - y, d.height() / height), d.score());
	}

}
