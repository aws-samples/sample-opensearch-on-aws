package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.core.KeywordAnalyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.opensearch.test.OpenSearchTokenStreamTestCase;

import java.io.IOException;
import java.io.StringReader;
import java.util.Map;

/**
 * Tests for the example tokenizer, token filter and analyzer wrapper in the examples package.
 */
public class ExampleAnalysisComponentsTest extends OpenSearchTokenStreamTestCase {

    public void testCustomTokenizerSplitsOnWhitespace() throws IOException {
        Tokenizer tokenizer = new CustomTokenizer();
        tokenizer.setReader(new StringReader("  The Quick  fox "));
        assertTokenStreamContents(
            tokenizer,
            new String[] { "The", "Quick", "fox" },
            new int[] { 2, 6, 13 },
            new int[] { 5, 11, 16 },
            new String[] { "<CUSTOM>", "<CUSTOM>", "<CUSTOM>" },
            new int[] { 1, 1, 1 },
            17 // final offset: the end of the input
        );
    }

    public void testCustomTokenFilterLowercasesAndAddsSynonyms() throws IOException {
        Tokenizer tokenizer = new CustomTokenizer();
        tokenizer.setReader(new StringReader("The Quick fox"));
        assertTokenStreamContents(
            new CustomTokenFilter(tokenizer),
            new String[] { "the", "quick", "fast", "rapid", "speedy", "fox" },
            new int[] { 0, 4, 4, 4, 4, 10 },
            new int[] { 3, 9, 9, 9, 9, 13 },
            new int[] { 1, 1, 0, 0, 0, 1 } // synonyms share the position of "quick"
        );
    }

    public void testMultiLanguageAnalyzerPicksAnalyzerByFieldSuffix() throws IOException {
        Map<String, Analyzer> analyzers = Map.of("en", new StandardAnalyzer(), "raw", new KeywordAnalyzer());
        try (MultiLanguageAnalyzer analyzer = new MultiLanguageAnalyzer(analyzers, "en")) {
            assertTokenStreamContents(analyzer.tokenStream("title.en", "Hello World"), new String[] { "hello", "world" });
            assertTokenStreamContents(analyzer.tokenStream("title.raw", "Hello World"), new String[] { "Hello World" });
            // No suffix, or an unknown one, falls back to the default language
            assertTokenStreamContents(analyzer.tokenStream("title", "Hello World"), new String[] { "hello", "world" });
        }
    }
}
