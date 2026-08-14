package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.ToXMLContentHandler;
import org.springframework.stereotype.Component;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * DOCX extraction via Tika XHTML output. Block boundaries (paragraphs, list items,
 * table cells) are preserved by walking the XHTML; each block becomes a segment whose
 * section is the nearest preceding heading. DOCX has no physical pages, so pageNumber
 * stays null and no page is invented.
 */
@Component
public class DocxExtractor implements DocumentExtractor {

	private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");
	private static final Set<String> BLOCKS = Set.of("p", "li", "td", "th", "blockquote", "pre");

	private final TextNormalizer normalizer;

	public DocxExtractor(TextNormalizer normalizer) {
		this.normalizer = normalizer;
	}

	@Override
	public DocumentType supports() {
		return DocumentType.DOCX;
	}

	@Override
	public List<ExtractedSegment> extract(Path file, DocumentType type) {
		try {
			byte[] bytes = Files.readAllBytes(file);
			ToXMLContentHandler handler = new ToXMLContentHandler();
			AutoDetectParser parser = new AutoDetectParser();
			Metadata metadata = new Metadata();
			parser.parse(new ByteArrayInputStream(bytes), handler, metadata, new ParseContext());
			return walkXhtml(handler.toString());
		} catch (ExtractionException e) {
			throw e;
		} catch (Exception e) {
			throw new ExtractionException("PARSE_FAILURE", "DOCX could not be parsed.", e);
		}
	}

	private List<ExtractedSegment> walkXhtml(String xhtml) throws Exception {
		SAXParserFactory factory = SAXParserFactory.newInstance();
		factory.setNamespaceAware(true);
		SAXParser parser = factory.newSAXParser();
		BlockCollector collector = new BlockCollector(normalizer);
		parser.parse(new InputSource(new StringReader(xhtml)), collector);
		return collector.segments();
	}

	private static final class BlockCollector extends DefaultHandler {

		private final TextNormalizer normalizer;
		private final List<ExtractedSegment> segments = new ArrayList<>();
		private final StringBuilder block = new StringBuilder();
		private boolean inBlock;
		private String pendingHeading;
		private int ordinal;

		private BlockCollector(TextNormalizer normalizer) {
			this.normalizer = normalizer;
		}

		@Override
		public void startElement(String uri, String localName, String qName, Attributes attributes) {
			String tag = localName.toLowerCase();
			if (HEADINGS.contains(tag)) {
				inBlock = true;
			} else if (BLOCKS.contains(tag)) {
				inBlock = true;
			}
		}

		@Override
		public void characters(char[] ch, int start, int length) {
			if (inBlock) {
				block.append(ch, start, length);
			}
		}

		@Override
		public void endElement(String uri, String localName, String qName) {
			String tag = localName.toLowerCase();
			if (HEADINGS.contains(tag)) {
				String headingText = emitBlock();
				if (headingText != null) {
					pendingHeading = headingText;
				}
			} else if (BLOCKS.contains(tag)) {
				emitBlock();
			}
		}

		private String emitBlock() {
			if (!inBlock) {
				return null;
			}
			String text = normalizer.normalize(block.toString()).trim();
			block.setLength(0);
			inBlock = false;
			if (text.isBlank()) {
				return null;
			}
			segments.add(new ExtractedSegment(null, pendingHeading, ordinal++, text));
			return text;
		}

		List<ExtractedSegment> segments() {
			emitBlock();
			return segments;
		}
	}
}