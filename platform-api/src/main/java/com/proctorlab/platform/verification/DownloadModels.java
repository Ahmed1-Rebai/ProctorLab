package com.proctorlab.platform.verification;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Downloads and checks the models into a folder, outside Spring: the API image runs it at build time, so that the running
 * API never needs the internet. {@code java -cp application.jar:lib/* com.proctorlab.platform.verification.DownloadModels <dir>}
 */
public final class DownloadModels {

	private DownloadModels() {
	}

	public static void main(String[] args) throws IOException {
		Path dir = Path.of(args.length > 0 ? args[0] : "models");
		ModelStore store = new ModelStore(new VerificationProperties(dir, true, null, null, null, null, null, null, null));
		for (Model model : Model.values()) {
			System.out.println(store.ensure(model));
		}
	}

}
