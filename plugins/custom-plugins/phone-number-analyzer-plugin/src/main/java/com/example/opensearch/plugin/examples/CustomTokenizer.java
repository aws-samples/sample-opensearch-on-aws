package com.example.opensearch.plugin.examples;

import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;
import org.apache.lucene.analysis.tokenattributes.TypeAttribute;

import java.io.IOException;

/**
 * Example tokenizer from Part 3: splits text on whitespace. Not registered by the plugin.
 */
public final class CustomTokenizer extends Tokenizer {
    // Token attributes are the properties associated with each token
    // CharTermAttribute holds the actual text of the token
    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);

    // OffsetAttribute stores the start and end character positions of the token in the original text
    private final OffsetAttribute offsetAtt = addAttribute(OffsetAttribute.class);

    // TypeAttribute: stores token type (e.g., "<ALPHANUM>", "<NUM>")
    private final TypeAttribute typeAtt = addAttribute(TypeAttribute.class);

    // PositionIncrementAttribute: gap between this token and the previous one
    private final PositionIncrementAttribute posIncrAtt = addAttribute(PositionIncrementAttribute.class);

    private int currentPosition = 0;
    private String inputText;

    @Override
    public boolean incrementToken() throws IOException {
        // clearAttributes() resets all token attributes to their default values
        // This is crucial - must be called before setting new token attributes
        clearAttributes();

        // Read input if not already done
        if (inputText == null) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[1024];
            int numCharsRead;
            while ((numCharsRead = input.read(buffer)) != -1) {
                sb.append(buffer, 0, numCharsRead);
            }
            inputText = sb.toString();
        }

        // Skip leading whitespace
        while (currentPosition < inputText.length() && Character.isWhitespace(inputText.charAt(currentPosition))) {
            currentPosition++;
        }

        if (currentPosition < inputText.length()) {
            // Find next token boundaries
            int start = currentPosition;
            while (currentPosition < inputText.length() && !Character.isWhitespace(inputText.charAt(currentPosition))) {
                currentPosition++;
            }

            // Set the token text
            termAtt.append(inputText, start, currentPosition);

            // Set the character offsets. correctOffset() maps them back to the original
            // text if a character filter changed it before this tokenizer ran.
            offsetAtt.setOffset(correctOffset(start), correctOffset(currentPosition));

            // Set token type (optional)
            typeAtt.setType("<CUSTOM>");

            // Position increment (usually 1, but can be 0 for synonyms)
            posIncrAtt.setPositionIncrement(1);

            return true; // More tokens available
        }

        return false; // No more tokens
    }

    @Override
    public void end() throws IOException {
        super.end();
        // Record the final offset: the end of the input
        int finalOffset = correctOffset(inputText == null ? 0 : inputText.length());
        offsetAtt.setOffset(finalOffset, finalOffset);
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        currentPosition = 0;
        inputText = null;
    }
}
