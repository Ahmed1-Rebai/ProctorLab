package com.proctorlab.platform.exam;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import com.proctorlab.platform.exam.ExamApi.ImageData;
import com.proctorlab.platform.exam.ExamApi.ImageView;
import com.proctorlab.platform.exam.ExamApi.Removal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.proctorlab.platform.exam.ExamApi.ExamDetails;
import com.proctorlab.platform.exam.ExamApi.ExamRequest;
import com.proctorlab.platform.exam.ExamApi.ExamSummary;
import com.proctorlab.platform.exam.ExamApi.ItemRequest;
import com.proctorlab.platform.exam.ExamApi.ItemView;

/** Exam authoring for teachers and institution administrators. */
@RestController
@RequestMapping("/api/exams")
@PreAuthorize("hasAnyRole('teacher', 'admin')")
class ExamController {

	private final ExamService exams;

	private final ExamImages images;

	ExamController(ExamService exams, ExamImages images) {
		this.exams = exams;
		this.images = images;
	}

	/** The exams of the institution; {@code archived=true} lists the archived ones instead. */
	@GetMapping
	List<ExamSummary> list(@RequestParam(defaultValue = "false") boolean archived) {
		return exams.list(archived);
	}

	@PostMapping("/{id}/restore")
	ExamDetails restore(@PathVariable UUID id) {
		return exams.restore(id);
	}

	@PostMapping
	ResponseEntity<ExamDetails> create(@Valid @RequestBody ExamRequest request) {
		ExamDetails exam = exams.create(request);
		return ResponseEntity.created(location("/{id}", exam.id())).body(exam);
	}

	@GetMapping("/{id}")
	ExamDetails get(@PathVariable UUID id) {
		return exams.get(id);
	}

	@PutMapping("/{id}")
	ExamDetails update(@PathVariable UUID id, @Valid @RequestBody ExamRequest request) {
		return exams.update(id, request);
	}

	/** Deletes the exam, or archives it when candidates' results depend on it; the answer says which. */
	@DeleteMapping("/{id}")
	Removal remove(@PathVariable UUID id) {
		return exams.remove(id);
	}

	/** Uploads a picture for this exam's questions (PNG, JPEG, WebP or GIF, at most 2 MB); a question then names it by id. */
	@PostMapping(path = "/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	ImageView uploadImage(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws java.io.IOException {
		return images.upload(id, file.getBytes());
	}

	@GetMapping("/{id}/images/{imageId}")
	ImageData image(@PathVariable UUID id, @PathVariable UUID imageId) {
		return images.read(id, imageId);
	}

	@PostMapping("/{id}/items")
	ResponseEntity<ItemView> addItem(@PathVariable UUID id, @Valid @RequestBody ItemRequest request) {
		ItemView item = exams.addItem(id, request);
		return ResponseEntity.created(location("/{itemId}", item.id())).body(item);
	}

	@PutMapping("/{id}/items/{itemId}")
	ItemView updateItem(@PathVariable UUID id, @PathVariable UUID itemId, @Valid @RequestBody ItemRequest request) {
		return exams.updateItem(id, itemId, request);
	}

	@DeleteMapping("/{id}/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteItem(@PathVariable UUID id, @PathVariable UUID itemId) {
		exams.deleteItem(id, itemId);
	}

	private static URI location(String path, UUID id) {
		return ServletUriComponentsBuilder.fromCurrentRequest().path(path).buildAndExpand(id).toUri();
	}

}
