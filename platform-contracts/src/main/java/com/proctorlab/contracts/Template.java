package com.proctorlab.contracts;

import java.util.Set;

/**
 * The base environments a teacher starts from (directories under environments/). Each lets the
 * teacher replace a few files, such as the Maven pom.xml, whose dependencies are downloaded when the
 * image is built, so the workspace works without a network.
 */
public enum Template {

	JAVA_MAVEN("java-maven", Set.of("pom.xml")),
	PYTHON("python", Set.of("requirements.txt")),
	NODE("node", Set.of("package.json")),
	CPP("cpp", Set.of());

	private final String directory;

	private final Set<String> editableFiles;

	Template(String directory, Set<String> editableFiles) {
		this.directory = directory;
		this.editableFiles = editableFiles;
	}

	public String directory() {
		return directory;
	}

	/** File names the teacher may provide; any other file is refused. */
	public Set<String> editableFiles() {
		return editableFiles;
	}

}
