package com.example.docnest.common;

import com.example.docnest.common.ApiException.InvalidTenantException;

import java.util.UUID;

public record TenantId(UUID value) {

	public static TenantId parse(String raw) {
		if (raw == null || raw.isBlank()) {
			throw new InvalidTenantException("Missing X-Tenant-Id header.");
		}
		try {
			return new TenantId(UUID.fromString(raw));
		} catch (IllegalArgumentException e) {
			throw new InvalidTenantException("X-Tenant-Id must be a valid UUID.");
		}
	}

	@Override
	public String toString() {
		return value.toString();
	}
}