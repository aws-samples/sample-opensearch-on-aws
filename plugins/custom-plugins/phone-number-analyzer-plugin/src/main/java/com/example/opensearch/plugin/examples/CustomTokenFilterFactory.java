package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.TokenStream;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractTokenFilterFactory;

public class CustomTokenFilterFactory extends AbstractTokenFilterFactory {
    private final String customParam;

    public CustomTokenFilterFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        super(indexSettings, name, settings); // token filters: (indexSettings, name, settings)
        this.customParam = settings.get("custom_param", "default_value");
    }

    @Override
    public TokenStream create(TokenStream tokenStream) {
        return new CustomTokenFilter(tokenStream);
    }
}
