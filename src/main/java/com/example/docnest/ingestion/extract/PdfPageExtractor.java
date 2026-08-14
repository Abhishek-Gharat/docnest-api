package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Page-preserving PDF extraction: each page is stripped separately so real 1-based
 * page numbers survive into chunks. Encrypted PDFs fail with a clear reason.
 */
@Component
public class PdfPageExtractor implements DocumentExtractor {

	private final TextNormalizer normalizer;

	public PdfPageExtractor(TextNormalizer normalizer) {
		this.normalizer = normalizer;
	}

	@Override
	public DocumentType supports() {
		return DocumentType.PDF;
	}

	@Override
	public List<ExtractedSegment> extract(Path file, DocumentType type) {
		List<ExtractedSegment> segments = new ArrayList<>();
		try (PDDocument document = Loader.loadPDF(file.toFile())) {
			if (document.isEncrypted()) {
				throw new ExtractionException("ENCRYPTED_PDF",
						"Password-protected PDFs are not supported.");
			}
			PDFTextStripper stripper = new PDFTextStripper();
			int ordinal = 0;
			for (int page = 1; page <= document.getNumberOfPages(); page++) {
				stripper.setStartPage(page);
				stripper.setEndPage(page);
				String text = normalizer.normalize(stripper.getText(document));
				if (!text.isBlank()) {
					segments.add(new ExtractedSegment(page, null, ordinal++, text));
				}
			}
			return segments;
		} catch (InvalidPasswordException e) {
			throw new ExtractionException("ENCRYPTED_PDF",
					"Password-protected PDFs are not supported.", e);
		} catch (ExtractionException e) {
			throw e;
		} catch (Exception e) {
			throw new ExtractionException("PARSE_FAILURE", "PDF could not be parsed.", e);
		}
	}
}