package com.mostra.exito.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersAndDomainTest {

    @Test
    fun formatsColombianPesosCorrectly() {
        assertEquals("$1.000.000", Formatters.formatCop(1_000_000L))
        assertEquals("$720.000", Formatters.formatCop(720_000L))
        assertEquals("Sin precio", Formatters.formatCop(null))
        assertEquals("$1.000.000", Formatters.formatPriceRange(1_000_000L, 1_000_000L))
        assertEquals("$850.000 - $1.000.000", Formatters.formatPriceRange(850_000L, 1_000_000L))
    }

    @Test
    fun storageRamGroupAggregatesStockAndAvailableGiftsOnly() {
        val activeGift = Gift(id = 1, name = "Reloj", isAvailable = true)
        val unavailableGift = Gift(id = 2, name = "Estuche", isAvailable = false)

        val ref1 = ReferenceDetail(
            reference = ProductReference(
                id = 1, modelId = 1, storageGb = "128 GB", ramGb = "4 GB",
                color = "Blanco", plu = "9031101", ean8 = "90311017",
                priceCop = 1_000_000L, stockQuantity = 6, giftId = 1
            ),
            modelName = "Y05",
            modelActive = true,
            directGift = activeGift,
            modelGifts = listOf(unavailableGift)
        )
        val ref2 = ReferenceDetail(
            reference = ProductReference(
                id = 2, modelId = 1, storageGb = "128 GB", ramGb = "4 GB",
                color = "Negro", plu = "9031102", ean8 = "90311024",
                priceCop = 1_000_000L, stockQuantity = 4, giftId = 1
            ),
            modelName = "Y05",
            modelActive = true,
            directGift = activeGift,
            modelGifts = emptyList()
        )

        val group = StorageRamGroup(
            modelId = 1,
            modelName = "Y05",
            storageGb = "128 GB",
            ramGb = "4 GB",
            references = listOf(ref1, ref2)
        )

        assertEquals(10, group.totalStock)
        assertEquals(1_000_000L, group.minPriceCop)
        assertEquals(1, group.availableGifts.size)
        assertEquals("Reloj", group.availableGifts.first().name)
        assertFalse(ref1.activeGifts.any { it.name == "Estuche" })
        assertTrue(ref1.activeGifts.any { it.name == "Reloj" })
    }
}
