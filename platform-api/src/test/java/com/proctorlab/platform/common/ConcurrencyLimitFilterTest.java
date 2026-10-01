package com.proctorlab.platform.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ConcurrencyLimitFilterTest {

	private static void await(CountDownLatch latch) {
		try {
			latch.await();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@Test
	void onlyTheLimitRunsAtOnceAndTheOthersWait() throws Exception {
		ConcurrencyLimitFilter filter = new ConcurrencyLimitFilter(3, Duration.ofSeconds(10));
		AtomicInteger running = new AtomicInteger();
		AtomicInteger highest = new AtomicInteger();
		CountDownLatch release = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<Integer>> responses = new ArrayList<>();
			for (int i = 0; i < 12; i++) {
				responses.add(executor.submit(() -> {
					MockHttpServletResponse response = new MockHttpServletResponse();
					filter.doFilter(new MockHttpServletRequest("POST", "/api/sessions/x/attempts"), response, (req, res) -> {
						highest.accumulateAndGet(running.incrementAndGet(), Math::max);
						await(release);
						running.decrementAndGet();
					});
					return response.getStatus();
				}));
			}
			Thread.sleep(300);
			assertThat(running.get()).as("three at a time").isEqualTo(3);
			release.countDown();
			for (Future<Integer> response : responses) {
				assertThat(response.get()).isEqualTo(200);
			}
		}
		assertThat(highest.get()).isEqualTo(3);
	}

	@Test
	void aRequestThatWaitsTooLongIsTurnedAwayWithAProblem() throws Exception {
		ConcurrencyLimitFilter filter = new ConcurrencyLimitFilter(1, Duration.ofMillis(200));
		CountDownLatch release = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			executor.submit(() -> {
				filter.doFilter(new MockHttpServletRequest("GET", "/api/exams"), new MockHttpServletResponse(), (req, res) -> await(release));
				return null;
			});
			Thread.sleep(100);
			MockHttpServletResponse refused = new MockHttpServletResponse();
			filter.doFilter(new MockHttpServletRequest("GET", "/api/exams"), refused, (req, res) -> {
				throw new AssertionError("must not run");
			});
			assertThat(refused.getStatus()).isEqualTo(503);
			assertThat(refused.getContentType()).isEqualTo("application/problem+json");
			assertThat(refused.getContentAsString()).contains("The server is busy");
			assertThat(refused.getHeader("Retry-After")).isEqualTo("2");
			release.countDown();
		}
	}

	@Test
	void healthChecksAndWebSocketsAreNotLimited() throws Exception {
		ConcurrencyLimitFilter filter = new ConcurrencyLimitFilter(1, Duration.ofMillis(50));
		CountDownLatch release = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			executor.submit(() -> {
				filter.doFilter(new MockHttpServletRequest("GET", "/api/exams"), new MockHttpServletResponse(), (req, res) -> await(release));
				return null;
			});
			Thread.sleep(100);
			for (String path : List.of("/actuator/health", "/ws", "/ws/info")) {
				MockHttpServletResponse response = new MockHttpServletResponse();
				filter.doFilter(new MockHttpServletRequest("GET", path), response, (req, res) -> ((MockHttpServletResponse) res).setStatus(204));
				assertThat(response.getStatus()).as(path).isEqualTo(204);
			}
			release.countDown();
		}
	}

}
