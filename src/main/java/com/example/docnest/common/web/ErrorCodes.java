package com.example.docnest.common.web;

public final class ErrorCodes {

	public static final String INVALID_TENANT = "INVALID_TENANT";
	public static final String INVALID_REQUEST = "INVALID_REQUEST";
	public static final String UNSUPPORTED_DOCUMENT_TYPE = "UNSUPPORTED_DOCUMENT_TYPE";
	public static final String DOCUMENT_TOO_LARGE = "DOCUMENT_TOO_LARGE";
	public static final String EMPTY_DOCUMENT = "EMPTY_DOCUMENT";
	public static final String DOCUMENT_NOT_FOUND = "DOCUMENT_NOT_FOUND";
	public static final String INVALID_SORT = "INVALID_SORT";
	public static final String INGESTION_QUEUE_FULL = "INGESTION_QUEUE_FULL";
	public static final String MODEL_PROVIDER_UNAVAILABLE = "MODEL_PROVIDER_UNAVAILABLE";
	public static final String MODEL_RESPONSE_INVALID = "MODEL_RESPONSE_INVALID";
	public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

	private ErrorCodes() {
	}
}