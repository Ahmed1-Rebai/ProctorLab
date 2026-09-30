package com.proctorlab.platform.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

	private final StompAuthorization authorization;

	WebSocketConfig(StompAuthorization authorization) {
		this.authorization = authorization;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// Any origin: connections carry no cookie, only the token sent in the CONNECT frame.
		registry.addEndpoint("/ws").setAllowedOriginPatterns("*");
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		ThreadPoolTaskScheduler heartbeats = new ThreadPoolTaskScheduler();
		heartbeats.setThreadNamePrefix("stomp-heartbeat-");
		heartbeats.initialize();
		// Heartbeats both ways every 10 s, so dead connections are noticed.
		registry.enableSimpleBroker("/topic", "/queue").setHeartbeatValue(new long[] { 10_000, 10_000 }).setTaskScheduler(heartbeats);
		registry.setApplicationDestinationPrefixes("/app");
		registry.setUserDestinationPrefix("/user");
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(authorization);
	}

}
