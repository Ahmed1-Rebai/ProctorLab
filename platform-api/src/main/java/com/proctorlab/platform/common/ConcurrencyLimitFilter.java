package com.proctorlab.platform.common;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lets only so many API requests run at once; the others wait their turn (a virtual thread that
 * waits costs almost nothing). A request that changes data holds a database connection and, when it
 * publishes an event, needs a second one while the first is still held (the event registry records
 * the delivery in a new transaction). Without a limit, a burst of requests, such as a whole class
 * starting an exam at 9:00, could each hold one connection and wait for another: the pool would be
 * exhausted and every request would fail after the timeout. The limit is below half of the pool.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class ConcurrencyLimitFilter extends OncePerRequestFilter {

	private final Semaphore permits;

	private final Duration patience;

	ConcurrencyLimitFilter(@Value("${proctorlab.api.max-concurrent-requests:20}") int maxConcurrentRequests,
			@Value("${proctorlab.api.queue-timeout:20s}") Duration patience) {
		this.permits = new Semaphore(maxConcurrentRequests, true);
		this.patience = patience;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// Health checks must answer when the API is busy; WebSocket connections last for the whole exam.
		String path = request.getRequestURI();
		return path.startsWith("/actuator/") || path.equals("/ws") || path.startsWith("/ws/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean acquired;
		try {
			acquired = permits.tryAcquire(patience.toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			acquired = false;
		}
		if (!acquired) {
			response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
			response.setHeader("Retry-After", "2");
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.getOutputStream().write(("{\"type\":\"about:blank\",\"title\":\"The server is busy\",\"status\":503,"
					+ "\"detail\":\"Too many requests at once. Try again in a few seconds.\"}").getBytes(StandardCharsets.UTF_8));
			return;
		}
		try {
			chain.doFilter(request, response);
		}
		finally {
			permits.release();
		}
	}

}
