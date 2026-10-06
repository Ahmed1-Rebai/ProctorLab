/**
 * Verification: computer vision for the check-in, on the server, so that a modified phone or client cannot make up the
 * verdict. Face detection (YuNet), face matching (SFace) and object detection (YOLOX), all ONNX models run by ONNX Runtime
 * on the CPU, and the rules that turn what they see into PASSED, FAILED (with what to fix) or REVIEW for a proctor.
 */
package com.proctorlab.platform.verification;
