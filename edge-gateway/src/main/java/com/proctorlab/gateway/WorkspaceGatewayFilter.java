package com.proctorlab.gateway;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;

import reactor.core.publisher.Mono;

/**
 * Routes {@code /workspaces/<id>/**} to that workspace's container, for whoever holds a token for it.
 *
 * <p>The token comes as an {@code Authorization: Bearer} header (the Secure Client adds it to every
 * request of its IDE window), or in a cookie that the first visit with {@code ?token=} sets, so a
 * browser frame needs nothing else. It must be valid for this workspace and no other. Anything else
 * gets 401, and nothing reaches the container. The path prefix is removed before forwarding, and the
 * credentials are not passed on.
 */
@Component
class WorkspaceGatewayFilter implements GatewayFilter {

	/** The route's order: after the gateway has chosen the route's own URL, which this filter replaces. */
	static final int ORDER = 10_001;

	private static final Pattern PATH = Pattern.compile("^/workspaces/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(/.*)?$");

	private final WorkspaceTokenVerifier verifier;

	private final WorkspaceProperties properties;

	private final Clock clock;

	WorkspaceGatewayFilter(WorkspaceTokenVerifier verifier, WorkspaceProperties properties, Clock clock) {
		this.verifier = verifier;
		this.properties = properties;
		this.clock = clock;
	}

	static String cookieName(String workspaceId) {
		return "pl_ws_" + workspaceId.replace("-", "");
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		ServerHttpRequest request = exchange.getRequest();
		Matcher path = PATH.matcher(request.getURI().getRawPath());
		if (!path.matches()) {
			return problem(exchange, HttpStatus.NOT_FOUND, "Not a workspace");
		}
		String workspaceId = path.group(1).toLowerCase();
		String rest = path.group(2) == null ? "/" : path.group(2);
		// A path without the final slash would break the relative links of the IDE.
		if (path.group(2) == null) {
			return redirect(exchange, "/workspaces/" + workspaceId + "/" + queryWithoutToken(request));
		}

		String fromQuery = request.getQueryParams().getFirst("token");
		Optional<String> token = Optional.ofNullable(bearer(request)).or(() -> Optional.ofNullable(cookie(request, workspaceId))).or(() -> Optional.ofNullable(fromQuery));
		Optional<Instant> expires = token.flatMap(value -> verifier.verify(value, workspaceId));
		if (expires.isEmpty()) {
			return problem(exchange, HttpStatus.UNAUTHORIZED, "A valid workspace token is required");
		}

		// The first visit carries the token in the URL: keep it in a cookie for this workspace, and take it out of the URL.
		if (bearer(request) == null && cookie(request, workspaceId) == null && fromQuery != null) {
			long seconds = Math.max(1, Duration.between(clock.instant(), expires.get()).toSeconds());
			boolean https = "https".equalsIgnoreCase(request.getHeaders().getFirst("X-Forwarded-Proto")) || "https".equals(request.getURI().getScheme());
			exchange.getResponse().addCookie(ResponseCookie.from(cookieName(workspaceId), token.get())
				.path("/workspaces/" + workspaceId + "/").httpOnly(true).secure(https).sameSite("Lax").maxAge(seconds).build());
			return redirect(exchange, "/workspaces/" + workspaceId + rest + queryWithoutToken(request));
		}

		String query = queryWithoutToken(request);
		URI target = UriComponentsBuilder.fromUriString(properties.upstream().replace("{wid}", workspaceId))
			.replacePath(rest).replaceQuery(query.isEmpty() ? null : query.substring(1)).build(true).toUri();
		exchange.getAttributes().put(GATEWAY_REQUEST_URL_ATTR, target);

		// code-server compares the page's origin with the host it is told about (its Host header, kept
		// by the route): tell it the public one, which may have been rewritten by a proxy in front.
		String forwarded = request.getHeaders().getFirst("X-Forwarded-Host");
		String publicHost = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getHeaders().getFirst(HttpHeaders.HOST);
		ServerHttpRequest forwardedRequest = request.mutate().headers(headers -> {
			headers.remove(HttpHeaders.AUTHORIZATION);
			headers.remove(HttpHeaders.COOKIE);
			request.getCookies().forEach((name, cookies) -> {
				if (!name.startsWith("pl_ws_")) {
					cookies.forEach(c -> headers.add(HttpHeaders.COOKIE, new HttpCookie(c.getName(), c.getValue()).toString()));
				}
			});
			if (publicHost != null) {
				headers.set(HttpHeaders.HOST, publicHost);
			}
		}).build();
		return chain.filter(exchange.mutate().request(forwardedRequest).build());
	}

	private static String bearer(ServerHttpRequest request) {
		String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
		return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7) ? header.substring(7).trim() : null;
	}

	private static String cookie(ServerHttpRequest request, String workspaceId) {
		HttpCookie cookie = request.getCookies().getFirst(cookieName(workspaceId));
		return cookie == null ? null : cookie.getValue();
	}

	/** The query string as sent (with its "?"), without the token parameter. */
	private static String queryWithoutToken(ServerHttpRequest request) {
		String query = request.getURI().getRawQuery();
		if (query == null || query.isBlank()) {
			return "";
		}
		StringBuilder kept = new StringBuilder();
		for (String pair : query.split("&")) {
			if (!pair.isEmpty() && !pair.equals("token") && !pair.startsWith("token=")) {
				kept.append(kept.isEmpty() ? "?" : "&").append(pair);
			}
		}
		return kept.toString();
	}

	private static Mono<Void> redirect(ServerWebExchange exchange, String location) {
		exchange.getResponse().setStatusCode(HttpStatus.FOUND);
		exchange.getResponse().getHeaders().set(HttpHeaders.LOCATION, location);
		return exchange.getResponse().setComplete();
	}

	private static Mono<Void> problem(ServerWebExchange exchange, HttpStatus status, String title) {
		exchange.getResponse().setStatusCode(status);
		exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
		DataBuffer body = exchange.getResponse().bufferFactory()
			.wrap("{\"type\":\"about:blank\",\"title\":\"%s\",\"status\":%d}".formatted(title, status.value()).getBytes(StandardCharsets.UTF_8));
		return exchange.getResponse().writeWith(Mono.just(body));
	}

}
