package com.mostra.exito.domain

enum class SaleStatus(val dbValue: String, val displayName: String) {
    PENDING("PENDING", "Pendiente"),
    CONFIRMED("CONFIRMED", "Confirmada"),
    CANCELLED("CANCELLED", "Cancelada");

    companion object {
        fun fromDb(value: String): SaleStatus =
            entries.firstOrNull { it.dbValue == value } ?: PENDING
    }
}

enum class MovementType(val dbValue: String, val displayName: String) {
    INITIAL("INITIAL", "Stock inicial"),
    ENTRY("ENTRY", "Ingreso"),
    SALE_OUT("SALE_OUT", "Salida por venta"),
    MANUAL_OUT("MANUAL_OUT", "Salida manual"),
    ADJUSTMENT("ADJUSTMENT", "Ajuste");

    companion object {
        fun fromDb(value: String): MovementType =
            entries.firstOrNull { it.dbValue == value } ?: ADJUSTMENT
    }
}

enum class ReportPeriodType {
    DAY,
    RANGE,
    MONTH
}

data class Brand(
    val id: String,
    val displayName: String,
    val reportName: String,
    val isPrimary: Boolean,
    val sortOrder: Int,
    val active: Boolean = true
)

data class AppSettings(
    val storeName: String = "Éxito San Pedro",
    val lowStockThreshold: Int = 3,
    val promoterName: String = "Promotor vivo"
)

data class Gift(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val isAvailable: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

data class PhoneModel(
    val id: Long = 0L,
    val brandId: String = "vivo",
    val name: String,
    val description: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ProductReference(
    val id: Long = 0L,
    val modelId: Long,
    val brandId: String = "vivo",
    val storageGb: String,
    val ramGb: String,
    val color: String,
    val mainCameraMp: String? = null,
    val plu: String,
    val ean8: String,
    val priceCop: Long? = null,
    val stockQuantity: Int = 0,
    val giftId: Long? = null,
    val isActive: Boolean = true,
    val externalCatalogId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ReferenceDetail(
    val reference: ProductReference,
    val modelName: String,
    val modelActive: Boolean,
    val directGift: Gift?,
    val modelGifts: List<Gift>
) {
    val activeGifts: List<Gift>
        get() {
            val all = mutableListOf<Gift>()
            if (directGift != null && directGift.isAvailable) {
                all.add(directGift)
            }
            for (g in modelGifts) {
                if (g.isAvailable && all.none { it.id == g.id }) {
                    all.add(g)
                }
            }
            return all
        }

    val specLabel: String
        get() = "${reference.storageGb} · ${reference.ramGb} RAM"

    val fullReferenceLabel: String
        get() = "${reference.storageGb} · ${reference.ramGb} RAM · ${reference.color}"
}

data class StorageRamGroup(
    val modelId: Long,
    val modelName: String,
    val storageGb: String,
    val ramGb: String,
    val references: List<ReferenceDetail>
) {
    val title: String
        get() = "$storageGb  $ramGb RAM"

    val totalStock: Int
        get() = references.sumOf { it.reference.stockQuantity }

    val availableGifts: List<Gift>
        get() = references
            .flatMap { it.activeGifts }
            .distinctBy { it.id }

    val minPriceCop: Long?
        get() = references.mapNotNull { it.reference.priceCop }.minOrNull()

    val maxPriceCop: Long?
        get() = references.mapNotNull { it.reference.priceCop }.maxOrNull()

    val mainCameraLabel: String?
        get() = references
            .mapNotNull { it.reference.mainCameraMp?.trim()?.takeIf { mp -> mp.isNotEmpty() } }
            .distinct()
            .joinToString(" / ")
            .takeIf { it.isNotEmpty() }
}

data class ModelSummary(
    val model: PhoneModel,
    val references: List<ReferenceDetail>,
    val modelGifts: List<Gift>
) {
    val activeReferences: List<ReferenceDetail>
        get() = references.filter { it.reference.isActive }

    val totalStock: Int
        get() = activeReferences.sumOf { it.reference.stockQuantity }

    fun hasLowStock(threshold: Int): Boolean =
        activeReferences.any { it.reference.stockQuantity <= threshold }
}

data class InventoryMovement(
    val id: Long = 0L,
    val referenceId: Long,
    val modelName: String,
    val referenceLabel: String,
    val plu: String,
    val type: MovementType,
    val quantityDelta: Int,
    val stockAfter: Int,
    val giftNote: String? = null,
    val note: String? = null,
    val saleOperationId: Long? = null,
    val promoterId: String = "local_promoter",
    val createdAt: Long = System.currentTimeMillis()
)

data class SaleOperation(
    val id: Long = 0L,
    val brandId: String,
    val brandName: String,
    val modelId: Long? = null,
    val modelName: String? = null,
    val referenceId: Long? = null,
    val referenceLabel: String? = null,
    val quantity: Int = 1,
    val priceCop: Long? = null,
    val plu: String? = null,
    val ean8: String? = null,
    val giftsDelivered: String? = null,
    val status: SaleStatus = SaleStatus.PENDING,
    val promoterId: String = "local_promoter",
    val createdAt: Long = System.currentTimeMillis(),
    val confirmedAt: Long? = null,
    val cancelledAt: Long? = null
)

data class BrandCount(
    val brand: Brand,
    val confirmedUnits: Int
)

data class ModelCount(
    val modelName: String,
    val confirmedUnits: Int
)

data class DashboardSummary(
    val confirmedTodayTotal: Int,
    val confirmedTodayVivo: Int,
    val confirmedTodayOthers: Int,
    val pendingCount: Int,
    val confirmedCountToday: Int,
    val cancelledCountToday: Int,
    val totalVivoUnitsAvailable: Int,
    val activeVivoModelsCount: Int,
    val lowStockReferencesCount: Int,
    val brandCountsToday: List<BrandCount>
)

data class CommercialReport(
    val storeName: String,
    val periodLabel: String,
    val vivoConfirmedUnits: Int,
    val vivoByModel: List<ModelCount>,
    val otherBrands: List<BrandCount>,
    val totalConfirmedUnits: Int,
    val formattedMessage: String
)

data class ConfirmSaleResult(
    val confirmed: Boolean,
    val stockWasZero: Boolean,
    val remainingStock: Int?
)
