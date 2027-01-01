package com.botillon.flowscribe

import com.botillon.flowscribe.ai.Phantom
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomTest {
    private fun sound(level: Int) = ByteArray(44 + 4_000).also { for (i in 44 until it.size step 2) { val v = if (i % 4 == 0) level else -level; it[i] = v.toByte(); it[i + 1] = (v shr 8).toByte() } }

    @Test fun un_son_muet_ne_part_pas() { assertTrue(Phantom.mute(sound(0))); assertTrue(Phantom.mute(sound(120))) }
    @Test fun une_voix_faible_passe() { assertFalse(Phantom.mute(sound(400))) }
}
