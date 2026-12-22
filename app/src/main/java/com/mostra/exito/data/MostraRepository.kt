package com.mostra.exito.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.mostra.exito.domain.*
import java.util.concurrent.CopyOnWriteArraySet

class MostraRepository(context: Context) {

    private val dbHelper = MostraDatabaseHelper(context.applicationContext)
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun addChangeListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeChangeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        for (listener in listeners) {
            listener.invoke()
        }
    }

    // -------------------------------------------------------------------------
    // Settings
    // -------------------------------------------------------------------------

    fun getSettings(): AppSettings {
        val db = dbHelper.readableDatabase
        val map = mutableMapOf<String, String>()
        db.rawQuery("SELECT key, value FROM app_settings", null).use { c ->
            while (c.moveToNext()) {
                map[c.getString(0)] = c.getString(1)
            }
        }
        return AppSettings(
            storeName = map[MostraDatabaseHelper.KEY_STORE_NAME] ?: "Éxito San Pedro",
            lowStockThreshold = map[MostraDatabaseHelper.KEY_LOW_STOCK_THRESHOLD]?.toIntOrNull() ?: 3,
            promoterName = map[MostraDatabaseHelper.KEY_PROMOTER_NAME] ?: "Promotor vivo"
        )
    }

    fun updateStoreName(name: String) {
        val clean = name.trim().ifEmpty { "Éxito San Pedro" }
        saveSetting(MostraDatabaseHelper.KEY_STORE_NAME, clean)
        notifyChanged()
    }

    fun updateLowStockThreshold(threshold: Int) {
        saveSetting(MostraDatabaseHelper.KEY_LOW_STOCK_THRESHOLD, threshold.coerceIn(0, 50).toString())
        notifyChanged()
    }

    private fun saveSetting(key: String, value: String) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        db.insertWithOnConflict("app_settings", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
    }

    // -------------------------------------------------------------------------
    // Brands
    // -------------------------------------------------------------------------

    fun getAllBrands(): List<Brand> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<Brand>()
        db.rawQuery(
            "SELECT id, display_name, report_name, is_primary, sort_order, active FROM brands WHERE active = 1 ORDER BY sort_order ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Brand(
                        id = c.getString(0),
                        displayName = c.getString(1),
                        reportName = c.getString(2),
                        isPrimary = c.getInt(3) == 1,
                        sortOrder = c.getInt(4),
                        active = c.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    fun getBrandById(brandId: String): Brand? = getAllBrands().firstOrNull { it.id == brandId }

    // -------------------------------------------------------------------------
    // Gifts (Obsequios)
    // -------------------------------------------------------------------------

    fun getAllGifts(onlyAvailable: Boolean = false): List<Gift> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<Gift>()
        val sql = if (onlyAvailable) {
            "SELECT id, name, description, is_available, created_at FROM gifts WHERE is_available = 1 ORDER BY name COLLATE NOCASE ASC"
        } else {
            "SELECT id, name, description, is_available, created_at FROM gifts ORDER BY is_available DESC, name COLLATE NOCASE ASC"
        }
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Gift(
                        id = c.getLong(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        isAvailable = c.getInt(3) == 1,
                        createdAt = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun saveGift(id: Long?, name: String, description: String, isAvailable: Boolean): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "El nombre del obsequio es obligatorio." }
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("name", cleanName)
            put("description", description.trim())
            put("is_available", if (isAvailable) 1 else 0)
        }
        val resultId = if (id == null || id <= 0L) {
            cv.put("created_at", System.currentTimeMillis())
            db.insert("gifts", null, cv)
        } else {
            db.update("gifts", cv, "id = ?", arrayOf(id.toString()))
            id
        }
        notifyChanged()
        return resultId
    }

    fun setGiftAvailability(giftId: Long, available: Boolean) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply { put("is_available", if (available) 1 else 0) }
        db.update("gifts", cv, "id = ?", arrayOf(giftId.toString()))
        notifyChanged()
    }

    fun getGiftsForModel(modelId: Long): List<Gift> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<Gift>()
        db.rawQuery(
            """
            SELECT g.id, g.name, g.description, g.is_available, g.created_at
            FROM gifts g
            INNER JOIN model_gifts mg ON mg.gift_id = g.id
            WHERE mg.model_id = ?
            ORDER BY g.name COLLATE NOCASE ASC
            """.trimIndent(),
            arrayOf(modelId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Gift(
                        id = c.getLong(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        isAvailable = c.getInt(3) == 1,
                        createdAt = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun setModelGifts(modelId: Long, giftIds: List<Long>) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("model_gifts", "model_id = ?", arrayOf(modelId.toString()))
            for (giftId in giftIds.distinct()) {
                val cv = ContentValues().apply {
                    put("model_id", modelId)
                    put("gift_id", giftId)
                }
                db.insert("model_gifts", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    // -------------------------------------------------------------------------
    // Vivo Models & References
    // -------------------------------------------------------------------------

    fun getVivoModels(onlyActive: Boolean = false): List<PhoneModel> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<PhoneModel>()
        val sql = if (onlyActive) {
            "SELECT id, brand_id, name, description, is_active, created_at, updated_at FROM phone_models WHERE brand_id = 'vivo' AND is_active = 1 ORDER BY name COLLATE NOCASE ASC"
        } else {
            "SELECT id, brand_id, name, description, is_active, created_at, updated_at FROM phone_models WHERE brand_id = 'vivo' ORDER BY is_active DESC, name COLLATE NOCASE ASC"
        }
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    PhoneModel(
                        id = c.getLong(0),
                        brandId = c.getString(1),
                        name = c.getString(2),
                        description = c.getString(3),
                        isActive = c.getInt(4) == 1,
                        createdAt = c.getLong(5),
                        updatedAt = c.getLong(6)
                    )
                )
            }
        }
        return list
    }

    fun getModelById(modelId: Long): PhoneModel? {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT id, brand_id, name, description, is_active, created_at, updated_at FROM phone_models WHERE id = ?",
            arrayOf(modelId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                return PhoneModel(
                    id = c.getLong(0),
                    brandId = c.getString(1),
                    name = c.getString(2),
                    description = c.getString(3),
                    isActive = c.getInt(4) == 1,
                    createdAt = c.getLong(5),
                    updatedAt = c.getLong(6)
                )
            }
        }
        return null
    }

    fun saveModel(
        id: Long?,
        name: String,
        description: String,
        isActive: Boolean,
        giftIds: List<Long>? = null
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "El nombre comercial del modelo es obligatorio." }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        var savedId = id ?: 0L
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("brand_id", "vivo")
                put("name", cleanName)
                put("description", description.trim())
                put("is_active", if (isActive) 1 else 0)
                put("updated_at", now)
            }
            savedId = if (id == null || id <= 0L) {
                cv.put("created_at", now)
                db.insert("phone_models", null, cv)
            } else {
                db.update("phone_models", cv, "id = ?", arrayOf(id.toString()))
                id
            }
            if (giftIds != null && savedId > 0L) {
                db.delete("model_gifts", "model_id = ?", arrayOf(savedId.toString()))
                for (gid in giftIds.distinct()) {
                    val gcv = ContentValues().apply {
                        put("model_id", savedId)
                        put("gift_id", gid)
                    }
                    db.insert("model_gifts", null, gcv)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
        return savedId
    }

    fun setModelActive(modelId: Long, active: Boolean) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("is_active", if (active) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        db.update("phone_models", cv, "id = ?", arrayOf(modelId.toString()))
        notifyChanged()
    }

    /**
     * Permanently deletes a deactivated model, its references, model_gifts, and reference movements.
     * Preserves historical sales_operations rows so commercial reports remain intact.
     */
    fun deleteModelPermanently(modelId: Long): Boolean {
        val db = dbHelper.writableDatabase
        var deleted = false
        db.beginTransaction()
        try {
            val idArg = arrayOf(modelId.toString())
            db.delete("product_references", "model_id = ?", idArg)
            db.delete("model_gifts", "model_id = ?", idArg)
            val rows = db.delete("phone_models", "id = ?", idArg)
            deleted = rows > 0
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (deleted) notifyChanged()
        return deleted
    }

    fun getAllModelSummaries(): List<ModelSummary> {
        val models = getVivoModels(onlyActive = false)
        val allRefs = getAllReferenceDetails(onlyActive = false)
        val refsByModel = allRefs.groupBy { it.reference.modelId }
        return models.map { model ->
            ModelSummary(
                model = model,
                references = refsByModel[model.id].orEmpty(),
                modelGifts = getGiftsForModel(model.id)
            )
        }
    }

    fun getAllReferenceDetails(onlyActive: Boolean = false): List<ReferenceDetail> {
        val db = dbHelper.readableDatabase
        val giftsById = getAllGifts(onlyAvailable = false).associateBy { it.id }
        val modelGiftsMap = mutableMapOf<Long, MutableList<Gift>>()
        db.rawQuery("SELECT model_id, gift_id FROM model_gifts", null).use { c ->
            while (c.moveToNext()) {
                val mId = c.getLong(0)
                val gId = c.getLong(1)
                val gift = giftsById[gId]
                if (gift != null) {
                    modelGiftsMap.getOrPut(mId) { mutableListOf() }.add(gift)
                }
            }
        }

        val where = if (onlyActive) "WHERE r.is_active = 1 AND m.is_active = 1" else ""
        val sql = """
            SELECT r.id, r.model_id, r.brand_id, r.storage_gb, r.ram_gb, r.color, r.main_camera_mp,
                   r.plu, r.ean8, r.price_cop, r.stock_quantity, r.gift_id, r.is_active,
                   r.external_catalog_id, r.created_at, r.updated_at,
                   m.name, m.is_active
            FROM product_references r
            INNER JOIN phone_models m ON m.id = r.model_id
            $where
            ORDER BY m.name COLLATE NOCASE ASC, r.storage_gb DESC, r.ram_gb DESC, r.color COLLATE NOCASE ASC
        """.trimIndent()

        val list = mutableListOf<ReferenceDetail>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val ref = readReference(c)
                val modelName = c.getString(16)
                val modelActive = c.getInt(17) == 1
                list.add(
                    ReferenceDetail(
                        reference = ref,
                        modelName = modelName,
                        modelActive = modelActive,
                        directGift = ref.giftId?.let { giftsById[it] },
                        modelGifts = modelGiftsMap[ref.modelId].orEmpty()
                    )
                )
            }
        }
        return list
    }

    fun getReferencesForModel(modelId: Long, onlyActive: Boolean = false): List<ReferenceDetail> {
        return getAllReferenceDetails(onlyActive = onlyActive)
            .filter { it.reference.modelId == modelId }
    }

    fun getReferenceDetailById(referenceId: Long): ReferenceDetail? {
        return getAllReferenceDetails(onlyActive = false)
            .firstOrNull { it.reference.id == referenceId }
    }

    fun getStorageRamGroupsForModel(modelId: Long): List<StorageRamGroup> {
        val model = getModelById(modelId) ?: return emptyList()
        val refs = getReferencesForModel(modelId, onlyActive = true)
        return refs
            .groupBy { "${it.reference.storageGb.trim().uppercase()}|${it.reference.ramGb.trim().uppercase()}" }
            .values
            .map { groupRefs ->
                val first = groupRefs.first().reference
                StorageRamGroup(
                    modelId = modelId,
                    modelName = model.name,
                    storageGb = first.storageGb,
                    ramGb = first.ramGb,
                    references = groupRefs.sortedBy { it.reference.color.lowercase() }
                )
            }
            .sortedWith(
                compareByDescending<StorageRamGroup> { extractNumericPrefix(it.storageGb) }
                    .thenByDescending { extractNumericPrefix(it.ramGb) }
            )
    }

    private fun extractNumericPrefix(text: String): Int {
        val digits = text.takeWhile { it.isDigit() }
        return digits.toIntOrNull() ?: 0
    }

    fun saveReference(
        id: Long?,
        modelId: Long,
        storageGb: String,
        ramGb: String,
        color: String,
        mainCameraMp: String?,
        pluRaw: String,
        priceCop: Long?,
        initialStockIfNew: Int,
        giftId: Long?,
        isActive: Boolean
    ): Long {
        val cleanPlu = Ean8Generator.normalizePlu(pluRaw)
        require(Ean8Generator.isValidPlu(cleanPlu)) { "El PLU debe tener exactamente 7 dígitos numéricos." }
        val cleanStorage = storageGb.trim()
        val cleanRam = ramGb.trim()
        val cleanColor = color.trim()
        val cleanCamera = mainCameraMp?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            if (raw.all { it.isDigit() }) "$raw MP" else raw
        }
        require(cleanStorage.isNotEmpty() && cleanRam.isNotEmpty() && cleanColor.isNotEmpty()) {
            "ROM, RAM y color son obligatorios."
        }

        val ean8 = Ean8Generator.generateFromPlu(cleanPlu)
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase

        // Check duplicate PLU on another reference
        db.rawQuery(
            "SELECT id FROM product_references WHERE plu = ?",
            arrayOf(cleanPlu)
        ).use { c ->
            if (c.moveToFirst()) {
                val existingId = c.getLong(0)
                if (id == null || existingId != id) {
                    throw IllegalArgumentException("Ya existe una referencia registrada con el PLU $cleanPlu.")
                }
            }
        }

        var resultId = id ?: 0L
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("model_id", modelId)
                put("brand_id", "vivo")
                put("storage_gb", cleanStorage)
                put("ram_gb", cleanRam)
                put("color", cleanColor)
                if (cleanCamera != null) put("main_camera_mp", cleanCamera) else putNull("main_camera_mp")
                put("plu", cleanPlu)
                put("ean8", ean8)
                if (priceCop != null) put("price_cop", priceCop) else putNull("price_cop")
                if (giftId != null && giftId > 0L) put("gift_id", giftId) else putNull("gift_id")
                put("is_active", if (isActive) 1 else 0)
                put("updated_at", now)
            }

            if (id == null || id <= 0L) {
                val startStock = initialStockIfNew.coerceAtLeast(0)
                cv.put("stock_quantity", startStock)
                cv.put("created_at", now)
                resultId = db.insertOrThrow("product_references", null, cv)

                if (startStock > 0) {
                    insertMovementInternal(
                        db = db,
                        referenceId = resultId,
                        type = MovementType.INITIAL,
                        quantityDelta = startStock,
                        stockAfter = startStock,
                        giftNote = null,
                        note = "Existencia inicial",
                        saleOperationId = null,
                        createdAt = now
                    )
                }
            } else {
                db.update("product_references", cv, "id = ?", arrayOf(id.toString()))
                resultId = id
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        notifyChanged()
        return resultId
    }

    // -------------------------------------------------------------------------
    // Inventory Movements & Stock Adjustments
    // -------------------------------------------------------------------------

    fun addStockUnits(
        referenceId: Long,
        quantityToAdd: Int,
        giftIdToAssociate: Long? = null,
        giftNote: String? = null,
        note: String? = null
    ) {
        require(quantityToAdd > 0) { "La cantidad a ingresar debe ser mayor que cero." }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val currentStock = queryCurrentStock(db, referenceId)
            val newStock = currentStock + quantityToAdd
            val cv = ContentValues().apply {
                put("stock_quantity", newStock)
                put("updated_at", now)
                if (giftIdToAssociate != null && giftIdToAssociate > 0L) {
                    put("gift_id", giftIdToAssociate)
                }
            }
            db.update("product_references", cv, "id = ?", arrayOf(referenceId.toString()))
            insertMovementInternal(
                db = db,
                referenceId = referenceId,
                type = MovementType.ENTRY,
                quantityDelta = quantityToAdd,
                stockAfter = newStock,
                giftNote = giftNote?.trim()?.takeIf { it.isNotEmpty() },
                note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Ingreso de inventario",
                saleOperationId = null,
                createdAt = now
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    fun registerManualStockOutput(referenceId: Long, quantityToRemove: Int, note: String? = null) {
        require(quantityToRemove > 0) { "La cantidad de salida debe ser mayor que cero." }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val currentStock = queryCurrentStock(db, referenceId)
            require(quantityToRemove <= currentStock) {
                "Solo hay $currentStock unidades disponibles para retirar."
            }
            val newStock = currentStock - quantityToRemove
            val cv = ContentValues().apply {
                put("stock_quantity", newStock)
                put("updated_at", now)
            }
            db.update("product_references", cv, "id = ?", arrayOf(referenceId.toString()))
            insertMovementInternal(
                db = db,
                referenceId = referenceId,
                type = MovementType.MANUAL_OUT,
                quantityDelta = -quantityToRemove,
                stockAfter = newStock,
                giftNote = null,
                note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Salida manual",
                saleOperationId = null,
                createdAt = now
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    fun adjustStockExact(referenceId: Long, newExactStock: Int, note: String? = null) {
        require(newExactStock >= 0) { "Las existencias no pueden ser negativas." }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val currentStock = queryCurrentStock(db, referenceId)
            val delta = newExactStock - currentStock
            val cv = ContentValues().apply {
                put("stock_quantity", newExactStock)
                put("updated_at", now)
            }
            db.update("product_references", cv, "id = ?", arrayOf(referenceId.toString()))
            insertMovementInternal(
                db = db,
                referenceId = referenceId,
                type = MovementType.ADJUSTMENT,
                quantityDelta = delta,
                stockAfter = newExactStock,
                giftNote = null,
                note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Ajuste manual de existencias",
                saleOperationId = null,
                createdAt = now
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    fun getInventoryMovements(limit: Int = 200, referenceId: Long? = null): List<InventoryMovement> {
        val db = dbHelper.readableDatabase
        val args = mutableListOf<String>()
        val where = if (referenceId != null) {
            args.add(referenceId.toString())
            "WHERE mv.reference_id = ?"
        } else {
            ""
        }
        val sql = """
            SELECT mv.id, mv.reference_id, m.name,
                   (r.storage_gb || ' · ' || r.ram_gb || ' RAM · ' || r.color) AS ref_label,
                   r.plu, mv.type, mv.quantity_delta, mv.stock_after,
                   mv.gift_note, mv.note, mv.sale_operation_id, mv.promoter_id, mv.created_at
            FROM inventory_movements mv
            INNER JOIN product_references r ON r.id = mv.reference_id
            INNER JOIN phone_models m ON m.id = r.model_id
            $where
            ORDER BY mv.created_at DESC, mv.id DESC
            LIMIT $limit
        """.trimIndent()
        val list = mutableListOf<InventoryMovement>()
        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                list.add(
                    InventoryMovement(
                        id = c.getLong(0),
                        referenceId = c.getLong(1),
                        modelName = c.getString(2),
                        referenceLabel = c.getString(3),
                        plu = c.getString(4),
                        type = MovementType.fromDb(c.getString(5)),
                        quantityDelta = c.getInt(6),
                        stockAfter = c.getInt(7),
                        giftNote = c.getStringOrNull(8),
                        note = c.getStringOrNull(9),
                        saleOperationId = c.getLongOrNull(10),
                        promoterId = c.getString(11),
                        createdAt = c.getLong(12)
                    )
                )
            }
        }
        return list
    }

    // -------------------------------------------------------------------------
    // Sales Operations
    // -------------------------------------------------------------------------

    /**
     * Generates a PENDING vivo sale when the EAN-8 barcode is presented to the customer.
     * Does NOT deduct inventory until explicitly confirmed.
     */
    fun createPendingVivoSale(referenceId: Long): SaleOperation {
        val detail = getReferenceDetailById(referenceId)
            ?: throw IllegalArgumentException("Referencia no encontrada.")
        val now = System.currentTimeMillis()
        val giftsSnapshot = detail.activeGifts
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { it.name }

        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("brand_id", "vivo")
            put("brand_name", "vivo")
            put("model_id", detail.reference.modelId)
            put("model_name", detail.modelName)
            put("reference_id", detail.reference.id)
            put("reference_label", detail.fullReferenceLabel)
            put("quantity", 1)
            if (detail.reference.priceCop != null) put("price_cop", detail.reference.priceCop) else putNull("price_cop")
            put("plu", detail.reference.plu)
            put("ean8", detail.reference.ean8)
            if (giftsSnapshot != null) put("gifts_delivered", giftsSnapshot) else putNull("gifts_delivered")
            put("status", SaleStatus.PENDING.dbValue)
            put("promoter_id", "local_promoter")
            put("created_at", now)
        }
        val id = db.insertOrThrow("sales_operations", null, cv)
        notifyChanged()
        return getSaleById(id)!!
    }

    /**
     * Quick 1-tap registration for competitor brands (confirmed immediately).
     */
    fun registerQuickCompetitorSale(brandId: String): SaleOperation {
        val brand = getBrandById(brandId)
            ?: throw IllegalArgumentException("Marca no encontrada: $brandId")
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("brand_id", brand.id)
            put("brand_name", brand.displayName)
            put("quantity", 1)
            put("status", SaleStatus.CONFIRMED.dbValue)
            put("promoter_id", "local_promoter")
            put("created_at", now)
            put("confirmed_at", now)
        }
        val id = db.insertOrThrow("sales_operations", null, cv)
        notifyChanged()
        return getSaleById(id)!!
    }

    /**
     * Removes the most recent CONFIRMED sale today for a competitor brand cleanly
     * without piling up cancelled records.
     */
    fun undoLatestCompetitorSaleToday(brandId: String): Boolean {
        val now = System.currentTimeMillis()
        val start = Formatters.startOfDay(now)
        val end = Formatters.endOfDay(now)
        val db = dbHelper.writableDatabase

        var targetId: Long? = null
        db.rawQuery(
            """
            SELECT id FROM sales_operations
            WHERE brand_id = ? AND status = 'CONFIRMED' AND created_at BETWEEN CAST(? AS INTEGER) AND CAST(? AS INTEGER)
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(brandId, start.toString(), end.toString())
        ).use { c ->
            if (c.moveToFirst()) targetId = c.getLong(0)
        }

        val id = targetId ?: return false
        val deleted = db.delete("sales_operations", "id = ?", arrayOf(id.toString()))
        if (deleted > 0) {
            notifyChanged()
            return true
        }
        return false
    }

    /**
     * Reverts a CONFIRMED sale (rollback):
     * - If it is a vivo sale linked to a reference, automatically restores its stock and logs a movement.
     * - Either returns the operation to PENDING (returnToPending = true) or removes the confirmed record completely.
     */
    fun rollbackConfirmedSale(saleId: Long, returnToPending: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        var reverted = false

        db.beginTransaction()
        try {
            val op = querySaleById(db, saleId) ?: return false
            if (op.status != SaleStatus.CONFIRMED) return false

            if (op.brandId == "vivo" && op.referenceId != null) {
                val currentStock = queryCurrentStockOrNull(db, op.referenceId)
                if (currentStock != null) {
                    val restoredStock = currentStock + op.quantity
                    val rcv = ContentValues().apply {
                        put("stock_quantity", restoredStock)
                        put("updated_at", now)
                    }
                    db.update("product_references", rcv, "id = ?", arrayOf(op.referenceId.toString()))

                    insertMovementInternal(
                        db = db,
                        referenceId = op.referenceId,
                        type = MovementType.ADJUSTMENT,
                        quantityDelta = op.quantity,
                        stockAfter = restoredStock,
                        giftNote = null,
                        note = if (returnToPending) {
                            "Venta #$saleId devuelta a pendiente"
                        } else {
                            "Rollback de venta confirmada #$saleId"
                        },
                        saleOperationId = if (returnToPending) saleId else null,
                        createdAt = now
                    )
                }
            }

            if (returnToPending) {
                val cv = ContentValues().apply {
                    put("status", SaleStatus.PENDING.dbValue)
                    putNull("confirmed_at")
                    putNull("cancelled_at")
                }
                db.update("sales_operations", cv, "id = ?", arrayOf(saleId.toString()))
            } else {
                db.delete("sales_operations", "id = ?", arrayOf(saleId.toString()))
            }

            reverted = true
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        if (reverted) notifyChanged()
        return reverted
    }

    /**
     * Deletes a single CANCELLED sale operation from history.
     */
    fun deleteCancelledSale(saleId: Long): Boolean {
        val db = dbHelper.writableDatabase
        val rows = db.delete(
            "sales_operations",
            "id = ? AND status = ?",
            arrayOf(saleId.toString(), SaleStatus.CANCELLED.dbValue)
        )
        if (rows > 0) {
            notifyChanged()
            return true
        }
        return false
    }

    /**
     * Removes all CANCELLED operations from history.
     */
    fun clearAllCancelledSales(): Int {
        val db = dbHelper.writableDatabase
        val rows = db.delete("sales_operations", "status = ?", arrayOf(SaleStatus.CANCELLED.dbValue))
        if (rows > 0) notifyChanged()
        return rows
    }

    /**
     * Rolls back all CONFIRMED vivo sales for today (restoring stock) and removes them.
     */
    fun rollbackTodayConfirmedVivoSales(): Int {
        val now = System.currentTimeMillis()
        val todayVivoConfirmed = getSalesHistory(
            brandId = "vivo",
            status = SaleStatus.CONFIRMED,
            startMillis = Formatters.startOfDay(now),
            endMillis = Formatters.endOfDay(now)
        )
        var count = 0
        for (op in todayVivoConfirmed) {
            if (rollbackConfirmedSale(op.id, returnToPending = false)) {
                count++
            }
        }
        return count
    }

    /**
     * Clears today's CONFIRMED and CANCELLED operations, restoring vivo stock for any confirmed vivo sales.
     */
    fun clearTodayConfirmedAndCancelled(): Int {
        val now = System.currentTimeMillis()
        val start = Formatters.startOfDay(now)
        val end = Formatters.endOfDay(now)
        val todayOps = getSalesHistory(startMillis = start, endMillis = end)
        var count = 0
        for (op in todayOps) {
            when (op.status) {
                SaleStatus.CONFIRMED -> {
                    if (rollbackConfirmedSale(op.id, returnToPending = false)) count++
                }
                SaleStatus.CANCELLED -> {
                    if (deleteCancelledSale(op.id)) count++
                }
                SaleStatus.PENDING -> Unit
            }
        }
        return count
    }

    /**
     * Confirms a PENDING operation. If it is a vivo operation linked to a reference,
     * automatically deducts 1 unit from stock and logs a SALE_OUT movement.
     */
    fun confirmPendingSale(saleId: Long): ConfirmSaleResult {
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        var stockWasZero = false
        var remainingStock: Int? = null
        var confirmed = false

        db.beginTransaction()
        try {
            val op = querySaleById(db, saleId)
                ?: throw IllegalArgumentException("Operación #$saleId no encontrada.")
            if (op.status != SaleStatus.PENDING) {
                return ConfirmSaleResult(confirmed = false, stockWasZero = false, remainingStock = null)
            }

            val cv = ContentValues().apply {
                put("status", SaleStatus.CONFIRMED.dbValue)
                put("confirmed_at", now)
            }
            db.update("sales_operations", cv, "id = ?", arrayOf(saleId.toString()))

            if (op.brandId == "vivo" && op.referenceId != null) {
                val currentStock = queryCurrentStock(db, op.referenceId)
                stockWasZero = currentStock < op.quantity
                val newStock = (currentStock - op.quantity).coerceAtLeast(0)
                val actualDelta = newStock - currentStock
                remainingStock = newStock

                val rcv = ContentValues().apply {
                    put("stock_quantity", newStock)
                    put("updated_at", now)
                }
                db.update("product_references", rcv, "id = ?", arrayOf(op.referenceId.toString()))

                insertMovementInternal(
                    db = db,
                    referenceId = op.referenceId,
                    type = MovementType.SALE_OUT,
                    quantityDelta = if (actualDelta == 0) -op.quantity else actualDelta,
                    stockAfter = newStock,
                    giftNote = op.giftsDelivered,
                    note = "Venta confirmada #$saleId",
                    saleOperationId = saleId,
                    createdAt = now
                )
            }

            confirmed = true
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        if (confirmed) notifyChanged()
        return ConfirmSaleResult(
            confirmed = confirmed,
            stockWasZero = stockWasZero,
            remainingStock = remainingStock
        )
    }

    /**
     * Cancels a PENDING operation without modifying inventory.
     */
    fun cancelPendingSale(saleId: Long): Boolean {
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("status", SaleStatus.CANCELLED.dbValue)
            put("cancelled_at", now)
        }
        val rows = db.update(
            "sales_operations",
            cv,
            "id = ? AND status = ?",
            arrayOf(saleId.toString(), SaleStatus.PENDING.dbValue)
        )
        if (rows > 0) {
            notifyChanged()
            return true
        }
        return false
    }

    fun getSaleById(saleId: Long): SaleOperation? = querySaleById(dbHelper.readableDatabase, saleId)

    fun getPendingSales(): List<SaleOperation> {
        return getSalesHistory(status = SaleStatus.PENDING)
    }

    fun getSalesHistory(
        brandId: String? = null,
        status: SaleStatus? = null,
        startMillis: Long? = null,
        endMillis: Long? = null,
        query: String? = null
    ): List<SaleOperation> {
        val db = dbHelper.readableDatabase
        val conditions = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (!brandId.isNullOrBlank()) {
            conditions.add("brand_id = ?")
            args.add(brandId)
        }
        if (status != null) {
            conditions.add("status = ?")
            args.add(status.dbValue)
        }
        if (startMillis != null && endMillis != null) {
            conditions.add("created_at BETWEEN CAST(? AS INTEGER) AND CAST(? AS INTEGER)")
            args.add(startMillis.toString())
            args.add(endMillis.toString())
        }
        if (!query.isNullOrBlank()) {
            val like = "%${query.trim()}%"
            conditions.add("(COALESCE(model_name,'') LIKE ? OR COALESCE(reference_label,'') LIKE ? OR COALESCE(plu,'') LIKE ? OR COALESCE(ean8,'') LIKE ? OR brand_name LIKE ?)")
            repeat(5) { args.add(like) }
        }

        val whereClause = if (conditions.isEmpty()) "" else "WHERE ${conditions.joinToString(" AND ")}"
        val sql = """
            SELECT id, brand_id, brand_name, model_id, model_name, reference_id, reference_label,
                   quantity, price_cop, plu, ean8, gifts_delivered, status, promoter_id,
                   created_at, confirmed_at, cancelled_at
            FROM sales_operations
            $whereClause
            ORDER BY created_at DESC, id DESC
        """.trimIndent()

        val list = mutableListOf<SaleOperation>()
        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                list.add(readSaleOperation(c))
            }
        }
        return list
    }

    // -------------------------------------------------------------------------
    // Dashboard & Commercial Reports
    // -------------------------------------------------------------------------

    fun getDashboardSummary(referenceDayMillis: Long = System.currentTimeMillis()): DashboardSummary {
        val settings = getSettings()
        val brands = getAllBrands()
        val start = Formatters.startOfDay(referenceDayMillis)
        val end = Formatters.endOfDay(referenceDayMillis)

        val todayOps = getSalesHistory(startMillis = start, endMillis = end)
        val allPending = getPendingSales()

        val confirmedToday = todayOps.filter { it.status == SaleStatus.CONFIRMED }
        val cancelledToday = todayOps.filter { it.status == SaleStatus.CANCELLED }

        val confirmedVivo = confirmedToday.filter { it.brandId == "vivo" }.sumOf { it.quantity }
        val confirmedOthers = confirmedToday.filter { it.brandId != "vivo" }.sumOf { it.quantity }

        val byBrandMap = confirmedToday.groupBy { it.brandId }.mapValues { (_, ops) -> ops.sumOf { it.quantity } }
        val brandCounts = brands.map { brand ->
            BrandCount(brand = brand, confirmedUnits = byBrandMap[brand.id] ?: 0)
        }

        val activeRefs = getAllReferenceDetails(onlyActive = true)
        val activeModels = getVivoModels(onlyActive = true)
        val totalVivoUnits = activeRefs.sumOf { it.reference.stockQuantity }
        val lowStockCount = activeRefs.count { it.reference.stockQuantity <= settings.lowStockThreshold }

        return DashboardSummary(
            confirmedTodayTotal = confirmedVivo + confirmedOthers,
            confirmedTodayVivo = confirmedVivo,
            confirmedTodayOthers = confirmedOthers,
            pendingCount = allPending.size,
            confirmedCountToday = confirmedToday.size,
            cancelledCountToday = cancelledToday.size,
            totalVivoUnitsAvailable = totalVivoUnits,
            activeVivoModelsCount = activeModels.size,
            lowStockReferencesCount = lowStockCount,
            brandCountsToday = brandCounts
        )
    }

    fun generateCommercialReport(
        startMillis: Long,
        endMillis: Long,
        periodLabel: String
    ): CommercialReport {
        val settings = getSettings()
        val brands = getAllBrands()
        // Use CAST(? AS INTEGER) because SQLite COALESCE(...) has NONE affinity
        // and Android rawQuery binds selectionArgs as TEXT.
        val db = dbHelper.readableDatabase
        val confirmedOps = mutableListOf<SaleOperation>()
        db.rawQuery(
            """
            SELECT id, brand_id, brand_name, model_id, model_name, reference_id, reference_label,
                   quantity, price_cop, plu, ean8, gifts_delivered, status, promoter_id,
                   created_at, confirmed_at, cancelled_at
            FROM sales_operations
            WHERE status = 'CONFIRMED'
              AND COALESCE(confirmed_at, created_at) BETWEEN CAST(? AS INTEGER) AND CAST(? AS INTEGER)
            ORDER BY COALESCE(confirmed_at, created_at) DESC
            """.trimIndent(),
            arrayOf(startMillis.toString(), endMillis.toString())
        ).use { c ->
            while (c.moveToNext()) {
                confirmedOps.add(readSaleOperation(c))
            }
        }

        return ReportFormatter.buildReport(
            storeName = settings.storeName,
            periodLabel = periodLabel,
            brands = brands,
            confirmedOperations = confirmedOps
        )
    }

    // -------------------------------------------------------------------------
    // Internal DB helpers
    // -------------------------------------------------------------------------

    private fun queryCurrentStock(db: android.database.sqlite.SQLiteDatabase, referenceId: Long): Int {
        return queryCurrentStockOrNull(db, referenceId)
            ?: throw IllegalArgumentException("Referencia #$referenceId no encontrada.")
    }

    private fun queryCurrentStockOrNull(db: android.database.sqlite.SQLiteDatabase, referenceId: Long): Int? {
        db.rawQuery(
            "SELECT stock_quantity FROM product_references WHERE id = ?",
            arrayOf(referenceId.toString())
        ).use { c ->
            if (c.moveToFirst()) return c.getInt(0)
        }
        return null
    }

    private fun insertMovementInternal(
        db: android.database.sqlite.SQLiteDatabase,
        referenceId: Long,
        type: MovementType,
        quantityDelta: Int,
        stockAfter: Int,
        giftNote: String?,
        note: String?,
        saleOperationId: Long?,
        createdAt: Long
    ) {
        val cv = ContentValues().apply {
            put("reference_id", referenceId)
            put("type", type.dbValue)
            put("quantity_delta", quantityDelta)
            put("stock_after", stockAfter)
            if (giftNote != null) put("gift_note", giftNote) else putNull("gift_note")
            if (note != null) put("note", note) else putNull("note")
            if (saleOperationId != null) put("sale_operation_id", saleOperationId) else putNull("sale_operation_id")
            put("promoter_id", "local_promoter")
            put("created_at", createdAt)
        }
        db.insertOrThrow("inventory_movements", null, cv)
    }

    private fun querySaleById(db: android.database.sqlite.SQLiteDatabase, saleId: Long): SaleOperation? {
        db.rawQuery(
            """
            SELECT id, brand_id, brand_name, model_id, model_name, reference_id, reference_label,
                   quantity, price_cop, plu, ean8, gifts_delivered, status, promoter_id,
                   created_at, confirmed_at, cancelled_at
            FROM sales_operations WHERE id = ?
            """.trimIndent(),
            arrayOf(saleId.toString())
        ).use { c ->
            if (c.moveToFirst()) return readSaleOperation(c)
        }
        return null
    }

    private fun readReference(c: Cursor): ProductReference {
        return ProductReference(
            id = c.getLong(0),
            modelId = c.getLong(1),
            brandId = c.getString(2),
            storageGb = c.getString(3),
            ramGb = c.getString(4),
            color = c.getString(5),
            mainCameraMp = c.getStringOrNull(6),
            plu = c.getString(7),
            ean8 = c.getString(8),
            priceCop = c.getLongOrNull(9),
            stockQuantity = c.getInt(10),
            giftId = c.getLongOrNull(11),
            isActive = c.getInt(12) == 1,
            externalCatalogId = c.getStringOrNull(13),
            createdAt = c.getLong(14),
            updatedAt = c.getLong(15)
        )
    }

    private fun readSaleOperation(c: Cursor): SaleOperation {
        return SaleOperation(
            id = c.getLong(0),
            brandId = c.getString(1),
            brandName = c.getString(2),
            modelId = c.getLongOrNull(3),
            modelName = c.getStringOrNull(4),
            referenceId = c.getLongOrNull(5),
            referenceLabel = c.getStringOrNull(6),
            quantity = c.getInt(7),
            priceCop = c.getLongOrNull(8),
            plu = c.getStringOrNull(9),
            ean8 = c.getStringOrNull(10),
            giftsDelivered = c.getStringOrNull(11),
            status = SaleStatus.fromDb(c.getString(12)),
            promoterId = c.getString(13),
            createdAt = c.getLong(14),
            confirmedAt = c.getLongOrNull(15),
            cancelledAt = c.getLongOrNull(16)
        )
    }

    private fun Cursor.getLongOrNull(index: Int): Long? = if (isNull(index)) null else getLong(index)
    private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
}
