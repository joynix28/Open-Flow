package com.botillon.flowscribe.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import kotlinx.coroutines.flow.first
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.InsertMode

/**
 * Point unique d'écriture dans le champ actif, utilisé par la dictée normale
 * comme par le streaming (avant : des `when` dupliqués dans le service bulle).
 *
 * Ordre en mode AUTO :
 * 1. clavier OpenFlow si un champ lui est lié (commitText, instantané),
 * 2. accessibilité sur le champ focalisé (écriture directe, puis collage),
 * 3. presse-papiers, en dernier recours seulement, avec une note claire.
 */
object TextInserter {

    data class Outcome(
        val inserted: Boolean,
        /** "clavier", "champ", "collage" ou "presse-papiers". */
        val method: String,
        /** Note courte affichée dans la bulle. */
        val note: String,
        val copiedToClipboard: Boolean = false,
        val secureField: Boolean = false,
    )

    /**
     * @param allowClipboard false en streaming : un fragment qui échoue ne doit
     * pas écraser le presse-papiers à chaque segment ; l'appelant accumule le
     * texte non inséré et le copie une seule fois à la fin.
     */
    suspend fun insert(
        context: Context,
        text: String,
        mode: InsertMode,
        autoSpace: Boolean = true,
        allowClipboard: Boolean = true,
    ): Outcome {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return Outcome(false, "aucune", "")
        }

        when (mode) {
            InsertMode.KEYBOARD -> {
                return when (JoynixKeyboardService.commit(clean, autoSpace)) {
                    ImeResult.SUCCESS ->
                        Outcome(true, "clavier", context.getString(R.string.note_written))
                    ImeResult.SECURE_FIELD -> clipboardFallback(
                        context, clean, allowClipboard,
                        note = context.getString(R.string.note_secure),
                        secure = true,
                    )
                    ImeResult.INACTIVE -> clipboardFallback(
                        context, clean, allowClipboard,
                        note = context.getString(R.string.note_copied),
                    )
                    ImeResult.FAILED -> clipboardFallback(
                        context, clean, allowClipboard,
                        note = context.getString(R.string.note_copied),
                    )
                }
            }
            InsertMode.SET_TEXT, InsertMode.PASTE -> {
                return accessibility(context, clean, mode, autoSpace, allowClipboard)
            }
            InsertMode.AUTO -> {
                when (JoynixKeyboardService.commit(clean, autoSpace)) {
                    ImeResult.SUCCESS ->
                        return Outcome(true, "clavier", context.getString(R.string.note_written))
                    ImeResult.SECURE_FIELD -> return clipboardFallback(
                        context, clean, allowClipboard,
                        note = context.getString(R.string.note_secure),
                        secure = true,
                    )
                    // Clavier absent ou refus : on tente l'accessibilité.
                    ImeResult.INACTIVE, ImeResult.FAILED -> Unit
                }
                val direct = accessibility(context, clean, InsertMode.AUTO, autoSpace, allowClipboard = false)
                if (direct.inserted) return direct
                if (direct.secureField) return clipboardFallback(context, clean, allowClipboard, direct.note, secure = true)
                // Champ invisible pour l'accessibilité (banque, application protégée) : la liaison système a deux autres chemins.
                val settings = com.botillon.flowscribe.OpenFlowApp.instance.settingsStore.settings.first()
                if (settings.keyboardHop && com.botillon.flowscribe.link.SystemLink.throughKeyboard(context) { JoynixKeyboardService.commit(clean, autoSpace) == ImeResult.SUCCESS }) {
                    return Outcome(true, "clavier", context.getString(R.string.note_written))
                }
                if (settings.linkPaste && com.botillon.flowscribe.link.SystemLink.connected) {
                    copyToClipboard(context, clean)
                    if (com.botillon.flowscribe.link.SystemLink.paste()) return Outcome(true, "liaison", context.getString(R.string.note_written))
                }
                return clipboardFallback(context, clean, allowClipboard, direct.note)
            }
        }
    }

    /** Envoie ce qui vient d'être écrit : notre clavier s'il est là, sinon la liaison. */
    suspend fun send() { kotlinx.coroutines.delay(180); if (!JoynixKeyboardService.enter()) com.botillon.flowscribe.link.SystemLink.let { if (it.connected) it.enter() } }

    private suspend fun accessibility(
        context: Context,
        text: String,
        mode: InsertMode,
        autoSpace: Boolean,
        allowClipboard: Boolean,
    ): Outcome {
        val service = DictationAccessibilityService.instance
            ?: return clipboardFallback(
                context, text, allowClipboard,
                note = context.getString(R.string.note_copied),
            )
        return when (val result = service.insertAtCursor(text, mode, autoSpace)) {
            is InsertionResult.Success -> Outcome(
                inserted = true,
                method = result.method,
                note = if (result.method == "collage") {
                    context.getString(R.string.note_written)
                } else {
                    context.getString(R.string.note_written)
                },
            )
            InsertionResult.NoField -> clipboardFallback(
                context, text, allowClipboard,
                note = context.getString(R.string.note_copied),
            )
            InsertionResult.SecureField -> clipboardFallback(
                context, text, allowClipboard,
                note = context.getString(R.string.note_secure),
                secure = true,
            )
            InsertionResult.NoService -> clipboardFallback(
                context, text, allowClipboard,
                note = context.getString(R.string.note_copied),
            )
            is InsertionResult.Failed -> clipboardFallback(
                context, text, allowClipboard,
                note = context.getString(R.string.note_copied),
            )
        }
    }

    private fun clipboardFallback(
        context: Context,
        text: String,
        allowClipboard: Boolean,
        note: String,
        secure: Boolean = false,
    ): Outcome {
        if (!allowClipboard) {
            return Outcome(false, "aucune", note, secureField = secure)
        }
        copyToClipboard(context, text)
        return Outcome(
            inserted = false,
            method = "presse-papiers",
            note = note,
            copiedToClipboard = true,
            secureField = secure,
        )
    }

    fun copyToClipboard(context: Context, text: String) {
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Open Flow", text))
        }
    }

    /**
     * Espace de liaison avant le texte inséré, selon le caractère qui précède
     * le curseur. Partagé par le clavier IME (l'accessibilité a sa variante
     * sur le préfixe complet du champ).
     */
    fun decorate(text: String, charBeforeCursor: Char?, autoSpace: Boolean): String {
        if (!autoSpace || charBeforeCursor == null) return text
        val first = text.firstOrNull() ?: return text
        val needsSpace = !charBeforeCursor.isWhitespace() &&
            charBeforeCursor !in "([{«\\\"'" &&
            first !in ".,;:!?…)]}»\\\"'"
        return if (needsSpace) " $text" else text
    }
}
