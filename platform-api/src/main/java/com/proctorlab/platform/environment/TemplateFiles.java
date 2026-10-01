package com.proctorlab.platform.environment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import com.proctorlab.contracts.Template;

/** Files of an environment template, read from the API's jar: the starter project and the grading examples. */
final class TemplateFiles {

	private static final PathMatchingResourcePatternResolver RESOURCES = new PathMatchingResourcePatternResolver(TemplateFiles.class.getClassLoader());

	private TemplateFiles() {
	}

	/** The starter project: path inside the workspace to content. */
	static Map<String, String> starter(Template template) {
		return read("environments/" + template.directory() + "/workspace/");
	}

	/** Hidden tests of the template's example exam. */
	static Map<String, String> exampleHiddenTests(Template template) {
		return read("environments/" + template.directory() + "/example/hidden/");
	}

	/** The reference solution of the template's example exam. */
	static Map<String, String> exampleSolution(Template template) {
		return read("environments/" + template.directory() + "/example/solution/");
	}

	private static Map<String, String> read(String root) {
		Map<String, String> files = new TreeMap<>();
		try {
			for (Resource resource : RESOURCES.getResources("classpath*:" + root + "**")) {
				if (!resource.isReadable()) {
					continue; // a directory
				}
				String url = resource.getURL().toString();
				String path = url.substring(url.lastIndexOf(root) + root.length());
				if (!path.isEmpty() && !path.endsWith("/")) {
					files.put(path, resource.getContentAsString(StandardCharsets.UTF_8));
				}
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return files;
	}

}
