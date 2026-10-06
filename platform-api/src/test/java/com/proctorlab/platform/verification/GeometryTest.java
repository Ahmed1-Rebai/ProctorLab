package com.proctorlab.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

class GeometryTest {

	private static final float[] TEMPLATE = { 38.2946f, 51.6963f, 73.5318f, 51.5014f, 56.0252f, 71.7366f, 41.5493f, 92.3655f, 70.7299f, 92.2041f };

	@Test
	void landmarksOnTheTemplateNeedNoTransform() {
		double[] t = FaceAnalyzer.similarityTransform(TEMPLATE);
		assertThat(t[0]).isCloseTo(1, within(1e-6));
		assertThat(t[1]).isCloseTo(0, within(1e-6));
		assertThat(t[2]).isCloseTo(0, within(1e-4));
		assertThat(t[3]).isCloseTo(0, within(1e-4));
	}

	@Test
	void aFaceTwiceAsLargeTurnedAndMovedIsBroughtBack() {
		// The template scaled by 2, rotated by 30 degrees and moved by (300, 120): the transform must undo exactly that.
		double angle = Math.toRadians(30);
		float[] moved = new float[10];
		for (int n = 0; n < 5; n++) {
			double x = TEMPLATE[2 * n];
			double y = TEMPLATE[2 * n + 1];
			moved[2 * n] = (float) (2 * (Math.cos(angle) * x - Math.sin(angle) * y) + 300);
			moved[2 * n + 1] = (float) (2 * (Math.sin(angle) * x + Math.cos(angle) * y) + 120);
		}
		double[] t = FaceAnalyzer.similarityTransform(moved);
		double scale = Math.hypot(t[0], t[1]);
		assertThat(scale).isCloseTo(0.5, within(1e-4));
		assertThat(Math.toDegrees(Math.atan2(t[1], t[0]))).isCloseTo(-30, within(1e-3));
		for (int n = 0; n < 5; n++) {
			double u = t[0] * moved[2 * n] - t[1] * moved[2 * n + 1] + t[2];
			double v = t[1] * moved[2 * n] + t[0] * moved[2 * n + 1] + t[3];
			assertThat(u).isCloseTo(TEMPLATE[2 * n], within(1e-2));
			assertThat(v).isCloseTo(TEMPLATE[2 * n + 1], within(1e-2));
		}
	}

	@Test
	void exifOrientationsTurnThePixels() {
		BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0xFF0000); // the top-left pixel is red
		assertThat(Images.upright(image, 6).getWidth()).isEqualTo(2);
		assertThat(Images.upright(image, 6).getRGB(1, 0) & 0xFFFFFF).as("a quarter turn clockwise puts it top right").isEqualTo(0xFF0000);
		assertThat(Images.upright(image, 3).getRGB(2, 1) & 0xFFFFFF).as("a half turn puts it bottom right").isEqualTo(0xFF0000);
		assertThat(Images.upright(image, 8).getRGB(0, 2) & 0xFFFFFF).as("a quarter turn back puts it bottom left").isEqualTo(0xFF0000);
		assertThat(Images.exifOrientation(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDA, 0, 2 })).isEqualTo(1);
	}

	@Test
	void boxesOverlap() {
		assertThat(Boxes.iou(0, 0, 10, 10, 0, 0, 10, 10)).isEqualTo(1.0);
		assertThat(Boxes.iou(0, 0, 10, 10, 5, 0, 10, 10)).isCloseTo(1.0 / 3, within(1e-9));
		assertThat(Boxes.iou(0, 0, 10, 10, 20, 20, 5, 5)).isZero();
	}

}
