package com.proctorlab.platform.proctoring;

import com.proctorlab.platform.proctoring.MonitorApi.ProctorMessage;

/** A proctor wrote to a candidate: delivered to their Secure Client once the transaction commits. */
record MessageSent(String candidateId, ProctorMessage message) {
}
