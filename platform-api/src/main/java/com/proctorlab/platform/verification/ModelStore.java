package com.proctorlab.platform.verification;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The models, loaded once and shared (an ONNX Runtime session is safe to use from several threads). A missing file is
 * downloaded when allowed, and every file is checked against its SHA-256 before it is used.
 */
@Component
class ModelStore implements AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(ModelStore.class);

	private final VerificationProperties properties;

	private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

	private final Map<Model, OrtSession> sessions = new EnumMap<>(Model.class);

	ModelStore(VerificationProperties properties) {
		this.properties = properties;
	}

	synchronized OrtSession session(Model model) {
		return sessions.computeIfAbsent(model, this::open);
	}

	OrtEnvironment environment() {
		return environment;
	}

	private OrtSession open(Model model) {
		try {
			Path file = ensure(model);
			OrtSession.SessionOptions options = new OrtSession.SessionOptions();
			options.setIntraOpNumThreads(properties.threads());
			options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
			return environment.createSession(file.toString(), options);
		}
		catch (OrtException | IOException e) {
			throw new IllegalStateException("The model " + model.file + " could not be loaded: " + e.getMessage(), e);
		}
	}

	/** The model's file, downloaded first if it is missing and downloads are allowed. */
	Path ensure(Model model) throws IOException {
		Path file = properties.modelsDir().resolve(model.file);
		if (Files.exists(file) && sha256(file).equals(model.sha256)) {
			return file;
		}
		if (!properties.download()) {
			throw new IOException(model.file + " is missing or damaged in " + properties.modelsDir() + " (downloads are off)");
		}
		log.info("Downloading the model {} from {}", model.file, model.url);
		Files.createDirectories(file.getParent());
		Path part = Files.createTempFile(file.getParent(), model.file, ".part");
		try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()) {
			HttpResponse<Path> response = http.send(HttpRequest.newBuilder(URI.create(model.url)).build(), HttpResponse.BodyHandlers.ofFile(part));
			if (response.statusCode() != 200) {
				throw new IOException(model.url + " answered " + response.statusCode());
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while downloading " + model.file, e);
		}
		String actual = sha256(part);
		if (!actual.equals(model.sha256)) {
			Files.deleteIfExists(part);
			throw new IOException(model.file + ": SHA-256 is " + actual + ", expected " + model.sha256);
		}
		Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		return file;
	}

	private static String sha256(Path file) throws IOException {
		try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
			in.transferTo(java.io.OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public synchronized void close() throws OrtException {
		for (OrtSession session : sessions.values()) {
			session.close();
		}
		sessions.clear();
	}

}
