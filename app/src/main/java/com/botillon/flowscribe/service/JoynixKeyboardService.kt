package com.botillon.flowscribe.service

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.botillon.flowscribe.Permissions
import com.botillon.flowscribe.QuickActivity
import com.botillon.flowscribe.R
import kotlinx.coroutines.flow.MutableStateFlow

/** Résultat d'une écriture via le clavier OpenFlow. */
enum class ImeResult { SUCCESS, INACTIVE, SECURE_FIELD, FAILED }

/**
 * Clavier de dictée OpenFlow (IME).
 *
 * C'est la voie d'écriture la plus fiable et la plus instantanée : le texte
 * est commité directement dans le champ actif via [InputConnection.commitText],
 * et le partiel Gemini Live s'affiche en zone de composition
 * ([InputConnection.setComposingText]) pendant la parole. Aucun passage par
 * le presse-papiers, aucune recherche de champ par accessibilité.
 *
 * Le panneau reste minimal (Dicter/Arrêter, espace, retour, entrée, changer
 * de clavier) : pour taper au clavier, on bascule vers son clavier habituel.
 * Les champs mot de passe sont refusés.
 */
class JoynixKeyboardService : InputMethodService() {

    @Volatile
    private var editorBound = false

    @Volatile
    private var viewShown = false

    @Volatile
    private var secureField = false

    // Zone de composition en cours (partiel Live) et son espace de liaison,
    // calculé une fois au début pour que le commit final le remplace à
    // l'identique, sans espace en double ni manquant.
    private var composingActive = false
    private var composingPrefix = ""

    override fun onCreate() {
        super.onCreate()
        instance = this
        owner.onCreate(); owner.onStart(); owner.onResume()
        Log.i(TAG, "Clavier OpenFlow créé")
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        editorBound = false
        viewShown = false
        owner.onPause(); owner.onStop(); owner.onDestroy()
        super.onDestroy()
    }

    // ------------------------------------------------------------ cycle IME

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        editorBound = attribute != null &&
            (attribute.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_NULL
        secureField = attribute?.let { isSecure(it) } ?: false
        composingActive = false
        composingPrefix = ""
        if (!restarting) written.clear()
        refreshPanel()
    }

    override fun onFinishInput() {
        // La connexion au champ se termine : la composition provisoire ne doit
        // pas rester dans le champ (le texte final arrivera par une autre voie
        // ou pas du tout, mais jamais en double).
        clearComposingInternal()
        editorBound = false
        secureField = false
        super.onFinishInput()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        viewShown = true
        if (info != null) secureField = isSecure(info)
        refreshPanel()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        viewShown = false
        super.onFinishInputView(finishingInput)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    // ------------------------------------------------------------- panneau

    private val owner = OverlayLifecycleOwner()
    private val secure = MutableStateFlow(false)

    override fun onCreateInputView(): View {
        // Compose cherche ses propriétaires à la racine de la fenêtre du clavier.
        window?.window?.decorView?.let { root ->
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeViewModelStoreOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)
        }
        return ComposeView(this).apply {
            setContent {
                KeyboardPanel(
                    secure = secure.collectAsState().value,
                    actions = KeyActions(::toggleDictation, ::type, ::onBackspaceKey, ::undo, ::onEnterKey, ::leave, ::moveCursor),
                )
            }
        }
    }

    private fun refreshPanel() { secure.value = secureField }

    /** Ce que la dictée vient d'écrire dans ce champ : « Annuler » l'enlève, et rien d'autre. */
    private val written = ArrayDeque<String>()
    private fun undo() {
        val connection = currentInputConnection ?: return
        val last = written.removeLastOrNull() ?: return
        if (connection.getTextBeforeCursor(last.length, 0)?.toString() == last) connection.deleteSurroundingText(last.length, 0) else written.clear()
    }

    private fun moveCursor(by: Int) = sendDownUpKeyEvents(if (by > 0) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT)

    private fun type(text: String) {
        val connection = currentInputConnection ?: return
        finishComposingInternal(connection)
        // Deux espaces font un point.
        val before = if (text == " ") runCatching { connection.getTextBeforeCursor(2, 0) }.getOrNull() else null
        if (before?.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit() && !secureField) { connection.deleteSurroundingText(1, 0); connection.commitText(". ", 1) } else connection.commitText(text, 1)
    }

    /** Revient au clavier précédent, ou propose la liste. */
    private fun leave() {
        val back = if (Build.VERSION.SDK_INT >= 28) switchToPreviousInputMethod() else false
        if (!back) showInputMethodPicker()
    }

    // -------------------------------------------------------------- actions

    private fun toggleDictation() {
        if (secureField) {
            Toast.makeText(this, R.string.keyboard_secure, Toast.LENGTH_SHORT).show()
            return
        }
        if (!Permissions.hasMicrophone(this) || !FloatingBubbleService.start(this, FloatingBubbleService.ACTION_TOGGLE_DICTATION)) {
            startActivity(QuickActivity.raw(this, Quick.DICTATE))
        }
    }

    private fun onBackspaceKey() {
        val connection = currentInputConnection ?: return
        val selected = runCatching { connection.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            connection.commitText("", 1)
        } else {
            // Par caractère entier : un émoji compte pour un.
            if (!runCatching { connection.deleteSurroundingTextInCodePoints(1, 0) }.getOrDefault(false)) connection.deleteSurroundingText(1, 0)
        }
        composingActive = false
        composingPrefix = ""
    }

    private fun onEnterKey() {
        val connection = currentInputConnection ?: return
        finishComposingInternal(connection)
        val action = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val handled = if (action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            runCatching { connection.performEditorAction(action) }.getOrDefault(false)
        } else {
            false
        }
        if (!handled) connection.commitText("\n", 1)
    }

    private fun showInputMethodPicker() {
        runCatching {
            val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            manager.showInputMethodPicker()
        }
    }

    // ------------------------------------------- écriture (appelée en Main)

    internal fun commitInternal(text: String, autoSpace: Boolean): ImeResult {
        if (!editorBound) return ImeResult.INACTIVE
        if (secureField) return ImeResult.SECURE_FIELD
        val connection = currentInputConnection ?: return ImeResult.INACTIVE
        val toCommit = if (composingActive) {
            // commitText remplace la zone de composition : on réutilise
            // l'espace de liaison calculé à son ouverture.
            composingPrefix + text
        } else {
            TextInserter.decorate(text, charBeforeCursor(connection), autoSpace)
        }
        val ok = runCatching { connection.commitText(toCommit, 1) }.getOrDefault(false)
        if (ok) written.add(toCommit)
        composingActive = false
        composingPrefix = ""
        return if (ok) ImeResult.SUCCESS else ImeResult.FAILED
    }

    internal fun setComposingInternal(text: String, autoSpace: Boolean): ImeResult {
        if (!editorBound || !viewShown) return ImeResult.INACTIVE
        if (secureField) return ImeResult.SECURE_FIELD
        val connection = currentInputConnection ?: return ImeResult.INACTIVE
        if (!composingActive) {
            val decorated = TextInserter.decorate(text, charBeforeCursor(connection), autoSpace)
            composingPrefix = decorated.removeSuffix(text)
            composingActive = true
        }
        val ok = runCatching {
            connection.setComposingText(composingPrefix + text, 1)
        }.getOrDefault(false)
        if (!ok) {
            composingActive = false
            composingPrefix = ""
            return ImeResult.FAILED
        }
        return ImeResult.SUCCESS
    }

    internal fun clearComposingInternal() {
        if (!composingActive) return
        val connection = currentInputConnection
        if (connection != null) {
            // Remplacer la composition par du vide la retire du champ.
            runCatching { connection.commitText("", 1) }
        }
        composingActive = false
        composingPrefix = ""
    }

    internal fun finishComposingInternal(connection: InputConnection? = currentInputConnection) {
        if (!composingActive) return
        if (connection != null) {
            runCatching { connection.finishComposingText() }
        }
        composingActive = false
        composingPrefix = ""
    }

    private fun charBeforeCursor(connection: InputConnection): Char? =
        runCatching { connection.getTextBeforeCursor(1, 0) }.getOrNull()
            ?.lastOrNull()

    private fun isSecure(info: EditorInfo): Boolean {
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    companion object {
        private const val TAG = "FlowScribeIme"


        @Volatile
        var instance: JoynixKeyboardService? = null
            private set

        /** Un champ de texte est lié au clavier (et n'est pas un mot de passe). */
        val isActive: Boolean
            get() = instance?.let { it.editorBound && !it.secureField } ?: false

        val isSecureField: Boolean get() = instance?.secureField ?: false

        /**
         * Écrit le texte final au curseur. À appeler depuis le thread
         * principal ; depuis un autre thread, l'écriture est postée et le
         * résultat supposé positif (tous les appelants internes sont en Main).
         */
        fun commit(text: String, autoSpace: Boolean = true): ImeResult {
            val service = instance ?: return ImeResult.INACTIVE
            if (Looper.myLooper() != Looper.getMainLooper()) {
                Handler(Looper.getMainLooper()).post { service.commitInternal(text, autoSpace) }
                return if (service.editorBound) ImeResult.SUCCESS else ImeResult.INACTIVE
            }
            return service.commitInternal(text, autoSpace)
        }

        /** Affiche le partiel en zone de composition (remplacé par le final). */
        fun setComposing(text: String, autoSpace: Boolean = true): ImeResult {
            val service = instance ?: return ImeResult.INACTIVE
            if (Looper.myLooper() != Looper.getMainLooper()) {
                Handler(Looper.getMainLooper()).post {
                    service.setComposingInternal(text, autoSpace)
                }
                return ImeResult.SUCCESS
            }
            return service.setComposingInternal(text, autoSpace)
        }

        /** Appuie sur Entrée. @return faux si notre clavier n'est pas là. */
        fun enter(): Boolean { val service = instance?.takeIf { it.editorBound } ?: return false; Handler(Looper.getMainLooper()).post { service.onEnterKey() }; return true }

        /** Retire la composition provisoire sans rien insérer. */
        fun clearComposing() {
            val service = instance ?: return
            if (Looper.myLooper() != Looper.getMainLooper()) {
                Handler(Looper.getMainLooper()).post { service.clearComposingInternal() }
            } else {
                service.clearComposingInternal()
            }
        }

        /** Valide la composition en cours telle quelle. */
        fun finishComposing() {
            val service = instance ?: return
            if (Looper.myLooper() != Looper.getMainLooper()) {
                Handler(Looper.getMainLooper()).post { service.finishComposingInternal() }
            } else {
                service.finishComposingInternal()
            }
        }
    }
}
