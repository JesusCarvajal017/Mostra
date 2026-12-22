package com.mostra.exito.domain

/**
 * Generates the commercial report summary and ready-to-share messaging text
 * strictly from CONFIRMED sales operations.
 */
object ReportFormatter {

    const val DIVIDER = "━━━━━━━━━━━━━"

    fun buildReport(
        storeName: String,
        periodLabel: String,
        brands: List<Brand>,
        confirmedOperations: List<SaleOperation>,
        groupRedmiInXiaomi: Boolean = false
    ): CommercialReport {
        val validConfirmed = confirmedOperations.filter { it.status == SaleStatus.CONFIRMED }

        val unitsByBrand = mutableMapOf<String, Int>()
        for (op in validConfirmed) {
            val targetBrandId = if (groupRedmiInXiaomi && op.brandId == "redmi") {
                "xiaomi"
            } else {
                op.brandId
            }
            unitsByBrand[targetBrandId] = (unitsByBrand[targetBrandId] ?: 0) + op.quantity
        }

        val vivoBrand = brands.firstOrNull { it.isPrimary || it.id == "vivo" }
        val vivoCount = unitsByBrand["vivo"] ?: 0

        val vivoModelCounts = validConfirmed
            .filter { it.brandId == "vivo" }
            .groupBy { it.modelName?.takeIf { n -> n.isNotBlank() } ?: "Sin modelo" }
            .map { (modelName, ops) ->
                ModelCount(modelName = modelName, confirmedUnits = ops.sumOf { it.quantity })
            }
            .sortedWith(compareByDescending<ModelCount> { it.confirmedUnits }.thenBy { it.modelName })

        val otherBrandsList = brands
            .filter { !it.isPrimary && it.id != "vivo" }
            .filter { !(groupRedmiInXiaomi && it.id == "redmi") }
            .sortedBy { it.sortOrder }
            .map { brand ->
                BrandCount(
                    brand = brand,
                    confirmedUnits = unitsByBrand[brand.id] ?: 0
                )
            }

        val totalConfirmed = vivoCount + otherBrandsList.sumOf { it.confirmedUnits }

        val sb = StringBuilder()
        val cleanStore = storeName.trim().ifEmpty { "Éxito San Pedro" }
        sb.append("📍 ").append(cleanStore).append('\n')
        sb.append("🎯 Reporte")
        if (periodLabel.isNotBlank()) {
            sb.append(" (").append(periodLabel).append(")")
        }
        sb.append('\n')
        sb.append("📱 Ventas Vivo").append('\n')
        sb.append("• ").append(vivoBrand?.reportName ?: "Vivo").append(": ").append(vivoCount).append('\n')
        sb.append(DIVIDER)
        for (item in otherBrandsList) {
            sb.append('\n')
            sb.append("🔸 ").append(item.brand.reportName).append(": ").append(item.confirmedUnits)
        }

        return CommercialReport(
            storeName = cleanStore,
            periodLabel = periodLabel,
            vivoConfirmedUnits = vivoCount,
            vivoByModel = vivoModelCounts,
            otherBrands = otherBrandsList,
            totalConfirmedUnits = totalConfirmed,
            formattedMessage = sb.toString()
        )
    }
}
