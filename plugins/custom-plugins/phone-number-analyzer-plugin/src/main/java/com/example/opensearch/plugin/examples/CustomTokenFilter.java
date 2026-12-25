package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.KeywordAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Example token filter from Part 3: lowercases terms and adds synonyms for "quick".
 * Not registered by the plugin.
 */
public final class CustomTokenFilter extends TokenFilter {
    // Reuse the same attributes as the tokenizer
    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final PositionIncrementAttribute posIncrAtt = addAttribute(PositionIncrementAttribute.class);
    private final KeywordAttribute keywordAtt = addAttribute(KeywordAttribute.class);

    // State for generating synonyms or expanded tokens
    private State currentState;
    private List<String> synonyms;
    private int synonymIndex;

    public CustomTokenFilter(TokenStream input) {
        super(input);
    }

    @Override
    public boolean incrementToken() throws IOException {
        // First, check if we have pending synonyms to emit
        if (synonyms != null && synonymIndex < synonyms.size()) {
            // Restore the original token's state
            restoreState(currentState);

            // Replace term with synonym
            termAtt.setEmpty().append(synonyms.get(synonymIndex++));

            // Synonyms have position increment 0 (same position as original)
            posIncrAtt.setPositionIncrement(0);

            return true;
        }
        synonyms = null;

        // Get next token from input stream
        if (!input.incrementToken()) {
            return false; // No more tokens
        }

        // KeywordAttribute indicates the token should be left unchanged
        if (keywordAtt.isKeyword()) {
            return true;
        }

        // Example: convert to lowercase and generate synonyms
        String term = termAtt.toString().toLowerCase(Locale.ROOT);
        termAtt.setEmpty().append(term);

        if (term.equals("quick")) {
            // Save state after modification, so synonyms copy the token's offsets and type
            currentState = captureState();
            synonyms = List.of("fast", "rapid", "speedy");
            synonymIndex = 0;
        }

        return true;
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        synonyms = null;
        synonymIndex = 0;
        currentState = null;
    }
}
