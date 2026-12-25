package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.DelegatingAnalyzerWrapper;

import java.util.Map;

/**
 * Example analyzer wrapper: picks an analyzer from the field name suffix ("title.en", "title.fr").
 */
public final class MultiLanguageAnalyzer extends DelegatingAnalyzerWrapper {
    private final Map<String, Analyzer> languageAnalyzers;
    private final String defaultLanguage;

    public MultiLanguageAnalyzer(Map<String, Analyzer> languageAnalyzers, String defaultLanguage) {
        super(PER_FIELD_REUSE_STRATEGY);
        this.languageAnalyzers = languageAnalyzers;
        this.defaultLanguage = defaultLanguage;
    }

    @Override
    protected Analyzer getWrappedAnalyzer(String fieldName) {
        // Extract language from field name (e.g., "title.en", "title.fr")
        int dotIndex = fieldName.lastIndexOf('.');
        String language = dotIndex > 0 ? fieldName.substring(dotIndex + 1) : defaultLanguage;
        return languageAnalyzers.getOrDefault(language, languageAnalyzers.get(defaultLanguage));
    }
}
