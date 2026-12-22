package com.mostra.exito.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mostra.exito.domain.Ean8Generator

class MostraDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE app_settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE brands (
                id TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                report_name TEXT NOT NULL,
                is_primary INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL,
                active INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE phone_models (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                brand_id TEXT NOT NULL DEFAULT 'vivo',
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                is_active INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE gifts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                is_available INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE product_references (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                model_id INTEGER NOT NULL REFERENCES phone_models(id),
                brand_id TEXT NOT NULL DEFAULT 'vivo',
                storage_gb TEXT NOT NULL,
                ram_gb TEXT NOT NULL,
                color TEXT NOT NULL,
                plu TEXT NOT NULL UNIQUE,
                ean8 TEXT NOT NULL,
                price_cop INTEGER,
                stock_quantity INTEGER NOT NULL DEFAULT 0,
                gift_id INTEGER REFERENCES gifts(id) ON DELETE SET NULL,
                is_active INTEGER NOT NULL DEFAULT 1,
                external_catalog_id TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE model_gifts (
                model_id INTEGER NOT NULL REFERENCES phone_models(id) ON DELETE CASCADE,
                gift_id INTEGER NOT NULL REFERENCES gifts(id) ON DELETE CASCADE,
                PRIMARY KEY (model_id, gift_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE sales_operations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                brand_id TEXT NOT NULL,
                brand_name TEXT NOT NULL,
                model_id INTEGER,
                model_name TEXT,
                reference_id INTEGER,
                reference_label TEXT,
                quantity INTEGER NOT NULL DEFAULT 1,
                price_cop INTEGER,
                plu TEXT,
                ean8 TEXT,
                gifts_delivered TEXT,
                status TEXT NOT NULL,
                promoter_id TEXT NOT NULL DEFAULT 'local_promoter',
                created_at INTEGER NOT NULL,
                confirmed_at INTEGER,
                cancelled_at INTEGER
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE inventory_movements (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                reference_id INTEGER NOT NULL REFERENCES product_references(id) ON DELETE CASCADE,
                type TEXT NOT NULL,
                quantity_delta INTEGER NOT NULL,
                stock_after INTEGER NOT NULL,
                gift_note TEXT,
                note TEXT,
                sale_operation_id INTEGER REFERENCES sales_operations(id) ON DELETE SET NULL,
                promoter_id TEXT NOT NULL DEFAULT 'local_promoter',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_sales_status_created ON sales_operations(status, created_at)")
        db.execSQL("CREATE INDEX idx_sales_brand_created ON sales_operations(brand_id, created_at)")
        db.execSQL("CREATE INDEX idx_refs_model ON product_references(model_id)")
        db.execSQL("CREATE INDEX idx_movements_created ON inventory_movements(created_at)")

        seedInitialData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 initial schema; future migrations handled incrementally here.
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()

        // Default settings
        insertSetting(db, KEY_STORE_NAME, "Éxito San Pedro")
        insertSetting(db, KEY_LOW_STOCK_THRESHOLD, "3")
        insertSetting(db, KEY_GROUP_REDMI_IN_XIAOMI, "false")
        insertSetting(db, KEY_PROMOTER_NAME, "Promotor vivo")

        // All 10 brands from specification
        val initialBrands = listOf(
            arrayOf("vivo", "vivo", "Vivo", 1, 0),
            arrayOf("oppo", "OPPO", "Oppo", 0, 1),
            arrayOf("xiaomi", "Xiaomi", "Xiaomi", 0, 2),
            arrayOf("redmi", "Redmi", "Redmi", 0, 3),
            arrayOf("samsung", "Samsung", "Samsung", 0, 4),
            arrayOf("honor", "HONOR", "Honor", 0, 5),
            arrayOf("motorola", "Motorola", "Motorola", 0, 6),
            arrayOf("realme", "realme", "REALME", 0, 7),
            arrayOf("infinix", "Infinix", "Infinix", 0, 8),
            arrayOf("tecno", "TECNO", "TECNO", 0, 9)
        )
        for (b in initialBrands) {
            val cv = ContentValues().apply {
                put("id", b[0] as String)
                put("display_name", b[1] as String)
                put("report_name", b[2] as String)
                put("is_primary", b[3] as Int)
                put("sort_order", b[4] as Int)
                put("active", 1)
            }
            db.insert("brands", null, cv)
        }

        // Sample gifts
        val relojId = insertGift(db, "Reloj", "Reloj inteligente promocional", true, now)
        val audifonosId = insertGift(db, "Audífonos", "Audífonos inalámbricos", true, now)

        // Seed the 6 vivo models from the user's wireframe so the app is ready to test right away
        val y05Id = insertModel(db, "Y05", "Serie Y de entrada", now)
        val y11dId = insertModel(db, "Y11D", "Serie Y", now)
        val y31dId = insertModel(db, "Y31D", "Serie Y", now)
        val y315gId = insertModel(db, "Y31 5G", "Serie Y conectividad 5G", now)
        val y31s5gId = insertModel(db, "Y31S 5G", "Serie Y conectividad 5G", now)
        val v60LiteId = insertModel(db, "V60 Lite 5G", "Serie V gama media-alta", now)

        // Seed sample references matching wireframe (Y05 128 GB 4 RAM with Reloj and PLU 9031101 -> EAN-8 90311017)
        insertSeedReference(db, y05Id, "128 GB", "4 GB", "Blanco", "9031101", 1_000_000L, 5, relojId, now)
        insertSeedReference(db, y05Id, "128 GB", "4 GB", "Negro", "9031102", 1_000_000L, 5, relojId, now)
        insertSeedReference(db, y05Id, "64 GB", "4 GB", "Blanco", "9031103", 850_000L, 6, null, now)
        insertSeedReference(db, y05Id, "64 GB", "4 GB", "Negro", "9031104", 850_000L, 4, null, now)

        insertSeedReference(db, y11dId, "128 GB", "4 GB", "Negro", "9031201", 720_000L, 4, null, now)
        insertSeedReference(db, y11dId, "128 GB", "4 GB", "Azul", "9031202", 720_000L, 2, null, now)

        insertSeedReference(db, y31dId, "256 GB", "8 GB", "Negro", "9031301", 1_199_000L, 5, audifonosId, now)
        insertSeedReference(db, y31dId, "256 GB", "8 GB", "Verde", "9031302", 1_199_000L, 3, audifonosId, now)

        insertSeedReference(db, y315gId, "256 GB", "8 GB", "Negro", "9031401", 1_399_000L, 4, null, now)
        insertSeedReference(db, y31s5gId, "256 GB", "8 GB", "Plata", "9031501", 1_499_000L, 3, null, now)
        insertSeedReference(db, v60LiteId, "256 GB", "12 GB", "Negro", "9031601", 2_199_000L, 2, relojId, now)
        insertSeedReference(db, v60LiteId, "256 GB", "12 GB", "Dorado", "9031602", 2_199_000L, 2, relojId, now)
    }

    private fun insertSetting(db: SQLiteDatabase, key: String, value: String) {
        val cv = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        db.insert("app_settings", null, cv)
    }

    private fun insertGift(
        db: SQLiteDatabase,
        name: String,
        description: String,
        available: Boolean,
        now: Long
    ): Long {
        val cv = ContentValues().apply {
            put("name", name)
            put("description", description)
            put("is_available", if (available) 1 else 0)
            put("created_at", now)
        }
        return db.insert("gifts", null, cv)
    }

    private fun insertModel(db: SQLiteDatabase, name: String, description: String, now: Long): Long {
        val cv = ContentValues().apply {
            put("brand_id", "vivo")
            put("name", name)
            put("description", description)
            put("is_active", 1)
            put("created_at", now)
            put("updated_at", now)
        }
        return db.insert("phone_models", null, cv)
    }

    private fun insertSeedReference(
        db: SQLiteDatabase,
        modelId: Long,
        storage: String,
        ram: String,
        color: String,
        plu: String,
        priceCop: Long?,
        initialStock: Int,
        giftId: Long?,
        now: Long
    ) {
        val ean8 = Ean8Generator.generateFromPlu(plu)
        val cv = ContentValues().apply {
            put("model_id", modelId)
            put("brand_id", "vivo")
            put("storage_gb", storage)
            put("ram_gb", ram)
            put("color", color)
            put("plu", plu)
            put("ean8", ean8)
            if (priceCop != null) put("price_cop", priceCop) else putNull("price_cop")
            put("stock_quantity", initialStock)
            if (giftId != null) put("gift_id", giftId) else putNull("gift_id")
            put("is_active", 1)
            put("created_at", now)
            put("updated_at", now)
        }
        val refId = db.insert("product_references", null, cv)
        if (refId > 0 && initialStock > 0) {
            val mov = ContentValues().apply {
                put("reference_id", refId)
                put("type", "INITIAL")
                put("quantity_delta", initialStock)
                put("stock_after", initialStock)
                put("note", "Existencia inicial")
                put("promoter_id", "local_promoter")
                put("created_at", now)
            }
            db.insert("inventory_movements", null, mov)
        }
    }

    companion object {
        const val DATABASE_NAME = "mostra_exito.db"
        const val DATABASE_VERSION = 1

        const val KEY_STORE_NAME = "store_name"
        const val KEY_LOW_STOCK_THRESHOLD = "low_stock_threshold"
        const val KEY_GROUP_REDMI_IN_XIAOMI = "group_redmi_in_xiaomi"
        const val KEY_PROMOTER_NAME = "promoter_name"
    }
}
