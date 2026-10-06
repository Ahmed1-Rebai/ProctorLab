package com.proctorlab.platform.realtime;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.identity.BearerTokens;

/**
 * Who may do what over STOMP. CONNECT needs a valid token (header {@code Authorization: Bearer …});
 * the connection's user is then the token's subject, so messages can be sent to a candidate by id.
 * A dashboard topic is for the staff of the session's institution; the message queue is each user's
 * own. Clients send nothing else.
 */
@Component
class StompAuthorization implements ChannelInterceptor {

	private static final Pattern MONITOR_TOPIC = Pattern.compile("/topic/sessions/([0-9a-f-]{36})/monitor");

	private static final Set<String> STAFF = Set.of("ROLE_teacher", "ROLE_proctor", "ROLE_admin");

	private final BearerTokens tokens;

	private final ExamSessionService sessions;

	StompAuthorization(BearerTokens tokens, ExamSessionService sessions) {
		this.tokens = tokens;
		this.sessions = sessions;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (stomp == null || stomp.getCommand() == null) {
			return message;
		}
		switch (stomp.getCommand()) {
			case CONNECT, STOMP -> stomp.setUser(authenticate(stomp.getFirstNativeHeader("Authorization")));
			case SUBSCRIBE -> authorizeSubscription(stomp);
			case SEND -> throw new AccessDeniedException("Clients do not send messages.");
			default -> {
			}
		}
		return message;
	}

	private JwtAuthenticationToken authenticate(String header) {
		if (header == null || !header.startsWith("Bearer ")) {
			throw new AccessDeniedException("A bearer token is required.");
		}
		try {
			Authentication authentication = tokens.authenticate(header.substring("Bearer ".length()));
			if (authentication.getAuthorities().stream().anyMatch(a -> "CLIENT_mobile".equals(a.getAuthority()))) {
				throw new AccessDeniedException("A phone's check-in token does not open live updates.");
			}
			Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
			// Named by subject (the user id), which is how messages are addressed to a candidate.
			return new JwtAuthenticationToken(jwt, authentication.getAuthorities(), jwt.getSubject());
		}
		catch (AuthenticationException e) {
			throw new AccessDeniedException("Invalid token: " + e.getMessage());
		}
	}

	private void authorizeSubscription(StompHeaderAccessor stomp) {
		if (!(stomp.getUser() instanceof JwtAuthenticationToken user)) {
			throw new AccessDeniedException("Not connected.");
		}
		String destination = stomp.getDestination() == null ? "" : stomp.getDestination();
		if (destination.equals("/user/queue/messages")) {
			return;
		}
		Matcher monitor = MONITOR_TOPIC.matcher(destination);
		if (monitor.matches() && isStaff(user) && sessionIsInTheirInstitution(user, UUID.fromString(monitor.group(1)))) {
			return;
		}
		throw new AccessDeniedException("Not allowed to subscribe to " + destination);
	}

	private static boolean isStaff(Authentication user) {
		return user.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(STAFF::contains)
				&& user.getAuthorities().stream().noneMatch(a -> "CLIENT_secure".equals(a.getAuthority()));
	}

	/** Looked up as that user, so the institution filter applies. */
	private boolean sessionIsInTheirInstitution(Authentication user, UUID sessionId) {
		var previous = SecurityContextHolder.getContext();
		try {
			SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
			SecurityContextHolder.getContext().setAuthentication(user);
			sessions.details(sessionId);
			return true;
		}
		catch (NotFoundException e) {
			return false;
		}
		finally {
			SecurityContextHolder.setContext(previous);
		}
	}

}
