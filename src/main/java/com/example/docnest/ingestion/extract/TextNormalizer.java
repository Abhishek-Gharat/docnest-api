package com.example.docnest.ingestion.extract;

import org.springframework.stereotype.Component;

import java.text.Normalizer;

/**
 * NFC normalization, CRLF handling, horizontal whitespace collapsing, and removal of
 * control/zero-width characters. Paragraph boundaries (newlines) are preserved and
 * pages are never merged.
 */
@Component
public class TextNormalizer {

	public String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		String text = Normalizer.normalize(raw, Normalizer.Form.NFC);
		StringBuilder out = new StringBuilder(text.length());
		char[] chars = text.toCharArray();
		boolean inHorizontalWhitespace = false;
		for (int i = 0; i < chars.length; i++) {
			char c = chars[i];
			if (c == '\r') {
				if (i + 1 < chars.length && chars[i + 1] == '\n') {
					continue;
				}
				c = '\n';
			}
			if (c == '\n' || c == '\t') {
				out.append(c);
				inHorizontalWhitespace = false;
				continue;
			}
			if (c == ' ' || c == '\u00A0' || c == '\u2007' || c == '\u202F'
					|| Character.isWhitespace(c)) {
				if (!inHorizontalWhitespace) {
					out.append(' ');
				}
				inHorizontalWhitespace = true;
				continue;
			}
			if (isForbidden(c)) {
				continue;
			}
			inHorizontalWhitespace = false;
			out.append(c);
		}
		return out.toString();
	}

	private static boolean isForbidden(char c) {
		int type = Character.getType(c);
		return type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE;
	}
}