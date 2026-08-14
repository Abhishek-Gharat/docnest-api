package com.example.docnest.ingestion.chunk;

import com.example.docnest.ingestion.extract.ExtractedSegment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecursiveChunkerTest {

	private final RecursiveChunker chunker = new RecursiveChunker();

	/** Exactly 4 chars per token for deterministic arithmetic. */
	private static String tokens(int count) {
		return "x".repeat(count * 4);
	}

	private static String words(int count) {
		return words(count, "word");
	}

	private static String words(int count, String prefix) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < count; i++) {
			sb.append(prefix).append(i).append(' ');
		}
		return sb.toString();
	}

	@Test
	void emptyInputProducesNoChunks() {
		assertThat(chunker.chunk(List.of())).isEmpty();
	}

	@Test
	void whitespaceInputProducesNoChunks() {
		List<ExtractedSegment> segments = List.of(new ExtractedSegment(null, null, 0, "   \n\t  "));
		assertThat(chunker.chunk(segments)).isEmpty();
	}

	@Test
	void singleWordProducesOneChunk() {
		List<Chunk> chunks = chunker.chunk(List.of(new ExtractedSegment(null, null, 0, "hello")));
		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).content()).isEqualTo("hello");
		assertThat(chunks.get(0).index()).isZero();
		assertThat(chunks.get(0).tokenCount()).isEqualTo(TokenEstimator.estimate("hello"));
	}

	@Test
	void belowTargetStaysOneChunk() {
		List<Chunk> chunks = chunker.chunk(
				List.of(new ExtractedSegment(null, null, 0, tokens(100))));
		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).tokenCount()).isEqualTo(100);
	}

	@Test
	void exactlyTargetIsOneChunk() {
		List<Chunk> chunks = chunker.chunk(
				List.of(new ExtractedSegment(null, null, 0, tokens(450))));
		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).tokenCount()).isEqualTo(450);
	}

	@Test
	void justAboveTargetStaysWithinHardMaximum() {
		List<Chunk> chunks = chunker.chunk(
				List.of(new ExtractedSegment(null, null, 0, tokens(451))));
		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).tokenCount()).isEqualTo(451);
		assertThat(chunks.get(0).tokenCount()).isLessThanOrEqualTo(600);
	}

	@Test
	void muchLargerInputNeverExceedsHardMaximum() {
		List<Chunk> chunks = chunker.chunk(
				List.of(new ExtractedSegment(null, null, 0, words(2000))));
		assertThat(chunks).isNotEmpty();
		for (Chunk chunk : chunks) {
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(600);
			assertThat(chunk.content()).isNotBlank();
		}
	}

	@Test
	void carriesOverlapIntoNextChunkWithinSamePage() {
		List<Chunk> chunks = chunker.chunk(
				List.of(new ExtractedSegment(null, null, 0, words(1500))));
		assertThat(chunks).hasSizeGreaterThan(1);
		for (int i = 1; i < chunks.size(); i++) {
			Chunk previous = chunks.get(i - 1);
			if (previous.tokenCount() <= 75) {
				continue;
			}
			String tail = previous.content().substring(Math.max(0, previous.content().length() - 300));
			int space = tail.indexOf(' ');
			String expectedPrefix = (space >= 0 ? tail.substring(space + 1) : tail).trim();
			assertThat(chunks.get(i).content()).startsWith(expectedPrefix);
		}
	}

	@Test
	void indexesAreDeterministic() {
		List<ExtractedSegment> segments = List.of(
				new ExtractedSegment(1, null, 0, words(700)),
				new ExtractedSegment(2, null, 1, words(700)),
				new ExtractedSegment(3, null, 2, words(120)));
		List<Chunk> first = chunker.chunk(segments);
		List<Chunk> second = chunker.chunk(segments);
		assertThat(first).isEqualTo(second);
		assertThat(first.stream().map(Chunk::index).toList())
				.isEqualTo(java.util.stream.IntStream.range(0, first.size()).boxed().toList());
	}

	@Test
	void neverCrossesPdfPageBoundaries() {
		List<ExtractedSegment> segments = List.of(
				new ExtractedSegment(1, null, 0, words(500)),
				new ExtractedSegment(2, null, 1, words(500, "p2word")));
		List<Chunk> chunks = chunker.chunk(segments);
		assertThat(chunks).extracting(Chunk::pageNumber).contains(1, 2);
		Chunk firstPage2 = chunks.stream().filter(c -> c.pageNumber() == 2).findFirst().orElseThrow();
		// No overlap is carried across the page boundary: the next page starts cleanly.
		assertThat(firstPage2.content()).startsWith("p2word0");
		for (Chunk chunk : chunks) {
			if (chunk.pageNumber() == 1) {
				assertThat(chunk.content()).doesNotContain("p2word");
			} else {
				assertThat(chunk.content()).doesNotContain(" word");
			}
		}
	}

	@Test
	void unicodeTextChunksWithoutErrors() {
		String cjk = "学".repeat(6000);
		List<Chunk> chunks = chunker.chunk(List.of(new ExtractedSegment(null, null, 0, cjk)));
		assertThat(chunks).isNotEmpty();
		for (Chunk chunk : chunks) {
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(600);
		}
		assertThat(chunks.stream().map(Chunk::content).reduce("", String::concat).length())
				.isGreaterThan(5000);
	}

	@Test
	void singleUnsplitTokenSequenceIsHardSplit() {
		String longToken = "x".repeat(3000);
		List<Chunk> chunks = chunker.chunk(List.of(new ExtractedSegment(null, null, 0, longToken)));
		assertThat(chunks).hasSizeGreaterThan(1);
		for (Chunk chunk : chunks) {
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(600);
		}
	}

	@Test
	void pageNumberAndSectionFlowIntoChunks() {
		List<ExtractedSegment> segments = List.of(
				new ExtractedSegment(1, "Fees", 0, "Late fees are charged per term."),
				new ExtractedSegment(1, "Fees", 1, "Term 2 late fee is 40 dollars."));
		List<Chunk> chunks = chunker.chunk(segments);
		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).pageNumber()).isEqualTo(1);
		assertThat(chunks.get(0).section()).isEqualTo("Fees");
	}

	@Test
	void longSentenceIsSplitOnTokenWindowFallback() {
		String longSentence = "sentence ".repeat(700);
		List<Chunk> chunks = chunker.chunk(List.of(new ExtractedSegment(null, null, 0, longSentence)));
		assertThat(chunks).hasSizeGreaterThan(1);
	}
}