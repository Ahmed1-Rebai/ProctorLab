package com.proctorlab.platform.common;

import java.util.ArrayList;
import java.util.List;

/** Fonts for the PDFs the platform draws (certificates, invoices). */
public final class PdfFonts {

	private PdfFonts() {
	}

	/**
	 * The font without its GSUB table. With it, PDFBox draws ligatures ("ti" as one glyph) that copying and searching the PDF
	 * cannot read back; the web app's previews show none either.
	 */
	public static byte[] withoutLigatures(byte[] font) {
		return withoutTable(font, "GSUB");
	}

	/** The font without one of its tables (a TrueType table directory rewritten without it). */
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

}
