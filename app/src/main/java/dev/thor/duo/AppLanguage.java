package dev.thor.duo;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/** Android 13 owns the app locale. Android 11 and 12 use a private configuration. */
final class AppLanguage {
  private static final String PREFS = "duo";
  private static final String KEY = "language";
  private static final String[] TAGS = {"", "zh-CN", "en"};

  private AppLanguage() {}

  private static String legacyTag(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
  }

  static Context localized(Context base) {
    if (Build.VERSION.SDK_INT >= 33) return base;
    String tag = legacyTag(base);
    if (tag.isEmpty()) return base;
    Configuration override = new Configuration();
    override.setLocale(Locale.forLanguageTag(tag));
    return base.createConfigurationContext(override);
  }

  private static int selected(Context context) {
    String language;
    if (Build.VERSION.SDK_INT >= 33) {
      LocaleList locales = context.getSystemService(LocaleManager.class).getApplicationLocales();
      if (locales.isEmpty()) return 0;
      language = locales.get(0).getLanguage();
    } else {
      language = Locale.forLanguageTag(legacyTag(context)).getLanguage();
    }
    return "zh".equals(language) ? 1 : "en".equals(language) ? 2 : 0;
  }

  static void show(Activity activity) {
    int current = selected(activity);
    String[] labels = {
      activity.getString(R.string.system_language),
      activity.getString(R.string.language_zh),
      activity.getString(R.string.language_en)
    };
    new AlertDialog.Builder(activity)
        .setTitle(R.string.language_title)
        .setSingleChoiceItems(
            labels,
            current,
            (dialog, choice) -> {
              dialog.dismiss();
              if (choice == current) return;
              if (Build.VERSION.SDK_INT >= 33) {
                activity
                    .getSystemService(LocaleManager.class)
                    .setApplicationLocales(
                        choice == 0
                            ? LocaleList.getEmptyLocaleList()
                            : LocaleList.forLanguageTags(TAGS[choice]));
              } else {
                activity
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY, TAGS[choice])
                    .apply();
                activity.recreate();
              }
            })
        .setNegativeButton(R.string.cancel, null)
        .show();
  }

  // Parsers and the GL thread must never retain an Activity.
  static String message(int resource, Object... values) {
    Context context = localized(Library.app);
    return values.length == 0 ? context.getString(resource) : context.getString(resource, values);
  }
}
