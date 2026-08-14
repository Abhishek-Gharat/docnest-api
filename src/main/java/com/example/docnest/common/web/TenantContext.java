package com.example.docnest.common.web;

import com.example.docnest.common.TenantId;

/**
 * Holds the tenant bound to the current request. Populated by {@link TenantFilter}
 * and cleared after the request completes.
 */
public final class TenantContext {

	private static final ThreadLocal<TenantId> CURRENT = new ThreadLocal<>();

	private TenantContext() {
	}

	public static void set(TenantId tenantId) {
		CURRENT.set(tenantId);
	}

	public static TenantId get() {
		TenantId tenantId = CURRENT.get();
		if (tenantId == null) {
			throw new IllegalStateException("No tenant bound to the current request");
		}
		return tenantId;
	}

	public static void clear() {
		CURRENT.remove();
	}
}