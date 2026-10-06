package com.proctorlab.platform.verification;

import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.springframework.stereotype.Component;

/** Objects in a photo: YOLOX-S trained on COCO's 80 classes (the processing of OpenCV's model zoo demo). */
@Component
class ObjectDetector {

	static final int INPUT = 640;

	static final List<String> COCO = List.of("person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat",
			"traffic light", "fire hydrant", "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep", "cow",
			"elephant", "bear", "zebra", "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee", "skis",
			"snowboard", "sports ball", "kite", "baseball bat", "baseball glove", "skateboard", "surfboard", "tennis racket", "bottle",
			"wine glass", "cup", "fork", "knife", "spoon", "bowl", "banana", "apple", "sandwich", "orange", "broccoli", "carrot",
			"hot dog", "pizza", "donut", "cake", "chair", "couch", "potted plant", "bed", "dining table", "toilet", "tv", "laptop",
			"mouse", "remote", "keyboard", "cell phone", "microwave", "oven", "toaster", "sink", "refrigerator", "book", "clock",
			"vase", "scissors", "teddy bear", "hair drier", "toothbrush");

	private final ModelStore models;

	private final VerificationProperties properties;

	ObjectDetector(ModelStore models, VerificationProperties properties) {
		this.models = models;
		this.properties = properties;
	}

	/** An object: its COCO class, the confidence, and its box in the photo's pixels. */
	record Detection(String label, float score, float x, float y, float width, float height) {
	}

	List<Detection> detect(BufferedImage photo) throws OrtException {
		double ratio = Math.min((double) INPUT / photo.getWidth(), (double) INPUT / photo.getHeight());
		BufferedImage resized = Images.scaled(photo, (int) (photo.getWidth() * ratio), (int) (photo.getHeight() * ratio));
		// RGB, 0–255, channels first; the rest of the square filled with grey 114, as the model was trained.
		float[] input = new float[3 * INPUT * INPUT];
		java.util.Arrays.fill(input, 114f);
		int plane = INPUT * INPUT;
		for (int y = 0; y < resized.getHeight(); y++) {
			for (int x = 0; x < resized.getWidth(); x++) {
				int p = resized.getRGB(x, y);
				int i = y * INPUT + x;
				input[i] = (p >> 16) & 255;
				input[plane + i] = (p >> 8) & 255;
				input[2 * plane + i] = p & 255;
			}
		}
		OrtSession session = models.session(Model.OBJECT_DETECTION);
		try (OnnxTensor tensor = OnnxTensor.createTensor(models.environment(), FloatBuffer.wrap(input), new long[] { 1, 3, INPUT, INPUT });
				OrtSession.Result result = session.run(Map.of("images", tensor))) {
			float[] out = FaceAnalyzer.flat(result, "output");
			int classes = COCO.size();
			int row = 5 + classes;
			List<Detection> found = new ArrayList<>();
			int index = 0;
			for (int stride : new int[] { 8, 16, 32 }) {
				int size = INPUT / stride;
				for (int gy = 0; gy < size; gy++) {
					for (int gx = 0; gx < size; gx++, index++) {
						int o = index * row;
						float objectness = out[o + 4];
						int best = 0;
						float bestScore = 0;
						for (int c = 0; c < classes; c++) {
							float s = objectness * out[o + 5 + c];
							if (s > bestScore) {
								bestScore = s;
								best = c;
							}
						}
						if (bestScore < properties.objectScore()) {
							continue;
						}
						double cx = (out[o] + gx) * stride;
						double cy = (out[o + 1] + gy) * stride;
						double w = Math.exp(out[o + 2]) * stride;
						double h = Math.exp(out[o + 3]) * stride;
						found.add(new Detection(COCO.get(best), bestScore, (float) ((cx - w / 2) / ratio), (float) ((cy - h / 2) / ratio),
								(float) (w / ratio), (float) (h / ratio)));
					}
				}
			}
			return suppress(found, 0.45);
		}
	}

	/** Non-maximum suppression within each class. */
	static List<Detection> suppress(List<Detection> detections, double iou) {
		List<Detection> sorted = new ArrayList<>(detections);
		sorted.sort(Comparator.comparingDouble(Detection::score).reversed());
		List<Detection> kept = new ArrayList<>();
		for (Detection d : sorted) {
			boolean overlaps = kept.stream().anyMatch(k -> k.label().equals(d.label())
					&& Boxes.iou(k.x(), k.y(), k.width(), k.height(), d.x(), d.y(), d.width(), d.height()) > iou);
			if (!overlaps) {
				kept.add(d);
			}
		}
		return kept;
	}

}
