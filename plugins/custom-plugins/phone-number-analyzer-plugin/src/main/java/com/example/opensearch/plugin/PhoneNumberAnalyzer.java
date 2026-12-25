package com.example.opensearch.plugin;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;

/**
 * Custom analyzer that combines phone number tokenization and normalization.
 */
public class PhoneNumberAnalyzer extends Analyzer {
    
    private final boolean generateMultipleFormats;
    
    public PhoneNumberAnalyzer(boolean generateMultipleFormats) {
        this.generateMultipleFormats = generateMultipleFormats;
    }
    
    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        Tokenizer tokenizer = new PhoneNumberTokenizer();
        TokenStream filter = new PhoneNumberNormalizationFilter(tokenizer, generateMultipleFormats);
        return new TokenStreamComponents(tokenizer, filter);
    }
}