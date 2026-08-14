package com.example.docnest.ingestion.chunk;

import com.example.docnest.ingestion.extract.ExtractedSegment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Recursive page/section-aware chunker. Targets 450 tokens per chunk, never exceeds a
 * 600-token hard maximum (except single unsplittable token sequences, which are hard
 * split), and carries a 75-token overlap into the next chunk within the same page.
 * PDF page boundaries are never crossed. Indexes are stable and deterministic.
 */
@Component
public class RecursiveChunker {

	private final int targetTokens;
	private final int maxTokens;
	private final int overlapTokens;

	public RecursiveChunker() {
		this(450, 600, 75);
	}

	public RecursiveChunker(int targetTokens, int maxTokens, int overlapTokens) {
		this.targetTokens = targetTokens;
		this.maxTokens = maxTokens;
		this.overlapTokens = overlapTokens;
	}

	public List<Chunk> chunk(List<ExtractedSegment> segments) {
		List<Chunk> chunks = new ArrayList<>();
		StringBuilder buffer = new StringBuilder();
		Integer bufferPage = null;
		String bufferSection = null;
		int index = 0;

		for (ExtractedSegment segment : segments) {
			if (!buffer.isEmpty() && !Objects.equals(segment.pageNumber(), bufferPage)) {
				index = flush(chunks, buffer, bufferPage, bufferSection, index, false, 0);
				bufferSection = null;
			}
			bufferPage = segment.pageNumber();
			if (buffer.isEmpty()) {
				bufferSection = segment.section();
			} else if (segment.section() != null) {
				bufferSection = segment.section();
			}

			List<String> parts = splitParts(segment.text(), maxTokens * 4);
			for (int i = 0; i < parts.size(); i++) {
				String part = parts.get(i);
				if (!buffer.isEmpty() && buffer.length() + 1 + part.length() > maxTokens * 4) {
					index = flush(chunks, buffer, bufferPage, bufferSection, index, true, overlapTokens * 4);
				}
				if (!buffer.isEmpty()) {
					buffer.append(' ');
				}
				buffer.append(part);
				if (TokenEstimator.estimate(buffer.toString()) >= targetTokens && i < parts.size() - 1) {
					index = flush(chunks, buffer, bufferPage, bufferSection, index, true, overlapTokens * 4);
				}
			}
		}
		if (!buffer.isEmpty()) {
			index = flush(chunks, buffer, bufferPage, bufferSection, index, false, 0);
		}
		return chunks;
	}

	private int flush(List<Chunk> chunks, StringBuilder buffer, Integer page, String section, int index,
			boolean carryOverlap, int overlapChars) {
		String content = buffer.toString().trim();
		buffer.setLength(0);
		if (content.isEmpty()) {
			return index;
		}
		chunks.add(new Chunk(index++, content, page, section, TokenEstimator.estimate(content)));

		String carried = "";
		if (carryOverlap && TokenEstimator.estimate(content) > overlapTokens) {
			int start = content.length() - overlapChars;
			if (start > 0) {
				int space = content.indexOf(' ', start);
				start = space >= 0 ? space + 1 : content.length();
			}
			carried = start > 0 && start < content.length() ? content.substring(start) : "";
		}
		if (!carried.isBlank()) {
			buffer.append(carried.trim());
		}
		return index;
	}

	private static List<String> splitParts(String text, int maxChars) {
		List<String> parts = new ArrayList<>();
		String remaining = text == null ? "" : text.trim();
		while (remaining.length() > maxChars) {
			String window = remaining.substring(0, maxChars);
			int cut = window.lastIndexOf(' ');
			if (cut < maxChars / 2) {
				cut = maxChars;
			}
			parts.add(window.substring(0, cut).trim());
			remaining = remaining.substring(cut).trim();
		}
		if (!remaining.isBlank()) {
			parts.add(remaining);
		}
		return parts;
	}
}