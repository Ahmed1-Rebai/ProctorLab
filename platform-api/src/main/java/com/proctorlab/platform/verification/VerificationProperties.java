package com.proctorlab.platform.verification;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.verification.*}: where the models are, whether they may be downloaded when missing, and the thresholds
 * of the checks.
 *
 * @param modelsDir where the three ONNX files are (the API image ships them in /opt/proctorlab/models)
 * @param download download a missing model from its source (development and tests; the image already has them)
 * @param faceMatch the cosine similarity of two faces from which they are the same person (SFace's published threshold)
 * @param faceMatchReview below {@code faceMatch} but from this value, a person must look (REVIEW)
 * @param faceScore the face detector's confidence from which a face counts
 * @param objectScore the object detector's confidence from which an object counts
 * @param minLuminance a photo darker than this (mean, 0–255) must be taken again
 * @param minSharpness a photo whose Laplacian variance is below this is too blurry
 * @param threads the CPU threads each model may use
 */
@ConfigurationProperties("proctorlab.verification")
public record VerificationProperties(Path modelsDir, Boolean download, Double faceMatch, Double faceMatchReview, Double faceScore,
		Double objectScore, Double minLuminance, Double minSharpness, Integer threads) {

	public VerificationProperties {
		modelsDir = modelsDir == null ? Path.of(System.getProperty("user.home"), ".cache", "proctorlab-models") : modelsDir;
		download = download == null ? Boolean.TRUE : download;
		faceMatch = faceMatch == null ? 0.363 : faceMatch;
		faceMatchReview = faceMatchReview == null ? 0.28 : faceMatchReview;
		faceScore = faceScore == null ? 0.85 : faceScore;
		objectScore = objectScore == null ? 0.45 : objectScore;
		minLuminance = minLuminance == null ? 45.0 : minLuminance;
		minSharpness = minSharpness == null ? 25.0 : minSharpness;
		threads = threads == null ? 2 : threads;
	}

}
