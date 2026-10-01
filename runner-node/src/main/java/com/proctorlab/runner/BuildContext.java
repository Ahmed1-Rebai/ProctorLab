package com.proctorlab.runner;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

import com.proctorlab.contracts.Template;

/**
 * The directory a template is built from: its files (packed in this jar under environments/), with
 * the teacher's files written over workspace/. Only the files the template allows are accepted.
 */
final class BuildContext implements AutoCloseable {

	private static final ResourcePatternResolver RESOURCES = new PathMatchingResourcePatternResolver(BuildContext.class.getClassLoader());

	private final Path directory;

	private BuildContext(Path directory) {
		this.directory = directory;
	}

	static BuildContext prepare(Template template, Map<String, String> files) throws IOException {
		for (String name : files.keySet()) {
			if (!template.editableFiles().contains(name)) {
				throw new IllegalArgumentException("The " + template.directory() + " template does not accept a file named " + name
						+ " (only " + template.editableFiles() + ").");
			}
		}
		Path directory = Files.createTempDirectory("proctorlab-build-");
		// What every template shares (the editor's start script), then the template's own files.
		unpack("environments/_common/", directory);
		unpack("environments/" + template.directory() + "/", directory);
		if (!Files.exists(directory.resolve("Dockerfile"))) {
			throw new IllegalStateException("No Dockerfile for template " + template.directory());
		}
		for (Map.Entry<String, String> file : files.entrySet()) {
			Files.writeString(directory.resolve("workspace").resolve(file.getKey()), file.getValue(), StandardCharsets.UTF_8);
		}
		return new BuildContext(directory);
	}

	private static void unpack(String root, Path directory) throws IOException {
		for (Resource resource : RESOURCES.getResources("classpath*:" + root + "**")) {
			if (!resource.isReadable()) {
				continue; // a directory
			}
			String url = resource.getURL().toString();
			Path target = directory.resolve(url.substring(url.lastIndexOf(root) + root.length()));
			Files.createDirectories(target.getParent());
			try (InputStream in = resource.getInputStream()) {
				Files.copy(in, target);
			}
		}
	}

	Path directory() {
		return directory;
	}

	@Override
	public void close() {
		try (Stream<Path> paths = Files.walk(directory)) {
			paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
