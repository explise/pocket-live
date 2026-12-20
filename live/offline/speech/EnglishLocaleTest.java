package com.pocketharness.live;

import java.util.Arrays;
import java.util.Collections;

public final class EnglishLocaleTest {
    public static void main(String[] args){
        assert "en-IN".equals(EnglishLocale.choose("en-US",Arrays.asList("en-IN")));
        assert "en-IN".equals(EnglishLocale.choose("EN_in",Arrays.asList("en-US","en_in")));
        assert "en-GB".equals(EnglishLocale.choose("en-GB",Arrays.asList("fr-FR","en-US","en-GB")));
        assert "en-US".equals(EnglishLocale.choose("en-GB",Arrays.asList("fr-FR","en-AU","en-US")));
        assert EnglishLocale.choose("hi-IN",Arrays.asList(null,"hi-IN","en-123","eng"))==null;
        assert EnglishLocale.choose(null,Collections.emptyList())==null;
        System.out.println("Installed English locale selection passed");
    }
}
