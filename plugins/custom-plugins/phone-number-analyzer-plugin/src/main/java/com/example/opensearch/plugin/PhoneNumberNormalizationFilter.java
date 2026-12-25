package com.example.opensearch.plugin;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.TypeAttribute;

import java.io.IOException;

/**
 * Normalizes {@code <PHONE>} tokens to 10 digits: (555) 123-4567, 555.123.4567 and +1-555-123-4567
 * all become 5551234567. Use it on both the index and the search side, so a search in any format
 * finds a number indexed in any other format. Other tokens pass through unchanged.
 */
public final class PhoneNumberNormalizationFilter extends TokenFilter {

    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final TypeAttribute typeAtt = addAttribute(TypeAttribute.class);

    public PhoneNumberNormalizationFilter(TokenStream input) {
        super(input);
    }

    @Override
    public boolean incrementToken() throws IOException {
        if (input.incrementToken() == false) {
            return false;
        }
        if ("<PHONE>".equals(typeAtt.type())) {
            String digits = normalize(termAtt.toString());
            if (digits != null) {
                termAtt.setEmpty().append(digits);
            }
        }
        return true;
    }

    /** Returns the 10-digit form, or null if the input is not a 10-digit (or 1 + 10-digit) number. */
    static String normalize(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() == 11 && digits.startsWith("1")) {
            digits = digits.substring(1);
        }
        return digits.length() == 10 ? digits : null;
    }
}
