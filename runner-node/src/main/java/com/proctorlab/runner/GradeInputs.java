package com.proctorlab.runner;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

/**
 * The tar a grading sandbox receives: the candidate's workspace (a gzipped tar of the folder named
 * workspace/), then the teacher's solution files, then the hidden tests. Files that come later
 * replace files of the same name, so a candidate cannot change a hidden test.
 */
final class GradeInputs {

	private static final String FOLDER = "workspace/";

	private GradeInputs() {
	}

	/** Writes the tar to a temporary file. {@code archive} (gzip) may be null: nothing of the candidate's. */
	static Path build(Path archive, Map<String, String> solution, Map<String, String> hiddenTests, long limit) throws IOException {
		Path file = Files.createTempFile("grade-", ".tar");
		try (OutputStream out = Files.newOutputStream(file); TarArchiveOutputStream tar = new TarArchiveOutputStream(out)) {
			tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
			if (archive != null) {
				copy(archive, tar, limit);
			}
			put(tar, solution);
			put(tar, hiddenTests);
			tar.finish();
		}
		catch (IOException | RuntimeException e) {
			Files.deleteIfExists(file);
			throw e;
		}
		return file;
	}

	private static void copy(Path archive, TarArchiveOutputStream out, long limit) throws IOException {
		long total = 0;
		try (InputStream in = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(archive)));
				TarArchiveInputStream tar = new TarArchiveInputStream(in)) {
			TarArchiveEntry entry;
			byte[] buffer = new byte[64 * 1024];
			while ((entry = tar.getNextEntry()) != null) {
				if (!entry.getName().startsWith(FOLDER) && !entry.getName().equals("workspace")) {
					continue;
				}
				total += Math.max(0, entry.getSize());
				if (total > limit) {
					throw new IOException("The workspace is bigger than " + limit / (1024 * 1024) + " MB.");
				}
				TarArchiveEntry copy = new TarArchiveEntry(entry.getName());
				copy.setMode(entry.getMode());
				copy.setModTime(entry.getModTime());
				if (entry.isDirectory()) {
					out.putArchiveEntry(copy);
					out.closeArchiveEntry();
				}
				else if (entry.isFile()) {
					copy.setSize(entry.getSize());
					out.putArchiveEntry(copy);
					int read;
					while ((read = tar.read(buffer)) != -1) {
						out.write(buffer, 0, read);
					}
					out.closeArchiveEntry();
				}
				// links and devices are left out
			}
		}
	}

	private static void put(TarArchiveOutputStream out, Map<String, String> files) throws IOException {
		for (Map.Entry<String, String> file : files.entrySet()) {
			String path = file.getKey();
			if (path.isBlank() || path.startsWith("/") || path.contains("..") || path.contains("\\") || path.indexOf('\0') >= 0) {
				throw new IllegalArgumentException("Not a file inside the workspace: " + path);
			}
			byte[] content = file.getValue().getBytes(StandardCharsets.UTF_8);
			TarArchiveEntry entry = new TarArchiveEntry(FOLDER + path);
			entry.setSize(content.length);
			entry.setMode(0644);
			out.putArchiveEntry(entry);
			out.write(content);
			out.closeArchiveEntry();
		}
	}

}
