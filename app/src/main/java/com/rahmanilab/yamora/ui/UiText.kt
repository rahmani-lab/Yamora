package com.rahmanilab.yamora.ui

import android.content.Context
import android.text.format.Formatter
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * A user-facing message produced outside the UI layer. ViewModels have no Context, so they emit a
 * string-resource reference (translated in the app's current language when shown) or, for text that
 * already arrives as a finished string (e.g. a provider error), a raw string.
 *
 * B2.6: also a plural resource ([plural], worded for its count in the current language) and a sequence of texts shown as
 * sentences ([join]). Arguments that are themselves [UiText] are resolved first.
 */
class UiText private constructor(
    @StringRes private val res: Int?,
    @PluralsRes private val pluralRes: Int?,
    private val quantity: Int,
    private val args: List<Any>,
    private val raw: String,
    private val parts: List<UiText>?,
    @StringRes private val separator: Int? = null
) {
    fun resolve(context: Context): String = when {
        parts != null -> parts.joinToString(separator?.let { context.getString(it) } ?: " ") { it.resolve(context) }
        pluralRes != null -> context.resources.getQuantityString(pluralRes, quantity, *resolvedArgs(context))
        res != null -> context.getString(res, *resolvedArgs(context))
        else -> raw
    }

    private fun resolvedArgs(context: Context): Array<Any> = args.map {
        when (it) {
            is UiText -> it.resolve(context)
            is Bytes -> Formatter.formatShortFileSize(context, it.value)
            else -> it
        }
    }.toTypedArray()

    /** A size in bytes as a format argument, worded for the user's locale when shown ("18 MB"). */
    data class Bytes(val value: Long)

    companion object {
        fun of(@StringRes res: Int, vararg args: Any) = UiText(res, null, 0, args.toList(), "", null)

        /** [res] worded for [quantity]; [args] are the format arguments (usually [quantity] itself first). */
        fun plural(@PluralsRes res: Int, quantity: Int, vararg args: Any) = UiText(null, res, quantity, args.toList(), "", null)

        fun raw(text: String) = UiText(null, null, 0, emptyList(), text, null)

        /** [parts] shown one after the other, as sentences. */
        fun join(parts: List<UiText>) = UiText(null, null, 0, emptyList(), "", parts)

        /** [parts] as a list, joined by the string [separator] of the current language (", " / "、" / "، "). */
        fun list(@StringRes separator: Int, parts: List<UiText>) = UiText(null, null, 0, emptyList(), "", parts, separator)
    }
}
