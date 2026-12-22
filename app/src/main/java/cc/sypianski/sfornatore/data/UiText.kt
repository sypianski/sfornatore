package cc.sypianski.sfornatore.data

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * TASK-21: a string that knows its resource but not yet the language. The data layer and ViewModel have no
 * `Context`, so they return [UiText]; only the screen (or a service with a `Context`) calls [resolve]
 * and gets the text in the device language.
 */
sealed interface UiText {

    /** Text that is already final (e.g. an error message returned by the system or Syncthing). */
    data class Raw(val value: String) : UiText

    /** `getString(id, *args)`; an argument may itself be a [UiText] — it is resolved separately. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /**
     * `getQuantityString(id, count, count, *args)`: in the string `%1$d` is [count], further arguments
     * start from `%2$s`.
     */
    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = emptyList()) : UiText

    fun resolve(context: Context): String = when (this) {
        is Raw -> value
        is Res -> context.getString(id, *args.map { it.resolved(context) }.toTypedArray())
        is Plural -> context.resources.getQuantityString(
            id,
            count,
            *(listOf<Any>(count) + args.map { it.resolved(context) }).toTypedArray(),
        )
    }

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())

        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText = Plural(id, count, args.toList())
    }
}

private fun Any.resolved(context: Context): Any = if (this is UiText) resolve(context) else this

@Composable
fun UiText.asString(): String = resolve(LocalContext.current)
