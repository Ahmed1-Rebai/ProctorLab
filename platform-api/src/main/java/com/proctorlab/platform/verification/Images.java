package com.proctorlab.platform.verification;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/** Photos as the models need them: decoded the right way up, measured for light and sharpness, compared for sameness. */
final class Images {

	private Images() {
	}

	/** A JPEG or PNG decoded, turned upright from its EXIF orientation (phones store most photos sideways), as RGB. */
	static BufferedImage decode(byte[] bytes) throws IOException {
		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
		if (decoded == null) {
			throw new IOException("not an image");
		}
		BufferedImage rgb = new BufferedImage(decoded.getWidth(), decoded.getHeight(), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = rgb.createGraphics();
		g.drawImage(decoded, 0, 0, null);
		g.dispose();
		return upright(rgb, exifOrientation(bytes));
	}

	/** The image at most {@code max} pixels on its longer side (never enlarged). */
	static BufferedImage fit(BufferedImage image, int max) {
		double scale = Math.min(1.0, (double) max / Math.max(image.getWidth(), image.getHeight()));
		if (scale >= 1.0) {
			return image;
		}
		return scaled(image, (int) Math.round(image.getWidth() * scale), (int) Math.round(image.getHeight() * scale));
	}

	static BufferedImage scaled(BufferedImage image, int width, int height) {
		BufferedImage out = new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(image, 0, 0, out.getWidth(), out.getHeight(), null);
		g.dispose();
		return out;
	}

	/** Light, sharpness and a fingerprint of a photo. */
	record Quality(double luminance, double sharpness, long hash) {
	}

	static Quality quality(BufferedImage image) {
		BufferedImage small = fit(image, 480);
		int w = small.getWidth();
		int h = small.getHeight();
		double[] gray = new double[w * h];
		double sum = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = small.getRGB(x, y);
				double v = 0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255);
				gray[y * w + x] = v;
				sum += v;
			}
		}
		// Sharpness: the variance of the Laplacian (an edge filter); a blurred photo has few strong edges.
		double lapSum = 0;
		double lapSq = 0;
		int n = 0;
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				double lap = gray[(y - 1) * w + x] + gray[(y + 1) * w + x] + gray[y * w + x - 1] + gray[y * w + x + 1] - 4 * gray[y * w + x];
				lapSum += lap;
				lapSq += lap * lap;
				n++;
			}
		}
		double mean = n == 0 ? 0 : lapSum / n;
		double variance = n == 0 ? 0 : lapSq / n - mean * mean;
		return new Quality(sum / gray.length, variance, differenceHash(image));
	}

	/** A 64-bit "difference hash": two photos of the same scene differ in few bits, different scenes in many. */
	static long differenceHash(BufferedImage image) {
		BufferedImage tiny = scaled(image, 9, 8);
		long hash = 0;
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				hash = (hash << 1) | (luma(tiny.getRGB(x, y)) > luma(tiny.getRGB(x + 1, y)) ? 1 : 0);
			}
		}
		return hash;
	}

	static int distance(long a, long b) {
		return Long.bitCount(a ^ b);
	}

	private static double luma(int p) {
		return 0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255);
	}

	/** A JPEG for showing an analysed photo again (the stored photo is the one the candidate sent). */
	static byte[] jpeg(BufferedImage image) throws IOException {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		ImageIO.write(image, "jpg", out);
		return out.toByteArray();
	}

	/** Turns the pixels as EXIF orientation 2 to 8 says (mirrors and quarter turns). */
	static BufferedImage upright(BufferedImage image, int orientation) {
		if (orientation <= 1 || orientation > 8) {
			return image;
		}
		int w = image.getWidth();
		int h = image.getHeight();
		boolean swap = orientation >= 5;
		BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = image.getRGB(x, y);
				switch (orientation) {
					case 2 -> out.setRGB(w - 1 - x, y, p);
					case 3 -> out.setRGB(w - 1 - x, h - 1 - y, p);
					case 4 -> out.setRGB(x, h - 1 - y, p);
					case 5 -> out.setRGB(y, x, p);
					case 6 -> out.setRGB(h - 1 - y, x, p);
					case 7 -> out.setRGB(h - 1 - y, w - 1 - x, p);
					default -> out.setRGB(y, w - 1 - x, p);
				}
			}
		}
		return out;
	}

	/** The EXIF orientation tag (1 to 8) of a JPEG, or 1 when there is none. */
	static int exifOrientation(byte[] jpeg) {
		if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
			return 1;
		}
		int i = 2;
		while (i + 4 < jpeg.length && (jpeg[i] & 0xFF) == 0xFF) {
			int marker = jpeg[i + 1] & 0xFF;
			int length = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
			if (marker == 0xE1 && i + 10 < jpeg.length && jpeg[i + 4] == 'E' && jpeg[i + 5] == 'x' && jpeg[i + 6] == 'i' && jpeg[i + 7] == 'f') {
				int tiff = i + 10;
				boolean little = jpeg[tiff] == 'I';
				int ifd = tiff + read(jpeg, tiff + 4, 4, little);
				if (ifd + 2 > jpeg.length) {
					return 1;
				}
				int entries = read(jpeg, ifd, 2, little);
				for (int e = 0; e < entries; e++) {
					int entry = ifd + 2 + e * 12;
					if (entry + 12 > jpeg.length) {
						return 1;
					}
					if (read(jpeg, entry, 2, little) == 0x0112) {
						return read(jpeg, entry + 8, 2, little);
					}
				}
				return 1;
			}
			if (marker == 0xDA) {
				return 1;
			}
			i += 2 + length;
		}
		return 1;
	}

	private static int read(byte[] b, int at, int bytes, boolean little) {
		int value = 0;
		for (int k = 0; k < bytes; k++) {
			int byteValue = b[at + (little ? bytes - 1 - k : k)] & 0xFF;
			value = (value << 8) | byteValue;
		}
		return value;
	}

}
