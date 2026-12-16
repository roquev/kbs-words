package com.kbs.dames.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/** Comparaison avec des comptages publiés par d'autres auteurs de moteurs (voir docs/REGLES.md). */
class PerftTest {
    private fun check(variant: Variant, position: Position, expected: List<Long>) {
        val generator = MoveGenerator(variant)
        expected.forEachIndexed { i, value ->
            assertEquals("$variant profondeur ${i + 1}", value, generator.perft(position, i + 1))
        }
    }

    @Test
    fun internationalFromTheStart() = check(
        Variant.INTERNATIONAL, Position.initial(Variant.INTERNATIONAL),
        listOf(9, 81, 658, 4265, 27117, 167140, 1049442, 6483961),
    )

    @Test
    fun englishFromTheStart() = check(
        Variant.ENGLISH, Position.initial(Variant.ENGLISH),
        listOf(7, 49, 302, 1469, 7361, 36768, 179740, 845931),
    )

    @Test
    fun internationalPositionWithKings() {
        val p = Position.fromFen(
            "B:W6,9,10,11,20,21,22,23,30,K31,33,37,41,42,43,44,46:BK17,K24", Variant.INTERNATIONAL,
        )
        val generator = MoveGenerator(Variant.INTERNATIONAL)
        assertEquals(14L, generator.perft(p, 1))
        assertEquals(55L, generator.perft(p, 2))
    }

    @Test
    fun internationalMiddleGamePosition() {
        val p = Position.fromFen(
            "W:W25,27,28,30,32,33,34,35,37,38:B12,13,14,16,18,19,21,23,24,26", Variant.INTERNATIONAL,
        )
        assertEquals(88050L, MoveGenerator(Variant.INTERNATIONAL).perft(p, 10))
    }
}
