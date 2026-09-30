package com.proctorlab.platform.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Lets event listeners (such as the invitation mailer) run after the request has been answered. */
@Configuration
@EnableAsync
class AsyncConfig {
}
