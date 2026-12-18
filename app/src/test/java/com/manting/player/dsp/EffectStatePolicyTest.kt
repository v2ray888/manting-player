package com.manting.player.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectStatePolicyTest {
    @Test
    fun freshInstallDefaultsTo3dEnabled() {
        val r = Presets.resolveSavedEffect(false, false, Presets.ID_FLAT, "flat", Presets.customDefaultParams, EffectParams())
        assertTrue(r.masterEnabled)
        assertEquals("spatial3d", r.presetId)
        assertTrue(r.current.enabled)
        assertEquals(Presets.soundById("spatial3d")!!.params.copy(enabled = true, presetId = "spatial3d"), r.current)
    }

    @Test
    fun staleOrCorruptedPresetParamsAreRebuiltFromCurrentVersion() {
        val stale = EffectParams(enabled = false, presetId = "hifilive", reverb = 0f)
        val r = Presets.resolveSavedEffect(true, true, "hifilive", "flat", Presets.customDefaultParams, stale)
        assertTrue(r.masterEnabled)
        assertEquals("hifilive", r.presetId)
        assertTrue(r.changed)
        assertEquals(Presets.soundById("hifilive")!!.params.copy(enabled = true, presetId = "hifilive"), r.current)
        assertTrue(r.current.reverb > 0f)
    }

    @Test
    fun invalidPresetFallsBackTo3d() {
        val r = Presets.resolveSavedEffect(true, true, "not_a_preset", "flat", Presets.customDefaultParams, EffectParams())
        assertEquals("spatial3d", r.presetId)
        assertTrue(r.current.enabled)
        assertEquals(Presets.soundById("spatial3d")!!.params.copy(enabled = true, presetId = "spatial3d"), r.current)
    }

    @Test
    fun masterOffIsRespectedButParamsAreStillCanonical() {
        val stale = EffectParams(enabled = true, presetId = "folk")
        val r = Presets.resolveSavedEffect(true, false, "folk", "flat", Presets.customDefaultParams, stale)
        assertFalse(r.masterEnabled)
        assertEquals("folk", r.presetId)
        assertFalse(r.current.enabled)
        assertTrue(r.changed)
        assertEquals(Presets.soundById("folk")!!.params.copy(enabled = false, presetId = "folk"), r.current)
    }

    @Test
    fun customPresetIsPreserved() {
        val custom = Presets.customDefaultParams.copy(reverb = 0.42f, eqGains = List(10) { 1f })
        val r = Presets.resolveSavedEffect(true, true, Presets.ID_CUSTOM, Presets.ID_CUSTOM, custom, custom.copy(enabled = true, presetId = Presets.ID_CUSTOM))
        assertEquals(Presets.ID_CUSTOM, r.presetId)
        assertTrue(r.current.enabled)
        assertEquals(0.42f, r.current.reverb)
        assertFalse(r.changed)
    }
}
