package com.proctorlab.platform.verification;

/** The models, where they come from (OpenCV's model zoo, Hugging Face) and their SHA-256. */
enum Model {

	/** Face detection with 5 landmarks. MIT licence. */
	FACE_DETECTION("face_detection_yunet_2023mar.onnx", "face_detection_yunet",
			"8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4"),
	/** A 128-number description of a face, for matching. Apache-2.0. */
	FACE_RECOGNITION("face_recognition_sface_2021dec.onnx", "face_recognition_sface",
			"0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79"),
	/** Object detection, the 80 COCO classes. Apache-2.0. */
	OBJECT_DETECTION("object_detection_yolox_2022nov.onnx", "object_detection_yolox",
			"c5c2d13e59ae883e6af3b45daea64af4833a4951c92d116ec270d9ddbe998063"),
	/**
	 * Open-vocabulary detection (OWL-ViT base, patch 32, 8-bit): finds what it is asked for in words, such as the back of a
	 * phone, which COCO's phone class hardly knows. Apache-2.0 (Google); the ONNX export of Xenova on Hugging Face, the same
	 * file the Secure Client ships.
	 */
	OPEN_VOCABULARY("owlvit-base-patch32-q8.onnx",
			java.net.URI.create("https://huggingface.co/Xenova/owlvit-base-patch32/resolve/main/onnx/model_quantized.onnx"),
			"06af49bd5db977936bcddad2b45d0031072673517579d15b8cb42bf015a94156");

	final String file;

	final String url;

	final String sha256;

	Model(String file, String folder, String sha256) {
		this(file, java.net.URI.create("https://github.com/opencv/opencv_zoo/raw/main/models/" + folder + "/" + file), sha256);
	}

	Model(String file, java.net.URI url, String sha256) {
		this.file = file;
		this.url = url.toString();
		this.sha256 = sha256;
	}

}
