package com.mostra.exito.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ean8GeneratorTest {

    @Test
    fun calculatesExactCheckDigitForWireframePlu() {
        // Wireframe displays 9031 1017 -> PLU 9031101 => check digit 7
        assertEquals(7, Ean8Generator.calculateCheckDigit("9031101"))
        assertEquals("90311017", Ean8Generator.generateFromPlu("9031101"))
        assertEquals("9031 1017", Ean8Generator.formatSpaced("90311017"))
        assertTrue(Ean8Generator.isValidEan8("90311017"))
    }

    @Test
    fun calculatesKnownGs1VectorsCorrectly() {
        // Standard GS1 EAN-8 examples:
        // 9638507 -> 3*(9+3+5+7) + 1*(6+8+0) = 72 + 14 = 86 -> check digit 4 => 96385074
        assertEquals("96385074", Ean8Generator.generateFromPlu("9638507"))
        // 5512345 -> 3*(5+1+3+5) + 1*(5+2+4) = 42 + 11 = 53 -> check digit 7 => 55123457
        assertEquals("55123457", Ean8Generator.generateFromPlu("5512345"))
        // 0000000 -> check digit 0 => 00000000
        assertEquals("00000000", Ean8Generator.generateFromPlu("0000000"))
    }

    @Test
    fun rejectsInvalidPluAndCorruptedCheckDigit() {
        assertFalse(Ean8Generator.isValidPlu("123456"))
        assertFalse(Ean8Generator.isValidPlu("12345678"))
        assertFalse(Ean8Generator.isValidPlu("903110A"))
        assertFalse(Ean8Generator.isValidEan8("90311018")) // wrong check digit
    }

    @Test
    fun encodesExactly67ModulesWithProperGuards() {
        val encoded = Ean8Generator.encode("90311017")
        assertEquals(67, encoded.modules.size)
        // Left guard: 101
        assertTrue(encoded.modules[0])
        assertFalse(encoded.modules[1])
        assertTrue(encoded.modules[2])
        // Center guard: 01010 at 31..35
        assertFalse(encoded.modules[31])
        assertTrue(encoded.modules[32])
        assertFalse(encoded.modules[33])
        assertTrue(encoded.modules[34])
        assertFalse(encoded.modules[35])
        // Right guard: 101 at 64..66
        assertTrue(encoded.modules[64])
        assertFalse(encoded.modules[65])
        assertTrue(encoded.modules[66])
    }
}
