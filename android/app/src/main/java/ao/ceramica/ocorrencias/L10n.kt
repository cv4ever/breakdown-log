package ao.ceramica.ocorrencias

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Strings for code outside composition: view models, formatters, notifications. Composables use stringResource.
 * English is the default (`values/`), Portuguese `values-pt/`. The family build is always Portuguese
 * (BuildConfig.FORCED_LANGUAGE), whatever the phone's language.
 */
object L10n {
    private lateinit var res: Resources

    fun init(context: Context) {
        res = context.resources
    }

    fun s(@StringRes id: Int, vararg args: Any): String = res.getString(id, *args)

    fun p(@PluralsRes id: Int, n: Int, vararg args: Any): String = res.getQuantityString(id, n, *args)

    /** "en" or "pt": the language of the voice prompt and of the starting templates. */
    val language: String get() = s(R.string.language)

    /** For month and day names. */
    val locale: Locale get() = res.configuration.locales[0]

    /** The context with the build's forced language, for Application and Activity attachBaseContext. */
    fun wrap(base: Context): Context {
        val tag = BuildConfig.FORCED_LANGUAGE.takeIf { it.isNotEmpty() } ?: return base
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return base.createConfigurationContext(config)
    }
}
