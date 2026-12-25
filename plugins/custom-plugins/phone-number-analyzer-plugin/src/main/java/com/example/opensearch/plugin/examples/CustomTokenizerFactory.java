package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.Tokenizer;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractTokenizerFactory;

public class CustomTokenizerFactory extends AbstractTokenizerFactory {
    private final String customParam;

    public CustomTokenizerFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        super(indexSettings, settings, name); // tokenizers: (indexSettings, settings, name)
        this.customParam = settings.get("custom_param", "default_value");
    }

    @Override
    public Tokenizer create() {
        return new CustomTokenizer();
    }
}
