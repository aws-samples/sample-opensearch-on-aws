package com.example.opensearch.plugin;

import org.apache.lucene.analysis.Tokenizer;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.analysis.AbstractTokenizerFactory;

/**
 * Creates {@link PhoneNumberTokenizer} instances. The constructor signature matches
 * AnalysisModule.AnalysisProvider so it can be registered with a method reference.
 */
public class PhoneNumberTokenizerFactory extends AbstractTokenizerFactory {

    public PhoneNumberTokenizerFactory(IndexSettings indexSettings, Environment env, String name, Settings settings) {
        // Note the argument order for tokenizers: (indexSettings, settings, name)
        super(indexSettings, settings, name);
    }

    @Override
    public Tokenizer create() {
        return new PhoneNumberTokenizer();
    }
}
