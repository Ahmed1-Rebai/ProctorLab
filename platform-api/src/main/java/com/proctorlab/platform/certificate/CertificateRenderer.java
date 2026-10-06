package com.proctorlab.platform.certificate;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.apache.fontbox.ttf.HorizontalHeaderTable;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.LayerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.certificate.CertificateApi.Align;
import com.proctorlab.platform.certificate.CertificateApi.CertificateField;
import com.proctorlab.platform.certificate.CertificateApi.FieldType;
import com.proctorlab.platform.certificate.CertificateApi.FontFamily;

/**
 * Draws a certificate as a PDF: the background (the built-in design, an uploaded image, or an uploaded PDF's first page, kept
 * as vectors), then each field. Text is placed as a browser places it in the template editor (same fonts, line height 1.25,
 * the fonts' own ascent and descent), so what the teacher arranged is what is printed.
 */
@Component
class CertificateRenderer {

	/** Font sizes are given for a page this wide (A4 landscape) and scale with the page. */
	static final float REFERENCE_WIDTH = 842;

	static final float LINE_HEIGHT = 1.25f;

	/** A font file and its vertical metrics (as fractions of the size), read once. */
	private record FontFile(byte[] bytes, float ascent, float descent) {
	}

	private final Map<FontFamily, FontFile> regular = new EnumMap<>(FontFamily.class);

	private final Map<FontFamily, FontFile> bold = new EnumMap<>(FontFamily.class);

	private final byte[] mark;

	CertificateRenderer() {
		regular.put(FontFamily.SANS, font("Lato-Regular.ttf"));
		bold.put(FontFamily.SANS, font("Lato-Bold.ttf"));
		regular.put(FontFamily.SERIF, font("Spectral-Regular.ttf"));
		bold.put(FontFamily.SERIF, font("Spectral-Bold.ttf"));
		regular.put(FontFamily.SCRIPT, font("GreatVibes-Regular.ttf"));
		bold.put(FontFamily.SCRIPT, regular.get(FontFamily.SCRIPT));
		mark = resource("/certificate/mark-on-dark.png");
	}

	private static byte[] resource(String path) {
		try (InputStream in = CertificateRenderer.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("Missing resource " + path);
			}
			return in.readAllBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static FontFile font(String file) {
		byte[] bytes = withoutTable(resource("/certificate/fonts/" + file), "GSUB");
		try (TrueTypeFont ttf = new TTFParser().parse(new RandomAccessReadBuffer(bytes))) {
			HorizontalHeaderTable hhea = ttf.getHorizontalHeader();
			float units = ttf.getUnitsPerEm();
			return new FontFile(bytes, hhea.getAscender() / units, -hhea.getDescender() / units);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * The font without one of its tables. Without GSUB, PDFBox draws each character as itself: with it, it draws ligatures
	 * ("ti" as one glyph) that copying and searching the PDF cannot read back, and the editor shows none either.
	 */
	static byte[] withoutTable(byte[] font, String tag) {
		java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(font);
		int tables = in.getShort(4) & 0xFFFF;
		List<int[]> kept = new ArrayList<>();
		for (int i = 0; i < tables; i++) {
			int record = 12 + i * 16;
			int name = in.getInt(record);
			String found = new String(new byte[] { (byte) (name >>> 24), (byte) (name >>> 16), (byte) (name >>> 8), (byte) name },
					java.nio.charset.StandardCharsets.US_ASCII);
			if (!found.equals(tag)) {
				kept.add(new int[] { name, in.getInt(record + 4), in.getInt(record + 8), in.getInt(record + 12) });
			}
		}
		if (kept.size() == tables) {
			return font;
		}
		int n = kept.size();
		int power = Integer.highestOneBit(n);
		int dataStart = 12 + n * 16;
		int size = dataStart + kept.stream().mapToInt(t -> (t[3] + 3) & ~3).sum();
		java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate(size);
		out.putInt(in.getInt(0)).putShort((short) n).putShort((short) (power * 16))
			.putShort((short) Integer.numberOfTrailingZeros(power)).putShort((short) (n * 16 - power * 16));
		int offset = dataStart;
		for (int[] t : kept) {
			out.putInt(t[0]).putInt(t[1]).putInt(offset).putInt(t[3]);
			out.put(offset, font, t[2], t[3]);
			offset += (t[3] + 3) & ~3;
		}
		return out.array();
	}

	/** An uploaded background: its bytes and type ({@code image/png}, {@code image/jpeg} or {@code application/pdf}). */
	record Background(byte[] bytes, String type) {
	}

	/** The certificate, as PDF bytes. */
	byte[] render(@Nullable Background background, List<CertificateField> fields, Map<String, String> values, String verifyUrl) {
		try (PDDocument doc = new PDDocument()) {
			PDPage page = page(doc, background);
			float w = page.getMediaBox().getWidth();
			float h = page.getMediaBox().getHeight();
			Map<String, PDType0Font> fonts = new java.util.HashMap<>();
			try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
				drawBackground(doc, cs, background, w, h);
				for (CertificateField field : fields) {
					if (field.type() == FieldType.QR) {
						drawQr(cs, field, verifyUrl, w, h);
					}
					else if (field.text() != null && !field.text().isBlank()) {
						FontFile file = (field.bold() ? bold : regular).get(field.font());
						PDType0Font font = fonts.computeIfAbsent(field.font() + (field.bold() ? "-bold" : ""), k -> load(doc, file));
						drawText(cs, field, Placeholders.fill(field.text(), values), font, file, w, h);
					}
				}
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			doc.save(out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The background alone, as a PNG about {@code widthPixels} wide: what the template editor draws its fields on. */
	byte[] backgroundPng(@Nullable Background background, int widthPixels) {
		try (PDDocument doc = Loader.loadPDF(render(background, List.of(), Map.of(), ""))) {
			float w = doc.getPage(0).getMediaBox().getWidth();
			BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(0, widthPixels / (w / 72f), ImageType.RGB);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The page size: the built-in design's A4, the uploaded PDF page's, or the uploaded image's proportions on an A4 width. */
	static PDRectangle pageSize(@Nullable Background background) throws IOException {
		if (background == null) {
			return new PDRectangle(BuiltInDesign.WIDTH, BuiltInDesign.HEIGHT);
		}
		if (background.type().equals("application/pdf")) {
			try (PDDocument source = Loader.loadPDF(background.bytes())) {
				PDRectangle box = source.getPage(0).getCropBox();
				return new PDRectangle(box.getWidth(), box.getHeight());
			}
		}
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(background.bytes()));
		if (image == null) {
			throw new IOException("Not an image");
		}
		return new PDRectangle(REFERENCE_WIDTH, REFERENCE_WIDTH * image.getHeight() / image.getWidth());
	}

	private static PDPage page(PDDocument doc, @Nullable Background background) throws IOException {
		PDPage page = new PDPage(pageSize(background));
		doc.addPage(page);
		return page;
	}

	private void drawBackground(PDDocument doc, PDPageContentStream cs, @Nullable Background background, float w, float h) throws IOException {
		if (background == null) {
			drawBuiltIn(doc, cs, w, h);
		}
		else if (background.type().equals("application/pdf")) {
			try (PDDocument source = Loader.loadPDF(background.bytes())) {
				PDFormXObject form = new LayerUtility(doc).importPageAsForm(source, 0);
				cs.drawForm(form);
			}
		}
		else {
			cs.drawImage(PDImageXObject.createFromByteArray(doc, background.bytes(), "background"), 0, 0, w, h);
		}
	}

	/** White page, a navy band on the left with the mark and a seal, a hairline frame around the text. */
	private void drawBuiltIn(PDDocument doc, PDPageContentStream cs, float w, float h) throws IOException {
		float band = w * BuiltInDesign.BAND;
		cs.setNonStrokingColor(Color.WHITE);
		cs.addRect(0, 0, w, h);
		cs.fill();
		cs.setNonStrokingColor(color(BuiltInDesign.NAVY));
		cs.addRect(0, 0, band, h);
		cs.fill();
		cs.setNonStrokingColor(color(BuiltInDesign.BLUE));
		cs.addRect(band, 0, 5, h);
		cs.fill();
		// The frame around the text.
		cs.setStrokingColor(color("#E2E6EE"));
		cs.setLineWidth(0.8f);
		cs.addRect(band + 26, 24, w - band - 50, h - 48);
		cs.stroke();
		// The mark at the top of the band.
		PDImageXObject logo = PDImageXObject.createFromByteArray(doc, mark, "mark");
		float logoWidth = 62;
		float logoHeight = logoWidth * logo.getHeight() / logo.getWidth();
		cs.drawImage(logo, (band - logoWidth) / 2, h - 52 - logoHeight, logoWidth, logoHeight);
		// The seal: two rings and a tick.
		float cx = band / 2;
		float cy = 118;
		cs.setStrokingColor(new Color(255, 255, 255, 200));
		cs.setLineWidth(1.2f);
		circle(cs, cx, cy, 48);
		cs.stroke();
		cs.setStrokingColor(color(BuiltInDesign.BLUE));
		cs.setLineWidth(2.5f);
		circle(cs, cx, cy, 40);
		cs.stroke();
		cs.setStrokingColor(Color.WHITE);
		cs.setLineWidth(4);
		cs.setLineCapStyle(1);
		cs.setLineJoinStyle(1);
		cs.moveTo(cx - 15, cy + 1);
		cs.lineTo(cx - 4, cy - 11);
		cs.lineTo(cx + 17, cy + 13);
		cs.stroke();
		cs.setLineCapStyle(0);
		cs.setLineJoinStyle(0);
	}

	private static void circle(PDPageContentStream cs, float cx, float cy, float r) throws IOException {
		float k = 0.5523f * r;
		cs.moveTo(cx + r, cy);
		cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r);
		cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy);
		cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r);
		cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy);
		cs.closePath();
	}

	private static PDType0Font load(PDDocument doc, FontFile file) {
		try {
			return PDType0Font.load(doc, new ByteArrayInputStream(file.bytes()));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The text wrapped in the field's width, line by line, the first line's top at the field's top. */
	private static void drawText(PDPageContentStream cs, CertificateField field, String text, PDType0Font font, FontFile file, float w, float h)
			throws IOException {
		float size = (float) field.fontSize() * w / REFERENCE_WIDTH;
		float spacing = (float) field.letterSpacing() * size;
		float boxWidth = (float) field.width() * w;
		String printable = printable(text, font);
		List<String> lines = wrap(printable, font, size, spacing, boxWidth);
		float lineHeight = size * LINE_HEIGHT;
		// As CSS does: half the leading above the font's content area, then its ascent to the baseline.
		float firstBaseline = (lineHeight - (file.ascent() + file.descent()) * size) / 2 + file.ascent() * size;
		float top = (float) field.y() * h;
		cs.setNonStrokingColor(color(field.color()));
		cs.setCharacterSpacing(spacing);
		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i);
			float lineWidth = width(line, font, size, spacing);
			float x = (float) field.x() * w + switch (field.align()) {
				case LEFT -> 0;
				case CENTER -> (boxWidth - lineWidth) / 2;
				case RIGHT -> boxWidth - lineWidth;
			};
			cs.beginText();
			cs.setFont(font, size);
			cs.newLineAtOffset(x, h - (top + firstBaseline + i * lineHeight));
			cs.showText(line);
			cs.endText();
		}
		cs.setCharacterSpacing(0);
	}

	/** Characters the font cannot draw become "?" (a name in a script these fonts lack is a known limit). */
	static String printable(String text, PDType0Font font) {
		StringBuilder out = new StringBuilder();
		text.codePoints().forEach(cp -> {
			String ch = new String(Character.toChars(cp));
			if (cp == '\n') {
				out.append(ch);
				return;
			}
			try {
				font.encode(ch);
				out.append(ch);
			}
			catch (IOException | IllegalArgumentException e) {
				out.append('?');
			}
		});
		return out.toString();
	}

	private static float width(String text, PDType0Font font, float size, float spacing) throws IOException {
		return font.getStringWidth(text) / 1000 * size + spacing * Math.max(0, text.codePointCount(0, text.length()) - 1);
	}

	/** Greedy word wrapping; a word longer than the line stays whole. Line breaks in the text are kept. */
	static List<String> wrap(String text, PDType0Font font, float size, float spacing, float maxWidth) throws IOException {
		List<String> lines = new ArrayList<>();
		for (String paragraph : text.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : paragraph.trim().split("\\s+")) {
				String candidate = line.isEmpty() ? word : line + " " + word;
				if (!line.isEmpty() && width(candidate, font, size, spacing) > maxWidth) {
					lines.add(line.toString());
					line = new StringBuilder(word);
				}
				else {
					line = new StringBuilder(candidate);
				}
			}
			lines.add(line.toString());
		}
		return lines;
	}

	/** The verification link as a QR code, on a white square with a quiet zone, {@code width} of the page wide. */
	private static void drawQr(PDPageContentStream cs, CertificateField field, String url, float w, float h) throws IOException {
		BitMatrix matrix;
		try {
			matrix = new QRCodeWriter().encode(url.isBlank() ? "https://proctorlab.app" : url, BarcodeFormat.QR_CODE, 0, 0,
					Map.of(EncodeHintType.MARGIN, 0, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
		}
		catch (WriterException e) {
			throw new IOException(e);
		}
		int n = matrix.getWidth();
		float side = (float) field.width() * w;
		float module = side / (n + 4);
		float left = (float) field.x() * w;
		float top = h - (float) field.y() * h;
		cs.setNonStrokingColor(Color.WHITE);
		cs.addRect(left, top - side, side, side);
		cs.fill();
		cs.setNonStrokingColor(color(field.color()));
		for (int y = 0; y < n; y++) {
			int x = 0;
			while (x < n) {
				if (!matrix.get(x, y)) {
					x++;
					continue;
				}
				int start = x;
				while (x < n && matrix.get(x, y)) {
					x++;
				}
				// A run of dark modules as one rectangle, a hair wider so that neighbours leave no seam.
				cs.addRect(left + (start + 2) * module, top - (y + 3) * module, (x - start) * module + 0.05f, module + 0.05f);
			}
		}
		cs.fill();
	}

	static Color color(String hex) {
		return new Color(Integer.parseInt(hex.substring(1), 16));
	}

}
