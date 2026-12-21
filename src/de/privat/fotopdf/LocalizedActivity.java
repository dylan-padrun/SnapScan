package de.privat.fotopdf;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

abstract class LocalizedActivity extends Activity {
    private static final String PREFERENCES = "appearance";
    private static final String LANGUAGE = "language";

    private static String preference(Context context) {
        return context.getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString(LANGUAGE, "");
    }

    @Override protected void attachBaseContext(Context base) {
        Locale device = base.getResources().getConfiguration().getLocales().get(0);
        Configuration override = new Configuration();
        override.setLocale(AppLanguage.resolve(preference(base), device));
        super.attachBaseContext(base.createConfigurationContext(override));
    }

    final Locale uiLocale() {
        return getResources().getConfiguration().getLocales().get(0);
    }

    final String languageChoice() { return preference(this); }

    final void changeLanguage(String choice) {
        if (choice.equals(languageChoice())) return;
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit().putString(LANGUAGE,choice).apply();
        recreate();
    }
}
