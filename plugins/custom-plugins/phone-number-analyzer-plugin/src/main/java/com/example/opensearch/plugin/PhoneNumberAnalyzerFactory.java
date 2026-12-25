package com.example.opensearch.plugin;

import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractIndexAnalyzerProvider;

/**
 * Provides {@link PhoneNumberAnalyzer} for analyzers declared with "type": "phone_analyzer".
 * Setting: generate_formats (default false).
 */
public class PhoneNumberAnalyzerFactory extends AbstractIndexAnalyzerProvider<PhoneNumberAnalyzer> {

    private final PhoneNumberAnalyzer analyzer;

    public PhoneNumberAnalyzerFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        super(indexSettings, name, settings);
        this.analyzer = new PhoneNumberAnalyzer(settings.getAsBoolean("generate_formats", false));
    }

    @Override
    public PhoneNumberAnalyzer get() {
        return analyzer;
    }
}
