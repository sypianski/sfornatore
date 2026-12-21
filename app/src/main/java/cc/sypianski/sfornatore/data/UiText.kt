package cc.sypianski.sfornatore.data

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * TASK-21: napis, który zna zasób, ale jeszcze nie język. Warstwa danych i ViewModel nie mają
 * `Context`, więc zwracają [UiText]; dopiero ekran (albo usługa z `Context`) wywołuje [resolve]
 * i dostaje tekst w języku urządzenia.
 */
sealed interface UiText {

    /** Tekst, który już jest gotowy (np. komunikat błędu zwrócony przez system albo Syncthing). */
    data class Raw(val value: String) : UiText

    /** `getString(id, *args)`; argument może być sam [UiText] — zostanie rozwiązany osobno. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /**
     * `getQuantityString(id, count, count, *args)`: w napisie `%1$d` to [count], dalsze argumenty
     * zaczynają się od `%2$s`.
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
