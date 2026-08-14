package com.example.docnest;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class TestFiles {

	private TestFiles() {
	}

	public static MockMultipartFile textFile(String name, String content) {
		return new MockMultipartFile("file", name, "text/plain", content.getBytes(StandardCharsets.UTF_8));
	}

	public static MockMultipartFile markdownFile(String name, String content) {
		return new MockMultipartFile("file", name, "text/markdown", content.getBytes(StandardCharsets.UTF_8));
	}

	public static MockMultipartFile pdfFile(String name, String... pages) {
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
			byte[] bytes;
			try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
				document.save(out);
				bytes = out.toByteArray();
			}
			return new MockMultipartFile("file", name, "application/pdf", bytes);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public static MockMultipartFile docxFile(String name, String bodyXml) {
		try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				ZipOutputStream zip = new ZipOutputStream(out)) {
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
			zip.putNextEntry(new ZipEntry("word/document.xml"));
			zip.write(("""
					<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
					<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">%s</w:document>
					""").formatted(bodyXml).getBytes());
			zip.closeEntry();
			return new MockMultipartFile("file", name,
					"application/vnd.openxmlformats-officedocument.wordprocessingml.document", out.toByteArray());
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public static byte[] pdfBytes(String... pages) throws Exception {
		MockMultipartFile file = pdfFile("fixture.pdf", pages);
		return file.getBytes();
	}

	public static int pageCount(byte[] pdfBytes) throws Exception {
		try (PDDocument document = Loader.loadPDF(pdfBytes)) {
			return document.getNumberOfPages();
		}
	}
}