package com.example.docnest.ingestion.extract;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class DocxExtractorTest {

	private final DocxExtractor extractor = new DocxExtractor(new TextNormalizer());

	@TempDir
	Path tempDir;

	@Test
	void extractsParagraphsAndNearestHeadingSections() throws Exception {
		Path docx = tempDir.resolve("policy.docx");
		Files.write(docx, minimalDocx("""
				<w:body>
				  <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Fee Policy</w:t></w:r></w:p>
				  <w:p><w:r><w:t>Late fees apply to all terms.</w:t></w:r></w:p>
				  <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>Term 2</w:t></w:r></w:p>
				  <w:p><w:r><w:t>The late fee for term 2 is 40 dollars.</w:t></w:r></w:p>
				</w:body>
				"""));

		var segments = extractor.extract(docx, com.example.docnest.document.domain.DocumentType.DOCX);

		assertThat(segments).isNotEmpty();
		assertThat(segments).extracting(ExtractedSegment::pageNumber).allMatch(p -> p == null);
		assertThat(segments.get(0).text()).isEqualTo("Fee Policy");
		assertThat(segments.get(1).section()).isEqualTo("Fee Policy");
		assertThat(segments.get(3).section()).isEqualTo("Term 2");
		assertThat(segments.get(3).text()).isEqualTo("The late fee for term 2 is 40 dollars.");
	}

	private static byte[] minimalDocx(String bodyXml) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
			zip.write("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
					  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
					  <Default Extension="xml" ContentType="application/xml"/>
					  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
					</Types>
					""".getBytes());
			zip.closeEntry();

			zip.putNextEntry(new ZipEntry("_rels/.rels"));
			zip.write("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
					  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
					</Relationships>
					""".getBytes());
			zip.closeEntry();

			zip.putNextEntry(new ZipEntry("word/_rels/document.xml.rels"));
			zip.write("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
					  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
					</Relationships>
					""".getBytes());
			zip.closeEntry();

			zip.putNextEntry(new ZipEntry("word/styles.xml"));
			zip.write("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
					  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/></w:style>
					  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/></w:style>
					</w:styles>
					""".getBytes());
			zip.closeEntry();

			zip.putNextEntry(new ZipEntry("word/document.xml"));
			zip.write(("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">%s</w:document>
					""").formatted(bodyXml).getBytes());
			zip.closeEntry();
		}
		return out.toByteArray();
	}
}