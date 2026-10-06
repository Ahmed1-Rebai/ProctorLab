package com.proctorlab.platform.verification;

import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.verification.ObjectDetector.Detection;

/**
 * What COCO's classes miss in a room photo, found by asking for it in words (OWL-ViT): a phone seen from the back, a remote.
 * Its detections are named like YOLOX's ("cell phone", "remote") and their scores put on YOLOX's scale, so the room rules
 * treat both detectors alike.
 */
@Component
class OpenVocabularyDetector {

	static final int INPUT = 768;

	/** CLIP's normalisation (the model's preprocessor configuration). */
	private static final float[] MEAN = { 0.48145466f, 0.4578275f, 0.40821073f };

	private static final float[] STD = { 0.26862954f, 0.26130258f, 0.27577711f };

	/**
	 * The prompts, with their token ids from the model's own tokenizer (CLIP's byte-pair encoding, start and end tokens, padded
	 * with 0 to 16), so that no tokenizer runs here.
	 */
	enum Prompt {

		PHONE("cell phone", "a photo of a smartphone", 49406, 320, 1125, 539, 320, 11290, 49407),
		PHONE_BACK("cell phone", "a photo of the back of a smartphone", 49406, 320, 1125, 539, 518, 893, 539, 320, 11290, 49407),
		REMOTE("remote", "a photo of a remote control", 49406, 320, 1125, 539, 320, 9687, 3366, 49407);

		static final int LENGTH = 16;

		final String label;

		final String text;

		final long[] ids;

		Prompt(String label, String text, long... ids) {
			this.label = label;
			this.text = text;
			this.ids = ids;
		}

	}

	/**
	 * OWL-ViT's scores are low by nature: in our tests a phone or a remote across a room scored 0.37–0.8 and nothing else above
	 * 0.1. From {@code REVIEW} a detection counts (YOLOX's 0.45: a proctor looks), from {@code SURE} it is certain (YOLOX's
	 * 0.6: the photo is refused); in between and above, linearly.
	 */
	static final double REVIEW = 0.25;

	static final double SURE = 0.35;

	private final ModelStore models;

	OpenVocabularyDetector(ModelStore models) {
		this.models = models;
	}

	/** The photo, and if it is large, its four overlapping tiles too (small objects are bigger there). */
	List<Detection> detect(BufferedImage photo) throws OrtException {
		List<Detection> found = new ArrayList<>(detectWhole(photo));
		if (Math.max(photo.getWidth(), photo.getHeight()) > ObjectDetector.TILE_FROM) {
			int tw = (int) Math.round(photo.getWidth() * ObjectDetector.TILE_SHARE);
			int th = (int) Math.round(photo.getHeight() * ObjectDetector.TILE_SHARE);
			for (int ty : new int[] { 0, photo.getHeight() - th }) {
				for (int tx : new int[] { 0, photo.getWidth() - tw }) {
					for (Detection d : detectWhole(photo.getSubimage(tx, ty, tw, th))) {
						found.add(new Detection(d.label(), d.score(), d.x() + tx, d.y() + ty, d.width(), d.height()));
					}
				}
			}
		}
		return ObjectDetector.suppress(found, 0.45);
	}

	/** The photo resized to 768 × 768 (as the model was trained: the aspect is not kept, the boxes are relative). */
	List<Detection> detectWhole(BufferedImage photo) throws OrtException {
		BufferedImage resized = Images.scaled(photo, INPUT, INPUT);
		int plane = INPUT * INPUT;
		float[] pixels = new float[3 * plane];
		for (int y = 0; y < INPUT; y++) {
			for (int x = 0; x < INPUT; x++) {
				int p = resized.getRGB(x, y);
				int i = y * INPUT + x;
				pixels[i] = (((p >> 16) & 255) / 255f - MEAN[0]) / STD[0];
				pixels[plane + i] = (((p >> 8) & 255) / 255f - MEAN[1]) / STD[1];
				pixels[2 * plane + i] = ((p & 255) / 255f - MEAN[2]) / STD[2];
			}
		}
		Prompt[] prompts = Prompt.values();
		long[] ids = new long[prompts.length * Prompt.LENGTH];
		long[] mask = new long[ids.length];
		for (int q = 0; q < prompts.length; q++) {
			for (int t = 0; t < prompts[q].ids.length; t++) {
				ids[q * Prompt.LENGTH + t] = prompts[q].ids[t];
				mask[q * Prompt.LENGTH + t] = 1;
			}
		}
		OrtSession session = models.session(Model.OPEN_VOCABULARY);
		long[] textShape = { prompts.length, Prompt.LENGTH };
		try (OnnxTensor image = OnnxTensor.createTensor(models.environment(), FloatBuffer.wrap(pixels), new long[] { 1, 3, INPUT, INPUT });
				OnnxTensor text = OnnxTensor.createTensor(models.environment(), LongBuffer.wrap(ids), textShape);
				OnnxTensor attention = OnnxTensor.createTensor(models.environment(), LongBuffer.wrap(mask), textShape);
				OrtSession.Result result = session.run(Map.of("pixel_values", image, "input_ids", text, "attention_mask", attention),
						java.util.Set.of("logits", "pred_boxes"))) {
			float[] logits = FaceAnalyzer.flat(result, "logits");
			float[] boxes = FaceAnalyzer.flat(result, "pred_boxes");
			int patches = boxes.length / 4;
			List<Detection> found = new ArrayList<>();
			for (int i = 0; i < patches; i++) {
				for (int q = 0; q < prompts.length; q++) {
					double score = 1 / (1 + Math.exp(-logits[i * prompts.length + q]));
					if (score < REVIEW) {
						continue;
					}
					float cx = boxes[i * 4] * photo.getWidth();
					float cy = boxes[i * 4 + 1] * photo.getHeight();
					float w = boxes[i * 4 + 2] * photo.getWidth();
					float h = boxes[i * 4 + 3] * photo.getHeight();
					found.add(new Detection(prompts[q].label, (float) onYoloxScale(score), cx - w / 2, cy - h / 2, w, h));
				}
			}
			return found;
		}
	}

	/** REVIEW → 0.45, SURE → 0.6, 1 → 1, linear in between. */
	static double onYoloxScale(double score) {
		if (score <= SURE) {
			return 0.45 + (score - REVIEW) / (SURE - REVIEW) * 0.15;
		}
		return 0.6 + (score - SURE) / (1 - SURE) * 0.4;
	}

}
