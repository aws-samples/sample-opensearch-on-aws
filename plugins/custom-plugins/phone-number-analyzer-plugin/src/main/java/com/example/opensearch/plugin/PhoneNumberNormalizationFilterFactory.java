package com.example.opensearch.plugin;

import org.apache.lucene.analysis.TokenStream;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractTokenFilterFactory;

/**
 * Creates {@link PhoneNumberNormalizationFilter} instances for filters declared with "type": "phone_normalize".
 */
public class PhoneNumberNormalizationFilterFactory extends AbstractTokenFilterFactory {

    public PhoneNumberNormalizationFilterFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        // Note the argument order for token filters: (indexSettings, name, settings)
        super(indexSettings, name, settings);
    }

    @Override
    public TokenStream create(TokenStream tokenStream) {
        return new PhoneNumberNormalizationFilter(tokenStream);
    }
}
