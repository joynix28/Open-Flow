package com.botillon.flowscribe

import com.botillon.flowscribe.ai.Phantom
import com.botillon.flowscribe.ai.ProviderOutcome
import com.botillon.flowscribe.ai.TranscriptionEngine.Companion.relay
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.data.RelayMode
import com.botillon.flowscribe.service.BubblePhase
import com.botillon.flowscribe.service.OverlayState
import com.botillon.flowscribe.system.Versions
import com.botillon.flowscribe.data.BubbleGesture
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayTest {
    private val chain = listOf(Provider.GROQ, Provider.GEMINI, Provider.APERTURE)
    private fun ok(p: Provider) = ProviderOutcome(ok = true, provider = p, model = "", text = "bonjour")
    private fun no(p: Provider, code: Int = 429) = ProviderOutcome(ok = false, provider = p, model = "", httpCode = code)

    @Test fun `le suivant prend le relais quand le premier echoue`() = runBlocking {
        for (mode in RelayMode.entries) assertEquals(Provider.APERTURE, relay(chain, mode, 5_000) { if (it == Provider.APERTURE) ok(it) else no(it) }.provider)
    }

    @Test fun `un premier trop lent est double, sauf chacun son tour`() = runBlocking {
        val slow: suspend (Provider) -> ProviderOutcome = { if (it == Provider.GROQ) delay(900); ok(it) }
        assertEquals(Provider.GEMINI, relay(chain, RelayMode.HEDGE, 250, slow).provider)
        assertEquals(Provider.GEMINI, relay(chain, RelayMode.RACE, 8_000, slow).provider)
        assertEquals(Provider.GROQ, relay(chain, RelayMode.RELAY, 250, slow).provider)
    }

    @Test fun `un seul appel suffit quand le premier repond vite`() = runBlocking {
        var calls = 0
        relay(chain, RelayMode.HEDGE, 1_000) { calls++; ok(it) }
        assertEquals(1, calls)
    }

    @Test fun `si tout echoue, on garde l'erreur du prefere`() = runBlocking {
        assertEquals(Provider.GROQ, relay(chain, RelayMode.RELAY, 1_000) { no(it) }.provider)
    }

    @Test fun `la pastille revient a sa taille apres annulation`() {
        val s = OverlayState(phase = BubblePhase.RECORDING)
        assertTrue(s.expanded)
        assertFalse(s.copy(phase = BubblePhase.IDLE).expanded)
        assertFalse(s.copy(settings = AppSettings(bubbleGesture = BubbleGesture.HOLD)).expanded)
    }

    @Test fun `ordre des versions`() {
        assertTrue(Versions.newer("4.0.0-beta.2", "4.0.0-beta.1"))
        assertTrue(Versions.newer("4.0.0", "4.0.0-beta.9"))
        assertTrue(Versions.newer("v4.1.0", "4.0.9"))
        assertFalse(Versions.newer("4.0.0-beta.1", "4.0.0"))
        assertFalse(Versions.newer("3.1.1", "4.0.0-beta.1"))
    }

    @Test fun `phrases inventees par Whisper`() {
        assertTrue(Phantom.said("Sous-titres réalisés par la communauté d'Amara.org"))
        assertFalse(Phantom.said("Bonjour, on se voit demain."))
    }
}
