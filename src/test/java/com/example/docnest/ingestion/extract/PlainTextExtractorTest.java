package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlainTextExtractorTest {

	private final PlainTextExtractor extractor = new PlainTextExtractor(new TextNormalizer());

	@TempDir
	Path tempDir;

	@Test
	void txtSplitsOnBlankLineParagraphs() throws Exception {
		Path txt = tempDir.resolve("notes.txt");
		Files.writeString(txt, "First paragraph here.\n\nSecond paragraph here.\n\nThird.");

		var segments = extractor.extract(txt, DocumentType.TXT);

		assertThat(segments).hasSize(3);
		assertThat(segments).extracting(ExtractedSegment::pageNumber).allMatch(p -> p == null);
		assertThat(segments.get(0).text()).isEqualTo("First paragraph here.");
	}

	@Test
	void crlfAndControlCharactersAreNormalized() throws Exception {
		Path txt = tempDir.resolve("windows.txt");
		Files.writeString(txt, "Line one\r\n\r\nLine\u0000two\u200B");

		var segments = extractor.extract(txt, DocumentType.TXT);
		assertThat(segments).hasSize(2);
		assertThat(segments.get(0).text()).isEqualTo("Line one");
		assertThat(segments.get(1).text()).isEqualTo("Linetwo");
	}

	@Test
	void binaryContentIsRejectedDespiteTxtName() throws Exception {
		byte[] binary = new byte[400];
		for (int i = 0; i < binary.length; i++) {
			binary[i] = (byte) (i % 5 == 0 ? 0x01 : 0x41);
		}
		Path txt = tempDir.resolve("fake.txt");
		Files.write(txt, binary);

		assertThatThrownBy(() -> extractor.extract(txt, DocumentType.TXT))
				.isInstanceOf(ExtractionException.class)
				.satisfies(e -> assertThat(((ExtractionException) e).getCode()).isEqualTo("BINARY_CONTENT"));
	}

	@Test
	void invalidUtf8IsRejected() throws Exception {
		Path txt = tempDir.resolve("bad.txt");
		Files.write(txt, new byte[] { (byte) 0xC3, (byte) 0x28, 0x41, 0x41, 0x41 });

		assertThatThrownBy(() -> extractor.extract(txt, DocumentType.TXT))
				.isInstanceOf(ExtractionException.class)
				.satisfies(e -> assertThat(((ExtractionException) e).getCode()).isEqualTo("BINARY_CONTENT"));
	}

	@Test
	void markdownPreservesHeadingSections() throws Exception {
		Path md = tempDir.resolve("policy.md");
		Files.writeString(md, """
				# Fee Policy

				Late fees apply to all terms.

				## Term 2

				The late fee for term 2 is 40 dollars.
				""", StandardCharsets.UTF_8);

		var segments = extractor.extract(md, DocumentType.MARKDOWN);

		assertThat(segments).hasSize(4);
		assertThat(segments.get(0).text()).isEqualTo("Fee Policy");
		assertThat(segments.get(0).section()).isEqualTo("Fee Policy");
		assertThat(segments.get(1).section()).isEqualTo("Fee Policy");
		assertThat(segments.get(2).text()).isEqualTo("Term 2");
		assertThat(segments.get(3).section()).isEqualTo("Term 2");
	}

	@Test
	void emptyTextYieldsNoSegments() throws Exception {
		Path txt = tempDir.resolve("empty.txt");
		Files.writeString(txt, "   \n\n  ");

		assertThat(extractor.extract(txt, DocumentType.TXT)).isEmpty();
	}
}