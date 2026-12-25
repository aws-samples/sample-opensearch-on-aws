package com.example.opensearch.plugin;

import org.apache.lucene.analysis.TokenStream;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractTokenFilterFactory;

/**
 * Creates {@link PhoneNumberNormalizationFilter} instances. Setting: generate_formats (default false).
 */
public class PhoneNumberNormalizationFilterFactory extends AbstractTokenFilterFactory {

    private final boolean generateMultipleFormats;

    public PhoneNumberNormalizationFilterFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        // Note the argument order for token filters: (indexSettings, name, settings)
        super(indexSettings, name, settings);
        this.generateMultipleFormats = settings.getAsBoolean("generate_formats", false);
    }

    @Override
    public TokenStream create(TokenStream tokenStream) {
        return new PhoneNumberNormalizationFilter(tokenStream, generateMultipleFormats);
    }
}
