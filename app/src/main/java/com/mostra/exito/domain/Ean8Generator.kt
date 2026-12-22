package com.mostra.exito.domain

/**
 * GS1-compliant EAN-8 generator and binary pattern encoder.
 * Takes a 7-digit Éxito PLU and computes the 8th check digit and exact 67-module bar pattern.
 */
object Ean8Generator {

    private val LEFT_L_CODES = arrayOf(
        "0001101", // 0
        "0011001", // 1
        "0010011", // 2
        "0111101", // 3
        "0100011", // 4
        "0110001", // 5
        "0101111", // 6
        "0111011", // 7
        "0110111", // 8
        "0001011"  // 9
    )

    private val RIGHT_R_CODES = arrayOf(
        "1110010", // 0
        "1100110", // 1
        "1101100", // 2
        "1000010", // 3
        "1011100", // 4
        "1001110", // 5
        "1010000", // 6
        "1000100", // 7
        "1001000", // 8
        "1110100"  // 9
    )

    data class EncodedBarcode(
        val ean8: String,
        val modules: BooleanArray,
        val isGuardModule: BooleanArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is EncodedBarcode) return false
            return ean8 == other.ean8 &&
                modules.contentEquals(other.modules) &&
                isGuardModule.contentEquals(other.isGuardModule)
        }

        override fun hashCode(): Int {
            var result = ean8.hashCode()
            result = 31 * result + modules.contentHashCode()
            result = 31 * result + isGuardModule.contentHashCode()
            return result
        }
    }

    fun normalizePlu(raw: String): String = raw.filter { it.isDigit() }

    fun isValidPlu(plu: String): Boolean = plu.length == 7 && plu.all { it.isDigit() }

    fun isValidEan8(ean8: String): Boolean {
        if (ean8.length != 8 || !ean8.all { it.isDigit() }) return false
        val expected = calculateCheckDigit(ean8.substring(0, 7))
        return (ean8[7] - '0') == expected
    }

    /**
     * Standard GS1 EAN-8 check digit calculation:
     * Odd positions (1, 3, 5, 7 -> indices 0, 2, 4, 6) are weighted by 3.
     * Even positions (2, 4, 6 -> indices 1, 3, 5) are weighted by 1.
     */
    fun calculateCheckDigit(plu7: String): Int {
        require(isValidPlu(plu7)) { "El PLU debe tener exactamente 7 dígitos numéricos." }
        var sum = 0
        for (i in 0 until 7) {
            val digit = plu7[i] - '0'
            val weight = if (i % 2 == 0) 3 else 1
            sum += digit * weight
        }
        return (10 - (sum % 10)) % 10
    }

    fun generateFromPlu(plu7: String): String {
        val clean = normalizePlu(plu7)
        require(isValidPlu(clean)) { "El PLU debe tener exactamente 7 dígitos numéricos." }
        val checkDigit = calculateCheckDigit(clean)
        return "$clean$checkDigit"
    }

    fun formatSpaced(ean8: String): String {
        val clean = ean8.filter { it.isDigit() }
        return if (clean.length == 8) {
            "${clean.substring(0, 4)} ${clean.substring(4, 8)}"
        } else {
            clean
        }
    }

    /**
     * Encodes a valid 8-digit EAN-8 into exactly 67 binary modules:
     * Left guard (3) + 4 left digits (28) + Center guard (5) + 4 right digits (28) + Right guard (3).
     */
    fun encode(ean8: String): EncodedBarcode {
        require(isValidEan8(ean8)) { "Código EAN-8 inválido: $ean8" }

        val pattern = StringBuilder(67)
        val guardFlags = BooleanArray(67)

        // Left guard: 101 (indices 0..2)
        pattern.append("101")
        for (i in 0..2) guardFlags[i] = true

        // Left 4 digits (indices 3..30)
        for (i in 0 until 4) {
            pattern.append(LEFT_L_CODES[ean8[i] - '0'])
        }

        // Center guard: 01010 (indices 31..35)
        pattern.append("01010")
        for (i in 31..35) guardFlags[i] = true

        // Right 4 digits (indices 36..63)
        for (i in 4 until 8) {
            pattern.append(RIGHT_R_CODES[ean8[i] - '0'])
        }

        // Right guard: 101 (indices 64..66)
        pattern.append("101")
        for (i in 64..66) guardFlags[i] = true

        val modules = BooleanArray(67) { idx -> pattern[idx] == '1' }
        return EncodedBarcode(ean8 = ean8, modules = modules, isGuardModule = guardFlags)
    }
}
