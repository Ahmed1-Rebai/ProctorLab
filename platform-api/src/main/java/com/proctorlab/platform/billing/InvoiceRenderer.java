package com.proctorlab.platform.billing;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.billing.BillingApi.Quote;
import com.proctorlab.platform.common.PdfFonts;
import com.proctorlab.platform.billing.BillingApi.QuoteLine;

/** A payment's invoice: A4, the seller and the buyer, what the session costs, what was already paid, VAT, and how it was paid. */
@Component
class InvoiceRenderer {

	record Invoice(String number, Instant paidAt, String organization, @Nullable String billingEmail, String country, String sessionTitle,
			String examTitle, Quote quote, BigDecimal previouslyPaid, BigDecimal amount, BigDecimal vat, BigDecimal total, String currency,
			@Nullable String card, boolean testMode) {
	}

	private static final Color NAVY = new Color(0x11234A);

	private static final Color GREY = new Color(0x5B6478);

	private static final Color LINE = new Color(0xE2E6EE);

	private final byte[] regular = PdfFonts.withoutLigatures(resource("/certificate/fonts/Lato-Regular.ttf"));

	private final byte[] bold = PdfFonts.withoutLigatures(resource("/certificate/fonts/Lato-Bold.ttf"));

	private final byte[] logo = resource("/certificate/logo.png");

	private final DateTimeFormatter day;

	InvoiceRenderer(@Value("${proctorlab.time-zone}") ZoneId zone) {
		this.day = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(zone);
	}

	private static byte[] resource(String path) {
		try (InputStream in = InvoiceRenderer.class.getResourceAsStream(path)) {
			return in.readAllBytes();
		}
		catch (IOException | NullPointerException e) {
			throw new IllegalStateException("Missing resource " + path, e);
		}
	}

	byte[] render(Invoice invoice) {
		try (PDDocument doc = new PDDocument()) {
			PDPage page = new PDPage(PDRectangle.A4);
			doc.addPage(page);
			PDType0Font normal = PDType0Font.load(doc, new java.io.ByteArrayInputStream(regular));
			PDType0Font strong = PDType0Font.load(doc, new java.io.ByteArrayInputStream(bold));
			float w = page.getMediaBox().getWidth();
			float h = page.getMediaBox().getHeight();
			float left = 56;
			float right = w - 56;
			try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
				PDImageXObject mark = PDImageXObject.createFromByteArray(doc, logo, "logo");
				float logoHeight = 26;
				cs.drawImage(mark, left, h - 70, logoHeight * mark.getWidth() / mark.getHeight(), logoHeight);
				text(cs, strong, 22, NAVY, right, h - 64, "Invoice", true);
				text(cs, normal, 10, GREY, right, h - 80, invoice.number(), true);

				float y = h - 130;
				text(cs, strong, 9, GREY, left, y, "FROM", false);
				text(cs, strong, 9, GREY, w / 2, y, "BILLED TO", false);
				y -= 16;
				List<String> seller = List.of("ProctorLab", "Tunis, Tunisia", "billing@proctorlab.test");
				List<String> buyer = new ArrayList<>(List.of(invoice.organization()));
				if (invoice.billingEmail() != null) {
					buyer.add(invoice.billingEmail());
				}
				buyer.add(new Locale("", invoice.country()).getDisplayCountry(Locale.ENGLISH));
				for (int i = 0; i < Math.max(seller.size(), buyer.size()); i++) {
					PDType0Font font = i == 0 ? strong : normal;
					if (i < seller.size()) {
						text(cs, font, 10.5f, NAVY, left, y, seller.get(i), false);
					}
					if (i < buyer.size()) {
						text(cs, font, 10.5f, NAVY, w / 2, y, buyer.get(i), false);
					}
					y -= 15;
				}

				y -= 18;
				text(cs, normal, 10, GREY, left, y, "Date: " + day.format(invoice.paidAt()), false);
				y -= 15;
				text(cs, normal, 10, GREY, left, y, "For the exam session \"" + invoice.sessionTitle() + "\" (" + invoice.examTitle() + "), "
						+ invoice.quote().candidates() + " candidates", false);

				y -= 32;
				rule(cs, left, right, y + 12);
				text(cs, strong, 9, GREY, left, y, "DESCRIPTION", false);
				text(cs, strong, 9, GREY, right, y, "AMOUNT (" + invoice.currency() + ")", true);
				y -= 10;
				rule(cs, left, right, y);
				y -= 20;
				List<QuoteLine> lines = new ArrayList<>(invoice.quote().lines());
				if (invoice.previouslyPaid().signum() > 0) {
					lines.add(new QuoteLine("Already paid for this session", "earlier payments, VAT excluded", invoice.previouslyPaid().negate()));
				}
				for (QuoteLine line : lines) {
					text(cs, strong, 10.5f, NAVY, left, y, line.label(), false);
					text(cs, normal, 10.5f, NAVY, right, y, money(line.amount()), true);
					y -= 13;
					text(cs, normal, 8.5f, GREY, left, y, line.detail(), false);
					y -= 20;
				}
				rule(cs, left, right, y + 8);
				y -= 12;
				float labels = right - 190;
				text(cs, normal, 10.5f, GREY, labels, y, "Subtotal", false);
				text(cs, normal, 10.5f, NAVY, right, y, money(invoice.amount()), true);
				y -= 17;
				text(cs, normal, 10.5f, GREY, labels, y, "VAT " + invoice.quote().vatRate().movePointRight(2).stripTrailingZeros().toPlainString() + " %",
						false);
				text(cs, normal, 10.5f, NAVY, right, y, money(invoice.vat()), true);
				y -= 22;
				text(cs, strong, 13, NAVY, labels, y, "Total paid", false);
				text(cs, strong, 13, NAVY, right, y, money(invoice.total()) + " " + invoice.currency(), true);

				y -= 44;
				text(cs, normal, 10, GREY, left, y, "Paid on " + day.format(invoice.paidAt()) + (invoice.card() == null ? "" : " by " + invoice.card()) + ".",
						false);
				if (invoice.testMode()) {
					y -= 15;
					text(cs, strong, 10, new Color(0xB45309), left, y, "Test payment: ProctorLab's test checkout, no money moved.", false);
				}
				text(cs, normal, 8, GREY, left, 48, "ProctorLab, proctored exams in real development environments. Prices in " + invoice.currency()
						+ ", VAT at the Tunisian rate.", false);
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			doc.save(out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String money(BigDecimal amount) {
		return String.format(Locale.ENGLISH, "%,.3f", amount);
	}

	private static void rule(PDPageContentStream cs, float left, float right, float y) throws IOException {
		cs.setStrokingColor(LINE);
		cs.setLineWidth(0.8f);
		cs.moveTo(left, y);
		cs.lineTo(right, y);
		cs.stroke();
	}

	/** One line of text, its left edge at x (or its right edge, {@code alignRight}). */
	private static void text(PDPageContentStream cs, PDType0Font font, float size, Color color, float x, float y, String value,
			boolean alignRight) throws IOException {
		String printable = printable(value, font);
		float width = font.getStringWidth(printable) / 1000 * size;
		cs.beginText();
		cs.setFont(font, size);
		cs.setNonStrokingColor(color);
		cs.newLineAtOffset(alignRight ? x - width : x, y);
		cs.showText(printable);
		cs.endText();
	}

	private static String printable(String text, PDType0Font font) {
		StringBuilder out = new StringBuilder();
		text.codePoints().forEach(cp -> {
			String ch = new String(Character.toChars(cp));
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

}
