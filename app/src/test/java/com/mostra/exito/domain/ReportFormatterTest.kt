package com.mostra.exito.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportFormatterTest {

    private val brands = listOf(
        Brand("vivo", "vivo", "Vivo", isPrimary = true, sortOrder = 0),
        Brand("oppo", "OPPO", "Oppo", isPrimary = false, sortOrder = 1),
        Brand("xiaomi", "Xiaomi", "Xiaomi", isPrimary = false, sortOrder = 2),
        Brand("redmi", "Redmi", "Redmi", isPrimary = false, sortOrder = 3),
        Brand("samsung", "Samsung", "Samsung", isPrimary = false, sortOrder = 4),
        Brand("honor", "HONOR", "Honor", isPrimary = false, sortOrder = 5),
        Brand("motorola", "Motorola", "Motorola", isPrimary = false, sortOrder = 6),
        Brand("realme", "realme", "REALME", isPrimary = false, sortOrder = 7),
        Brand("infinix", "Infinix", "Infinix", isPrimary = false, sortOrder = 8),
        Brand("tecno", "TECNO", "TECNO", isPrimary = false, sortOrder = 9)
    )

    @Test
    fun countsOnlyConfirmedSalesAndIncludesZeroBrands() {
        val ops = listOf(
            SaleOperation(id = 1, brandId = "vivo", brandName = "vivo", modelName = "Y05", quantity = 1, status = SaleStatus.CONFIRMED),
            SaleOperation(id = 2, brandId = "vivo", brandName = "vivo", modelName = "Y05", quantity = 1, status = SaleStatus.PENDING),
            SaleOperation(id = 3, brandId = "vivo", brandName = "vivo", modelName = "V60 Lite 5G", quantity = 1, status = SaleStatus.CANCELLED),
            SaleOperation(id = 4, brandId = "oppo", brandName = "OPPO", quantity = 2, status = SaleStatus.CONFIRMED),
            SaleOperation(id = 5, brandId = "xiaomi", brandName = "Xiaomi", quantity = 3, status = SaleStatus.CONFIRMED),
            SaleOperation(id = 6, brandId = "redmi", brandName = "Redmi", quantity = 2, status = SaleStatus.CONFIRMED)
        )

        val report = ReportFormatter.buildReport(
            storeName = "Éxito San Pedro",
            periodLabel = "",
            brands = brands,
            confirmedOperations = ops,
            groupRedmiInXiaomi = false
        )

        assertEquals(1, report.vivoConfirmedUnits)
        assertEquals(8, report.totalConfirmedUnits)
        assertEquals(1, report.vivoByModel.size)
        assertEquals("Y05", report.vivoByModel.first().modelName)

        assertTrue(report.formattedMessage.contains("📍 Éxito San Pedro"))
        assertTrue(report.formattedMessage.contains("• Vivo: 1"))
        assertTrue(report.formattedMessage.contains("🔸 Oppo: 2"))
        assertTrue(report.formattedMessage.contains("🔸 Xiaomi: 3"))
        assertTrue(report.formattedMessage.contains("🔸 Redmi: 2"))
        assertTrue(report.formattedMessage.contains("🔸 TECNO: 0"))
        assertTrue(report.formattedMessage.contains("🔸 REALME: 0"))
    }

    @Test
    fun groupsRedmiIntoXiaomiWhenToggleEnabled() {
        val ops = listOf(
            SaleOperation(id = 1, brandId = "xiaomi", brandName = "Xiaomi", quantity = 6, status = SaleStatus.CONFIRMED),
            SaleOperation(id = 2, brandId = "redmi", brandName = "Redmi", quantity = 4, status = SaleStatus.CONFIRMED)
        )

        val report = ReportFormatter.buildReport(
            storeName = "Éxito San Pedro",
            periodLabel = "",
            brands = brands,
            confirmedOperations = ops,
            groupRedmiInXiaomi = true
        )

        assertTrue(report.formattedMessage.contains("🔸 Xiaomi: 10"))
        assertFalse(report.formattedMessage.contains("🔸 Redmi:"))
        assertEquals(10, report.totalConfirmedUnits)
    }
}
