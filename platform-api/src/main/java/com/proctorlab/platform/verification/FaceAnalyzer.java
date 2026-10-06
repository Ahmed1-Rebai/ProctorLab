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

/**
 * Faces in a photo (YuNet), and whether two faces are the same person (SFace). The models' pre- and post-processing
 * follow OpenCV's FaceDetectorYN and FaceRecognizerSF, which these models were trained for.
 */
@Component
class FaceAnalyzer {

	/** The detector's input: 640 × 640, the photo scaled into it and the rest left black. */
	static final int INPUT = 640;

	private static final int[] STRIDES = { 8, 16, 32 };

	/** Where SFace expects the eyes, nose and mouth corners in its 112 × 112 input. */
	private static final double[][] TEMPLATE = { { 38.2946, 51.6963 }, { 73.5318, 51.5014 }, { 56.0252, 71.7366 },
			{ 41.5493, 92.3655 }, { 70.7299, 92.2041 } };

	private final ModelStore models;

	private final VerificationProperties properties;

	FaceAnalyzer(ModelStore models, VerificationProperties properties) {
		this.models = models;
		this.properties = properties;
	}

	/**
	 * A face: its box and the 5 landmarks (the person's right eye, left eye, nose tip, right and left mouth corners) in the
	 * photo's pixels, and the detector's confidence.
	 */
	record Face(float x, float y, float width, float height, float score, float[] landmarks) {

		/** Share of the photo's width the face takes. */
		double widthShare(int photoWidth) {
			return width / photoWidth;
		}

		/**
		 * How far the head is turned: the nose tip's offset from the face's midline (halfway between the middle of the eyes
		 * and the middle of the mouth), in eye distances. About 0 facing the camera; positive when the nose points towards
		 * the right of the photo. Using the mouth as well as the eyes keeps it symmetric when one landmark is less precise.
		 */
		double turn() {
			double eyesMid = (landmarks[0] + landmarks[2]) / 2.0;
			double mouthMid = (landmarks[6] + landmarks[8]) / 2.0;
			double eyes = Math.max(1.0, Math.abs(landmarks[2] - landmarks[0]));
			return (landmarks[4] - (eyesMid + mouthMid) / 2.0) / eyes;
		}

	}

	/** Every face found, the largest first. */
	List<Face> detect(BufferedImage photo) throws OrtException {
		double scale = (double) INPUT / Math.max(photo.getWidth(), photo.getHeight());
		BufferedImage resized = Images.scaled(photo, (int) Math.round(photo.getWidth() * scale), (int) Math.round(photo.getHeight() * scale));
		// BGR, 0–255, channels first; black where the photo does not reach.
		float[] input = new float[3 * INPUT * INPUT];
		int plane = INPUT * INPUT;
		for (int y = 0; y < resized.getHeight(); y++) {
			for (int x = 0; x < resized.getWidth(); x++) {
				int p = resized.getRGB(x, y);
				int i = y * INPUT + x;
				input[i] = p & 255;
				input[plane + i] = (p >> 8) & 255;
				input[2 * plane + i] = (p >> 16) & 255;
			}
		}
		OrtSession session = models.session(Model.FACE_DETECTION);
		try (OnnxTensor tensor = OnnxTensor.createTensor(models.environment(), FloatBuffer.wrap(input), new long[] { 1, 3, INPUT, INPUT });
				OrtSession.Result result = session.run(Map.of("input", tensor))) {
			List<Face> found = new ArrayList<>();
			for (int stride : STRIDES) {
				float[] cls = flat(result, "cls_" + stride);
				float[] obj = flat(result, "obj_" + stride);
				float[] bbox = flat(result, "bbox_" + stride);
				float[] kps = flat(result, "kps_" + stride);
				int cols = INPUT / stride;
				for (int idx = 0; idx < cls.length; idx++) {
					double score = Math.sqrt(clamp(cls[idx]) * clamp(obj[idx]));
					if (score < properties.faceScore()) {
						continue;
					}
					int r = idx / cols;
					int c = idx % cols;
					double cx = (c + bbox[idx * 4]) * stride;
					double cy = (r + bbox[idx * 4 + 1]) * stride;
					double w = Math.exp(bbox[idx * 4 + 2]) * stride;
					double h = Math.exp(bbox[idx * 4 + 3]) * stride;
					float[] landmarks = new float[10];
					for (int n = 0; n < 5; n++) {
						landmarks[2 * n] = (float) (((kps[idx * 10 + 2 * n] + c) * stride) / scale);
						landmarks[2 * n + 1] = (float) (((kps[idx * 10 + 2 * n + 1] + r) * stride) / scale);
					}
					found.add(new Face((float) ((cx - w / 2) / scale), (float) ((cy - h / 2) / scale), (float) (w / scale), (float) (h / scale),
							(float) score, landmarks));
				}
			}
			return suppress(found, 0.3);
		}
	}

	/** SFace's 128 numbers for a face, normalised (so that the dot product of two is their cosine similarity). */
	float[] embed(BufferedImage photo, Face face) throws OrtException {
		BufferedImage aligned = align(photo, face);
		float[] input = new float[3 * 112 * 112];
		int plane = 112 * 112;
		for (int y = 0; y < 112; y++) {
			for (int x = 0; x < 112; x++) {
				int p = aligned.getRGB(x, y);
				int i = y * 112 + x;
				// RGB, 0–255 (OpenCV swaps the channels of its BGR image for this model).
				input[i] = (p >> 16) & 255;
				input[plane + i] = (p >> 8) & 255;
				input[2 * plane + i] = p & 255;
			}
		}
		OrtSession session = models.session(Model.FACE_RECOGNITION);
		try (OnnxTensor tensor = OnnxTensor.createTensor(models.environment(), FloatBuffer.wrap(input), new long[] { 1, 3, 112, 112 });
				OrtSession.Result result = session.run(Map.of("data", tensor))) {
			float[] feature = flat(result, "fc1");
			double norm = 0;
			for (float v : feature) {
				norm += v * v;
			}
			norm = Math.sqrt(norm);
			for (int i = 0; i < feature.length; i++) {
				feature[i] /= (float) norm;
			}
			return feature;
		}
	}

	/** Cosine similarity of two normalised embeddings: from {@code faceMatch} (0.363), the same person. */
	static double similarity(float[] a, float[] b) {
		double dot = 0;
		for (int i = 0; i < a.length; i++) {
			dot += a[i] * b[i];
		}
		return dot;
	}

	/**
	 * The face warped to SFace's 112 × 112 template: the similarity transform (scale, rotation, shift) that best maps the 5
	 * landmarks onto the template's points, in the least-squares sense, then bilinear sampling.
	 */
	static BufferedImage align(BufferedImage photo, Face face) {
		double[] t = similarityTransform(face.landmarks());
		double a = t[0];
		double b = t[1];
		double tx = t[2];
		double ty = t[3];
		// Inverse of [a -b; b a] for sampling the photo from each output pixel.
		double det = a * a + b * b;
		BufferedImage out = new BufferedImage(112, 112, BufferedImage.TYPE_INT_RGB);
		for (int v = 0; v < 112; v++) {
			for (int u = 0; u < 112; u++) {
				double du = u - tx;
				double dv = v - ty;
				double x = (a * du + b * dv) / det;
				double y = (-b * du + a * dv) / det;
				out.setRGB(u, v, bilinear(photo, x, y));
			}
		}
		return out;
	}

	/** {a, b, tx, ty} of the map (x, y) → (a·x − b·y + tx, b·x + a·y + ty) from the landmarks to the template. */
	static double[] similarityTransform(float[] landmarks) {
		double sx = 0;
		double sy = 0;
		double dx = 0;
		double dy = 0;
		for (int n = 0; n < 5; n++) {
			sx += landmarks[2 * n];
			sy += landmarks[2 * n + 1];
			dx += TEMPLATE[n][0];
			dy += TEMPLATE[n][1];
		}
		sx /= 5;
		sy /= 5;
		dx /= 5;
		dy /= 5;
		double num1 = 0;
		double num2 = 0;
		double den = 0;
		for (int n = 0; n < 5; n++) {
			double x = landmarks[2 * n] - sx;
			double y = landmarks[2 * n + 1] - sy;
			double u = TEMPLATE[n][0] - dx;
			double v = TEMPLATE[n][1] - dy;
			num1 += x * u + y * v;
			num2 += x * v - y * u;
			den += x * x + y * y;
		}
		double a = num1 / den;
		double b = num2 / den;
		return new double[] { a, b, dx - (a * sx - b * sy), dy - (b * sx + a * sy) };
	}

	private static int bilinear(BufferedImage image, double x, double y) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		double fx = x - x0;
		double fy = y - y0;
		int[] channels = new int[3];
		for (int c = 0; c < 3; c++) {
			int shift = 16 - 8 * c;
			double v = (1 - fx) * (1 - fy) * channel(image, x0, y0, shift) + fx * (1 - fy) * channel(image, x0 + 1, y0, shift)
					+ (1 - fx) * fy * channel(image, x0, y0 + 1, shift) + fx * fy * channel(image, x0 + 1, y0 + 1, shift);
			channels[c] = (int) Math.max(0, Math.min(255, Math.round(v)));
		}
		return (channels[0] << 16) | (channels[1] << 8) | channels[2];
	}

	private static int channel(BufferedImage image, int x, int y, int shift) {
		if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
			return 0;
		}
		return (image.getRGB(x, y) >> shift) & 255;
	}

	private static double clamp(float v) {
		return Math.max(0, Math.min(1, v));
	}

	static float[] flat(OrtSession.Result result, String name) throws OrtException {
		OnnxTensor tensor = (OnnxTensor) result.get(name).orElseThrow(() -> new IllegalStateException("no output " + name));
		FloatBuffer buffer = tensor.getFloatBuffer();
		float[] values = new float[buffer.remaining()];
		buffer.get(values);
		return values;
	}

	/** Non-maximum suppression: of overlapping boxes, the most confident; the result sorted largest first. */
	static List<Face> suppress(List<Face> faces, double iou) {
		List<Face> sorted = new ArrayList<>(faces);
		sorted.sort(Comparator.comparingDouble(Face::score).reversed());
		List<Face> kept = new ArrayList<>();
		for (Face face : sorted) {
			if (kept.stream().noneMatch(k -> overlap(k, face) > iou)) {
				kept.add(face);
			}
		}
		kept.sort(Comparator.comparingDouble((Face f) -> f.width() * f.height()).reversed());
		return kept;
	}

	static double overlap(Face a, Face b) {
		return Boxes.iou(a.x(), a.y(), a.width(), a.height(), b.x(), b.y(), b.width(), b.height());
	}

}
