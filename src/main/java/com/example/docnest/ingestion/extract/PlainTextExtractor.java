package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TXT and Markdown extraction with strict UTF-8 decoding. TXT splits on blank-line
 * paragraphs; Markdown splits on heading hierarchy while retaining heading text.
 * Binary or control-heavy content is rejected despite a .txt/.md name.
 */
@Component
public class PlainTextExtractor implements DocumentExtractor {

	private static final Pattern MARKDOWN_HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");
	private static final double CONTROL_RATIO_LIMIT = 0.10;

	private final TextNormalizer normalizer;

	public PlainTextExtractor(TextNormalizer normalizer) {
		this.normalizer = normalizer;
	}

	@Override
	public DocumentType supports() {
		return DocumentType.TXT;
	}

	@Override
	public List<ExtractedSegment> extract(Path file, DocumentType type) {
		try {
			String text = decodeStrict(file);
			if (isControlHeavy(text)) {
				throw new ExtractionException("BINARY_CONTENT",
						"File is binary or control-heavy despite its text extension.");
			}
			String normalized = normalizer.normalize(text);
			return type == DocumentType.MARKDOWN ? markdown(normalized) : paragraphs(normalized);
		} catch (CharacterCodingException e) {
			throw new ExtractionException("BINARY_CONTENT", "File is not valid UTF-8 text.", e);
		} catch (ExtractionException e) {
			throw e;
		} catch (Exception e) {
			throw new ExtractionException("PARSE_FAILURE", "Text file could not be read.", e);
		}
	}

	private String decodeStrict(Path file) throws Exception {
		byte[] bytes = Files.readAllBytes(file);
		return StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(bytes))
				.toString();
	}

	private boolean isControlHeavy(String text) {
		if (text.isEmpty()) {
			return false;
		}
		int controls = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if ((c < 0x20 && c != '\n' && c != '\t' && c != '\r') || c == 0x7F
					|| (c >= 0x80 && c < 0xA0)) {
				controls++;
			}
		}
		return (double) controls / text.length() > CONTROL_RATIO_LIMIT;
	}

	private List<ExtractedSegment> paragraphs(String text) {
		List<ExtractedSegment> segments = new ArrayList<>();
		int ordinal = 0;
		for (String raw : text.split("\n\\s*\n")) {
			String paragraph = raw.trim();
			if (!paragraph.isBlank()) {
				segments.add(new ExtractedSegment(null, null, ordinal++, paragraph));
			}
		}
		return segments;
	}

	private List<ExtractedSegment> markdown(String text) {
		List<ExtractedSegment> segments = new ArrayList<>();
		String section = null;
		StringBuilder paragraph = new StringBuilder();
		int ordinal = 0;
		for (String line : text.split("\n")) {
			Matcher matcher = MARKDOWN_HEADING.matcher(line.trim());
			if (matcher.matches()) {
				if (!paragraph.isEmpty()) {
					segments.add(new ExtractedSegment(null, section, ordinal++, paragraph.toString().trim()));
					paragraph.setLength(0);
				}
				String heading = matcher.group(2).trim();
				segments.add(new ExtractedSegment(null, heading, ordinal++, heading));
				section = heading;
				continue;
			}
			if (!line.isBlank()) {
				if (!paragraph.isEmpty()) {
					paragraph.append(' ');
				}
				paragraph.append(line.trim());
			}
		}
		if (!paragraph.isEmpty()) {
			segments.add(new ExtractedSegment(null, section, ordinal++, paragraph.toString().trim()));
		}
		return segments;
	}
}