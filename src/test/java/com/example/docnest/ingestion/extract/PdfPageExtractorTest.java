package com.example.docnest.ingestion.extract;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfPageExtractorTest {

	private final PdfPageExtractor extractor = new PdfPageExtractor(new TextNormalizer());

	@TempDir
	Path tempDir;

	@Test
	void extractsRealOneBasedPageNumbers() throws Exception {
		Path pdf = createPdf(new String[] { "Page one content here.", "Page two content here.",
				"Page three content here." });

		var segments = extractor.extract(pdf, com.example.docnest.document.domain.DocumentType.PDF);

		assertThat(segments).hasSize(3);
		assertThat(segments).extracting(ExtractedSegment::pageNumber).containsExactly(1, 2, 3);
		assertThat(segments).extracting(ExtractedSegment::ordinal).containsExactly(0, 1, 2);
		assertThat(segments.get(0).text()).contains("Page one");
		assertThat(segments.get(2).text()).contains("Page three");
		assertThat(segments).allMatch(s -> s.section() == null);
	}

	@Test
	void encryptedPdfFailsWithClearReason() throws Exception {
		Path pdf = tempDir.resolve("protected.pdf");
		try (PDDocument document = new PDDocument()) {
			document.addPage(new PDPage());
			AccessPermission permission = new AccessPermission();
			StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-pass", "user-pass", permission);
			policy.setEncryptionKeyLength(128);
			document.protect(policy);
			document.save(pdf.toFile());
		}

		assertThatThrownBy(() -> extractor.extract(pdf, com.example.docnest.document.domain.DocumentType.PDF))
				.isInstanceOf(ExtractionException.class)
				.hasMessageContaining("Password-protected");
	}

	@Test
	void corruptPdfFailsWithParseFailure() throws Exception {
		Path pdf = tempDir.resolve("corrupt.pdf");
		java.nio.file.Files.writeString(pdf, "this is not a pdf");

		assertThatThrownBy(() -> extractor.extract(pdf, com.example.docnest.document.domain.DocumentType.PDF))
				.isInstanceOf(ExtractionException.class)
				.satisfies(e -> assertThat(((ExtractionException) e).getCode()).isEqualTo("PARSE_FAILURE"));
	}

	private Path createPdf(String[] pages) throws Exception {
		Path pdf = tempDir.resolve("fixture.pdf");
		try (PDDocument document = new PDDocument()) {
			for (String text : pages) {
				PDPage page = new PDPage(PDRectangle.A4);
				document.addPage(page);
				try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
					stream.beginText();
					stream.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
							org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
					stream.newLineAtOffset(50, 700);
					stream.showText(text);
					stream.endText();
				}
			}
			document.save(pdf.toFile());
		}
		assertThat(Loader.loadPDF(pdf.toFile()).getNumberOfPages()).isEqualTo(pages.length);
		return pdf;
	}
}