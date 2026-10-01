package com.proctorlab.runner;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

/**
 * Turns an autosave (the workspace folder as a gzipped tar, whose entries start with {@code workspace/}) into a tar of the
 * folder's own content, which is what Docker unpacks into the workspace's project volume. The read-only root file system
 * only accepts files on a volume, so the folder itself must be the destination.
 */
final class ArchiveRestore {

	private static final String TOP = "workspace/";

	/** What start-ide.sh waits for in a workspace started with PROCTORLAB_RESTORE. */
	static final String MARKER = ".proctorlab-restored";

	private ArchiveRestore() {
	}

	/** The files of the autosave, in a new temporary tar (which the caller deletes). Entries that would leave the folder are dropped. */
	static Path contentOf(Path autosave) throws IOException {
		Path tar = Files.createTempFile("restore-", ".tar");
		try (TarArchiveInputStream in = new TarArchiveInputStream(new GZIPInputStream(Files.newInputStream(autosave)));
				TarArchiveOutputStream out = new TarArchiveOutputStream(Files.newOutputStream(tar))) {
			out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
			out.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX);
			TarArchiveEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				String name = entry.getName();
				String inside = name.startsWith(TOP) ? name.substring(TOP.length()) : name.equals("workspace") ? "" : null;
				if (inside == null || inside.isEmpty() || inside.startsWith("/") || inside.equals("..") || inside.startsWith("../")
						|| inside.contains("/../") || inside.endsWith("/..")) {
					continue;
				}
				entry.setName(inside);
				out.putArchiveEntry(entry);
				if (entry.isFile()) {
					copy(in, out);
				}
				out.closeArchiveEntry();
			}
			// Last, so that when it exists everything before it was unpacked: start-ide.sh waits for it.
			TarArchiveEntry marker = new TarArchiveEntry(MARKER);
			marker.setSize(0);
			marker.setMode(0644);
			marker.setUserId(1000);
			marker.setGroupId(1000);
			out.putArchiveEntry(marker);
			out.closeArchiveEntry();
			out.finish();
			return tar;
		}
		catch (IOException | RuntimeException e) {
			Files.deleteIfExists(tar);
			throw e;
		}
	}

	private static void copy(InputStream in, OutputStream out) throws IOException {
		byte[] buffer = new byte[64 * 1024];
		int read;
		while ((read = in.read(buffer)) != -1) {
			out.write(buffer, 0, read);
		}
	}

}
