package com.example.docnest.common.web;

import tools.jackson.databind.ObjectMapper;
import com.example.docnest.common.ApiException.InvalidTenantException;
import com.example.docnest.common.TenantId;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.OffsetDateTime;

/**
 * Requires {@code X-Tenant-Id} (a UUID) on every {@code /api/v1/**} request and binds
 * it into {@link TenantContext} and the MDC. Missing or malformed values are rejected
 * with a 400 Problem Details body, written before the dispatcher runs.
 */
@Component
public class TenantFilter extends OncePerRequestFilter {

	static final String TENANT_HEADER = "X-Tenant-Id";
	private static final String API_PREFIX = "/api/v1/";

	private final ObjectMapper objectMapper;

	public TenantFilter(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith(API_PREFIX);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		TenantId tenantId;
		try {
			tenantId = TenantId.parse(request.getHeader(TENANT_HEADER));
		} catch (InvalidTenantException e) {
			writeProblem(response, e);
			return;
		}
		TenantContext.set(tenantId);
		MDC.put("tenantId", tenantId.toString());
		try {
			filterChain.doFilter(request, response);
		} finally {
			TenantContext.clear();
			MDC.remove("tenantId");
		}
	}

	private void writeProblem(HttpServletResponse response, InvalidTenantException e) throws IOException {
		response.setStatus(e.getStatus().value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		objectMapper.writeValue(response.getWriter(), new ProblemBody(
				URI.create("https://example.local/problems/" + e.getCode().toLowerCase()),
				e.getTitle(), e.getStatus().value(), e.getDetail(), e.getCode(),
				CorrelationContext.get(), OffsetDateTime.now().toString()));
	}

	record ProblemBody(URI type, String title, int status, String detail, String code,
			String correlationId, String timestamp) {
	}
}