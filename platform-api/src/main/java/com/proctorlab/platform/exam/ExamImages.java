package com.proctorlab.platform.exam;

import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.ExamApi.ImageData;
import com.proctorlab.platform.exam.ExamApi.ImageView;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;
import com.proctorlab.platform.storage.ObjectStorage;

/**
 * Pictures of questions: PNG, JPEG, WebP or GIF up to 2 MB, checked by their first bytes (not by what the browser says).
 * They are read back through the API, in Base64, by the teacher's editor and by candidates whose exam shows them.
 */
@Service
@Transactional
public class ExamImages {

	static final long MAX_BYTES = 2 * 1024 * 1024;

	private static final Map<String, byte[]> SIGNATURES = Map.of(
			"image/png", new byte[] { (byte) 0x89, 'P', 'N', 'G' },
			"image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF },
			"image/gif", new byte[] { 'G', 'I', 'F', '8' },
			"image/webp", new byte[] { 'R', 'I', 'F', 'F' });

	private final ExamImageRepository images;

	private final ExamRepository exams;

	private final ObjectStorage storage;

	private final Clock clock;

	ExamImages(ExamImageRepository images, ExamRepository exams, ObjectStorage storage, Clock clock) {
		this.images = images;
		this.exams = exams;
		this.storage = storage;
		this.clock = clock;
	}

	public ImageView upload(UUID examId, byte[] bytes) {
		Exam exam = exams.findById(examId)
			.orElseThrow(() -> new NotFoundException("Exam not found", "No exam with id " + examId + " in your institution."));
		if (bytes.length == 0) {
			throw ProblemException.badRequest("Empty picture", "Choose a picture file.");
		}
		if (bytes.length > MAX_BYTES) {
			throw ProblemException.badRequest("Picture too large", "A picture can be at most 2 MB. Make it smaller and try again.");
		}
		String type = typeOf(bytes);
		if (type == null) {
			throw ProblemException.badRequest("Not a picture", "Use a PNG, JPEG, WebP or GIF picture.");
		}
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		UUID id = UUID.randomUUID();
		String key = ObjectStorage.examImageKey(institution, exam.getId(), id);
		storage.put(key, bytes, type);
		images.save(new ExamImage(id, exam.getId(), key, type, bytes.length, clock.instant()));
		return new ImageView(id, type, bytes.length);
	}

	/** A picture of this exam, for its editor. */
	@Transactional(readOnly = true)
	public ImageData read(UUID examId, UUID imageId) {
		ExamImage image = images.findById(imageId).filter(i -> i.getExamId().equals(examId))
			.orElseThrow(() -> notFound(imageId));
		return data(image);
	}

	/** A picture of the institution, for a candidate whose question names it (the caller checks that). */
	@Transactional(readOnly = true)
	public ImageData read(UUID imageId) {
		return data(images.findById(imageId).orElseThrow(() -> notFound(imageId)));
	}

	/** Whether this picture was uploaded for this exam: a question may only name one of its own exam's pictures. */
	@Transactional(readOnly = true)
	public boolean belongsTo(UUID imageId, UUID examId) {
		return images.findById(imageId).map(i -> i.getExamId().equals(examId)).orElse(false);
	}

	/** Deletes the pictures of an exam that is being deleted (their rows go with the exam). */
	void deleteAll(UUID examId) {
		images.findByExamId(examId).forEach(image -> storage.delete(image.getObjectKey()));
	}

	private ImageData data(ExamImage image) {
		byte[] bytes = storage.read(image.getObjectKey(), MAX_BYTES).orElseThrow(() -> notFound(image.getId()));
		return new ImageData(image.getId(), image.getContentType(), Base64.getEncoder().encodeToString(bytes));
	}

	private static NotFoundException notFound(UUID imageId) {
		return new NotFoundException("Picture not found", "No picture with id " + imageId + ".");
	}

	static String typeOf(byte[] bytes) {
		for (var entry : SIGNATURES.entrySet()) {
			byte[] signature = entry.getValue();
			if (bytes.length >= 12 && java.util.Arrays.equals(bytes, 0, signature.length, signature, 0, signature.length)) {
				// RIFF is also WAV and AVI: a WebP has "WEBP" at offset 8.
				if (entry.getKey().equals("image/webp") && !(bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P')) {
					continue;
				}
				return entry.getKey();
			}
		}
		return null;
	}

}
