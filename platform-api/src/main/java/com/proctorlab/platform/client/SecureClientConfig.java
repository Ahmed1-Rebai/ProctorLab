package com.proctorlab.platform.client;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(SecureClientProperties.class)
class SecureClientConfig {
}
