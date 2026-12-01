package ch.rolfwalker.spielebox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Referenzwerte aus `Synth` der iOS-App (Swift, gleicher Code), damit die Klänge gleich klingen. */
class SynthTest {
    private data class Ref(val count: Int, val sumAbs: Double, val samples: Map<Int, Float>)

    private val refs = mapOf(
        SoundEffect.DROP to Ref(10143, 898.9097933067835, mapOf(1 to 0.00021110672f, 7 to 0.009881127f, 100 to -0.34636512f, 333 to 0.52046365f, 1000 to 0.29165718f, 2500 to 0.14753018f, 5071 to 0.027045442f, 10142 to -0.00011441079f)),
        SoundEffect.TAP to Ref(2646, 476.2468800924107, mapOf(1 to 0.0007010902f, 7 to 0.029984308f, 100 to -0.014277545f, 333 to -0.53605235f, 1000 to -0.08956947f, 2500 to -0.038020868f, 1323 to 0.12985429f, 2645 to -0.04847337f)),
        SoundEffect.TURN to Ref(10143, 1836.4317958442698, mapOf(1 to 0.00044086622f, 7 to 0.020037265f, 100 to 0.009486099f, 333 to -0.07026423f, 1000 to -0.09970788f, 2500 to 0.102286875f, 5071 to -0.031496864f, 10142 to 0.045624997f)),
        SoundEffect.ERROR to Ref(8820, 7056.000105142593, mapOf(0 to -0.8f, 1 to 0.8f, 1000 to -0.8f, 4410 to -0.8f, 8819 to 0.8f)),
        SoundEffect.FIRE to Ref(17640, 1615.0035978539504, mapOf(1 to 7.925351e-05f, 7 to 0.0012149707f, 100 to 0.30551606f, 333 to 0.45703164f, 1000 to 0.37041533f, 2500 to 0.10536069f, 8820 to -0.05677348f, 17639 to 0.0005455291f)),
        SoundEffect.SPLASH to Ref(26460, 1671.2679125035602, mapOf(1 to 0.00056703266f, 7 to -0.0049789455f, 100 to -0.081212394f, 333 to 0.17819647f, 1000 to -0.03445318f, 2500 to 0.20973413f, 13230 to -0.029828414f, 26459 to 0.0058700405f)),
        SoundEffect.HIT to Ref(35280, 2685.373402337092, mapOf(1 to 0.00027411713f, 7 to 0.0029880486f, 100 to 0.37658897f, 333 to -0.3518559f, 1000 to -0.54582965f, 2500 to -0.22025369f, 17640 to -0.037549257f, 35279 to -0.000666708f)),
        SoundEffect.SUNK to Ref(59534, 5907.396352410717, mapOf(1 to 0.0002696983f, 7 to 0.0029403463f, 100 to 0.37143698f, 333 to -0.34908736f, 1000 to -0.5496534f, 2500 to -0.22881828f, 29767 to 0.029283822f, 59533 to 0.0005980677f)),
        SoundEffect.WIN to Ref(50274, 7589.211236426414, mapOf(1 to 0.00043903463f, 7 to 0.018467695f, 100 to 0.31755063f, 333 to -0.2851415f, 1000 to -0.48783237f, 2500 to -0.17376706f, 25137 to 0.14436895f, 50273 to -0.048957672f)),
        SoundEffect.LOSE to Ref(59535, 8208.203734054448, mapOf(1 to 0.00040835227f, 7 to 0.017959496f, 100 to -0.009170875f, 333 to 0.31857058f, 1000 to -0.14078112f, 2500 to -0.2678158f, 29767 to -0.090847254f, 59534 to -0.00033235355f)),
        SoundEffect.DRAW to Ref(26460, 4581.924259733991, mapOf(1 to 0.00045679393f, 7 to 0.020535985f, 100 to -0.42718378f, 333 to -0.33207306f, 1000 to -0.65133595f, 2500 to 0.46834618f, 13230 to 0.37315091f, 26459 to -0.04248366f)),
    )

    @Test
    fun matchesSwift() {
        for (e in SoundEffect.entries) {
            val x = Synth.render(e)
            val r = refs.getValue(e)
            assertEquals("$e Länge", r.count, x.size)
            assertEquals("$e Summe", r.sumAbs, x.sumOf { abs(it).toDouble() }, r.sumAbs * 1e-5)
            for ((i, v) in r.samples) assertEquals("$e[$i]", v, x[i], 1e-5f)
            val peak = x.maxOf { abs(it) }
            assertEquals("$e Spitze", 0.8f, peak, 1e-5f)
            assertTrue("$e zu lang", x.size / Synth.RATE < 3)
        }
    }

    @Test
    fun noiseMatchesSwift() {
        val n = Synth.noise(0.001)
        val ref = floatArrayOf(-0.9664234f, 0.80152136f, 0.1658606f, -0.09511621f, -0.50113696f)
        for (i in ref.indices) assertEquals(ref[i], n[i], 0f)
    }

    @Test
    fun clickIsShort() {
        val c = Synth.click()
        assertTrue(c.size / Synth.RATE <= 0.03)
        assertEquals(0.55f, c.maxOf { abs(it) }, 1e-5f)
    }
}
