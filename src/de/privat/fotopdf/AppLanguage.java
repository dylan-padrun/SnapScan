package de.privat.fotopdf;

import java.util.Locale;

final class AppLanguage {
    private AppLanguage() {}

    static Locale resolve(String choice, Locale device) {
        if ("de".equals(choice)) return Locale.GERMAN;
        if ("en".equals(choice)) return Locale.ENGLISH;
        String language = device.getLanguage();
        return "de".equals(language) || "en".equals(language) ? device : Locale.ENGLISH;
    }
}
