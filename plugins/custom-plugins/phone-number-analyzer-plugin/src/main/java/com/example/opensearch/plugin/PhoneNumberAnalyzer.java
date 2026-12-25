package com.example.opensearch.plugin;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;

/**
 * Analyzer that extracts phone numbers from text with {@link PhoneNumberTokenizer} and normalizes
 * them to 10 digits with {@link PhoneNumberNormalizationFilter}.
 */
public class PhoneNumberAnalyzer extends Analyzer {

    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        Tokenizer tokenizer = new PhoneNumberTokenizer();
        TokenStream filter = new PhoneNumberNormalizationFilter(tokenizer);
        return new TokenStreamComponents(tokenizer, filter);
    }
}
