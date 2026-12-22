package com.mostra.exito.ui.inventory

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.mostra.exito.MostraApp
import com.mostra.exito.R
import com.mostra.exito.data.MostraRepository
import com.mostra.exito.databinding.*
import com.mostra.exito.domain.*
import com.mostra.exito.ui.barcode.BarcodeOverlayDialog

class InventoryFragment : Fragment() {

    private enum class InvSection { MODELS, GIFTS, MOVEMENTS }
    private enum class ModelFilter { ACTIVE, LOW_STOCK, ALL, INACTIVE }

    private var _binding: FragmentInventoryBinding? = null
    private val binding get() = _binding!!
    private lateinit var repository: MostraRepository

    private var currentSection = InvSection.MODELS
    private var currentFilter = ModelFilter.ACTIVE
    private var searchQuery: String = ""

    private val repoListener: () -> Unit = {
        activity?.runOnUiThread {
            if (_binding != null) renderCurrentSection()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInventoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = (requireActivity().application as MostraApp).repository

        binding.rvInventoryModels.layoutManager = LinearLayoutManager(requireContext())
        binding.rvGifts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvMovements.layoutManager = LinearLayoutManager(requireContext())

        binding.toggleInventorySection.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            currentSection = when (checkedId) {
                R.id.btnInvGifts -> InvSection.GIFTS
                R.id.btnInvMovements -> InvSection.MOVEMENTS
                else -> InvSection.MODELS
            }
            updateSectionVisibility()
            renderCurrentSection()
        }

        binding.chipGroupInvFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: R.id.chipInvActive
            currentFilter = when (id) {
                R.id.chipInvLowStock -> ModelFilter.LOW_STOCK
                R.id.chipInvAll -> ModelFilter.ALL
                R.id.chipInvInactive -> ModelFilter.INACTIVE
                else -> ModelFilter.ACTIVE
            }
            renderModels()
        }

        binding.etInventorySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString().orEmpty()
                renderModels()
            }
        })

        binding.fabInventoryAdd.setOnClickListener {
            when (currentSection) {
                InvSection.MODELS -> showModelFormDialog(null)
                InvSection.GIFTS -> showGiftFormDialog(null)
                InvSection.MOVEMENTS -> {}
            }
        }

        updateSectionVisibility()
        renderCurrentSection()
    }

    override fun onStart() {
        super.onStart()
        repository.addChangeListener(repoListener)
        renderCurrentSection()
    }

    override fun onStop() {
        super.onStop()
        repository.removeChangeListener(repoListener)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) renderCurrentSection()
    }

    fun openModelsSection(lowStockOnly: Boolean = false) {
        currentSection = InvSection.MODELS
        currentFilter = if (lowStockOnly) ModelFilter.LOW_STOCK else ModelFilter.ACTIVE
        if (_binding == null) return
        binding.toggleInventorySection.check(R.id.btnInvModels)
        binding.chipGroupInvFilter.check(if (lowStockOnly) R.id.chipInvLowStock else R.id.chipInvActive)
        updateSectionVisibility()
        renderCurrentSection()
    }

    private fun updateSectionVisibility() {
        binding.sectionInvModels.visibility = if (currentSection == InvSection.MODELS) View.VISIBLE else View.GONE
        binding.sectionInvGifts.visibility = if (currentSection == InvSection.GIFTS) View.VISIBLE else View.GONE
        binding.sectionInvMovements.visibility = if (currentSection == InvSection.MOVEMENTS) View.VISIBLE else View.GONE

        when (currentSection) {
            InvSection.MODELS -> {
                binding.fabInventoryAdd.visibility = View.VISIBLE
                binding.fabInventoryAdd.text = "Nuevo modelo"
            }
            InvSection.GIFTS -> {
                binding.fabInventoryAdd.visibility = View.VISIBLE
                binding.fabInventoryAdd.text = "Nuevo obsequio"
            }
            InvSection.MOVEMENTS -> {
                binding.fabInventoryAdd.visibility = View.GONE
            }
        }
    }

    private fun renderCurrentSection() {
        when (currentSection) {
            InvSection.MODELS -> renderModels()
            InvSection.GIFTS -> renderGifts()
            InvSection.MOVEMENTS -> renderMovements()
        }
    }

    // =========================================================================
    // SUB-TAB 1: MODELS & REFERENCES
    // =========================================================================

    private fun renderModels() {
        val threshold = repository.getSettings().lowStockThreshold
        val query = searchQuery.trim().lowercase()
        val allModels = repository.getAllModelSummaries()

        val filtered = allModels.filter { summary ->
            val matchesFilter = when (currentFilter) {
                ModelFilter.ACTIVE -> summary.model.isActive
                ModelFilter.INACTIVE -> !summary.model.isActive
                ModelFilter.LOW_STOCK -> summary.model.isActive && summary.hasLowStock(threshold)
                ModelFilter.ALL -> true
            }
            if (!matchesFilter) return@filter false
            if (query.isEmpty()) return@filter true

            summary.model.name.lowercase().contains(query) ||
                summary.model.description.lowercase().contains(query) ||
                summary.references.any {
                    it.reference.plu.contains(query) ||
                        it.reference.ean8.contains(query) ||
                        it.reference.color.lowercase().contains(query) ||
                        it.reference.storageGb.lowercase().contains(query)
                }
        }

        if (filtered.isEmpty()) {
            binding.rvInventoryModels.visibility = View.GONE
            binding.tvInvModelsEmpty.visibility = View.VISIBLE
        } else {
            binding.tvInvModelsEmpty.visibility = View.GONE
            binding.rvInventoryModels.visibility = View.VISIBLE
            binding.rvInventoryModels.adapter = InventoryModelsAdapter(
                items = filtered,
                lowStockThreshold = threshold,
                onlyLowStockRefs = (currentFilter == ModelFilter.LOW_STOCK),
                onAddReference = { model -> showReferenceFormDialog(model, null) },
                onEditModel = { summary -> showModelFormDialog(summary) },
                onToggleModelActive = { model ->
                    val newActive = !model.isActive
                    repository.setModelActive(model.id, newActive)
                    Toast.makeText(
                        requireContext(),
                        if (newActive) "Modelo activado" else "Modelo desactivado (véelo en Inactivos para eliminar)",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onDeleteModel = { summary -> confirmDeleteModelPermanently(summary) },
                onStockIn = { ref -> showStockEntryDialog(ref) },
                onStockAdjust = { ref -> showStockAdjustDialog(ref) },
                onPreviewBarcode = { ref -> openReferenceBarcodePreview(ref) },
                onEditReference = { model, ref -> showReferenceFormDialog(model, ref) }
            )
        }
    }

    private fun openReferenceBarcodePreview(ref: ReferenceDetail) {
        BarcodeOverlayDialog.newInstance(
            ean8 = ref.reference.ean8,
            plu = ref.reference.plu,
            caption = "vivo ${ref.modelName} · ${ref.fullReferenceLabel}",
            gifts = ref.activeGifts.joinToString(", ") { it.name },
            saleId = -1L,
            previewOnly = true
        ).show(childFragmentManager, "barcode_preview_${ref.reference.id}")
    }

    private fun confirmDeleteModelPermanently(summary: ModelSummary) {
        val model = summary.model
        val refsCount = summary.references.size
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Eliminar modelo definitivamente")
            .setMessage(
                "¿Seguro que deseas eliminar vivo ${model.name} de forma permanente?\n\n" +
                    "Se eliminarán $refsCount referencia(s) asociada(s) y sus movimientos de inventario. " +
                    "El historial de ventas previas se conservará. Esta acción no se puede deshacer."
            )
            .setPositiveButton("Eliminar definitivamente") { _, _ ->
                if (repository.deleteModelPermanently(model.id)) {
                    Toast.makeText(requireContext(), "Modelo vivo ${model.name} eliminado", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // =========================================================================
    // SUB-TAB 2: GIFTS
    // =========================================================================

    private fun renderGifts() {
        val gifts = repository.getAllGifts(onlyAvailable = false)
        if (gifts.isEmpty()) {
            binding.rvGifts.visibility = View.GONE
            binding.tvGiftsEmpty.visibility = View.VISIBLE
        } else {
            binding.tvGiftsEmpty.visibility = View.GONE
            binding.rvGifts.visibility = View.VISIBLE
            binding.rvGifts.adapter = GiftsAdapter(
                gifts = gifts,
                onToggleAvailable = { gift, available ->
                    repository.setGiftAvailability(gift.id, available)
                },
                onEdit = { gift -> showGiftFormDialog(gift) }
            )
        }
    }

    // =========================================================================
    // SUB-TAB 3: MOVEMENTS
    // =========================================================================

    private fun renderMovements() {
        val movements = repository.getInventoryMovements()
        if (movements.isEmpty()) {
            binding.rvMovements.visibility = View.GONE
            binding.tvMovementsEmpty.visibility = View.VISIBLE
        } else {
            binding.tvMovementsEmpty.visibility = View.GONE
            binding.rvMovements.visibility = View.VISIBLE
            binding.rvMovements.adapter = MovementsAdapter(movements)
        }
    }

    // =========================================================================
    // CRUD & STOCK DIALOGS
    // =========================================================================

    private fun showModelFormDialog(existing: ModelSummary?) {
        val dlgBinding = DialogModelFormBinding.inflate(layoutInflater)
        val allGifts = repository.getAllGifts(onlyAvailable = false)
        val selectedGiftIds = existing?.modelGifts?.map { it.id }?.toSet().orEmpty()

        if (existing != null) {
            dlgBinding.etModelName.setText(existing.model.name)
            dlgBinding.etModelDesc.setText(existing.model.description)
            dlgBinding.switchModelActive.isChecked = existing.model.isActive
        }

        val checkBoxes = mutableListOf<Pair<Long, CheckBox>>()
        if (allGifts.isEmpty()) {
            val emptyTv = TextView(requireContext()).apply {
                text = "No hay obsequios creados aún."
                setTextColor(requireContext().getColor(R.color.text_muted))
                textSize = 12f
            }
            dlgBinding.containerModelGiftChecks.addView(emptyTv)
        } else {
            for (gift in allGifts) {
                val cb = CheckBox(requireContext()).apply {
                    text = if (gift.isAvailable) gift.name else "${gift.name} (No disponible)"
                    isChecked = selectedGiftIds.contains(gift.id)
                }
                checkBoxes.add(gift.id to cb)
                dlgBinding.containerModelGiftChecks.addView(cb)
            }
        }

        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (existing == null) "Nuevo modelo vivo" else "Editar modelo")
            .setView(dlgBinding.root)
            .setNegativeButton("Cancelar", null)

        if (existing == null) {
            builder.setPositiveButton("Guardar y agregar referencia") { _, _ ->
                try {
                    val chosenGiftIds = checkBoxes.filter { it.second.isChecked }.map { it.first }
                    val newId = repository.saveModel(
                        id = null,
                        name = dlgBinding.etModelName.text?.toString().orEmpty(),
                        description = dlgBinding.etModelDesc.text?.toString().orEmpty(),
                        isActive = dlgBinding.switchModelActive.isChecked,
                        giftIds = chosenGiftIds
                    )
                    val savedModel = repository.getModelById(newId)
                    if (savedModel != null) {
                        showReferenceFormDialog(savedModel, null)
                    }
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "Error al guardar modelo", Toast.LENGTH_LONG).show()
                }
            }
            builder.setNeutralButton("Solo modelo") { _, _ ->
                try {
                    val chosenGiftIds = checkBoxes.filter { it.second.isChecked }.map { it.first }
                    repository.saveModel(
                        id = null,
                        name = dlgBinding.etModelName.text?.toString().orEmpty(),
                        description = dlgBinding.etModelDesc.text?.toString().orEmpty(),
                        isActive = dlgBinding.switchModelActive.isChecked,
                        giftIds = chosenGiftIds
                    )
                    Toast.makeText(requireContext(), "Modelo guardado", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "Error al guardar modelo", Toast.LENGTH_LONG).show()
                }
            }
        } else {
            builder.setPositiveButton("Guardar") { _, _ ->
                try {
                    val chosenGiftIds = checkBoxes.filter { it.second.isChecked }.map { it.first }
                    repository.saveModel(
                        id = existing.model.id,
                        name = dlgBinding.etModelName.text?.toString().orEmpty(),
                        description = dlgBinding.etModelDesc.text?.toString().orEmpty(),
                        isActive = dlgBinding.switchModelActive.isChecked,
                        giftIds = chosenGiftIds
                    )
                    Toast.makeText(requireContext(), "Modelo guardado", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "Error al guardar modelo", Toast.LENGTH_LONG).show()
                }
            }
        }
        builder.show()
    }

    private fun showReferenceFormDialog(model: PhoneModel, existing: ReferenceDetail?) {
        val dlgBinding = DialogReferenceFormBinding.inflate(layoutInflater)
        dlgBinding.tvRefModelHeader.text = "Modelo: vivo ${model.name}"

        val gifts = repository.getAllGifts(onlyAvailable = false)
        val giftNames = listOf("Seleccionar obsequio...") + gifts.map {
            if (it.isAvailable) it.name else "${it.name} (No disp.)"
        }
        dlgBinding.spinnerRefGift.adapter =
            ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, giftNames)

        dlgBinding.switchRefHasGift.setOnCheckedChangeListener { _, isChecked ->
            dlgBinding.containerRefGiftSection.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        fun updateEanPreview(raw: String) {
            val clean = Ean8Generator.normalizePlu(raw)
            if (Ean8Generator.isValidPlu(clean)) {
                val ean8 = Ean8Generator.generateFromPlu(clean)
                dlgBinding.tvEanPreview.text = "EAN-8 automático: ${Ean8Generator.formatSpaced(ean8)}"
            } else {
                dlgBinding.tvEanPreview.text = "EAN-8 automático: faltan ${7 - clean.length} dígito(s) de PLU"
            }
        }

        dlgBinding.etRefPlu.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateEanPreview(s?.toString().orEmpty())
            }
        })

        if (existing != null) {
            val ref = existing.reference
            dlgBinding.etRefStorage.setText(ref.storageGb)
            dlgBinding.etRefRam.setText(ref.ramGb)
            dlgBinding.etRefColor.setText(ref.color)
            if (!ref.mainCameraMp.isNullOrBlank()) dlgBinding.etRefCameraMp.setText(ref.mainCameraMp)
            dlgBinding.etRefPlu.setText(ref.plu)
            if (ref.priceCop != null) dlgBinding.etRefPrice.setText(ref.priceCop.toString())
            dlgBinding.tilInitialStock.visibility = View.GONE
            dlgBinding.switchRefActive.isChecked = ref.isActive
            val idx = if (ref.giftId != null) gifts.indexOfFirst { it.id == ref.giftId } else -1
            if (idx >= 0) {
                dlgBinding.switchRefHasGift.isChecked = true
                dlgBinding.containerRefGiftSection.visibility = View.VISIBLE
                dlgBinding.spinnerRefGift.setSelection(idx + 1)
            }
            updateEanPreview(ref.plu)
        } else {
            updateEanPreview("")
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (existing == null) "Nueva referencia · ${model.name}" else "Editar referencia · ${model.name}")
            .setView(dlgBinding.root)
            .setPositiveButton("Guardar") { _, _ ->
                try {
                    val priceText = dlgBinding.etRefPrice.text?.toString()?.trim().orEmpty()
                    val priceCop = if (priceText.isEmpty()) null else priceText.toLongOrNull()
                    val initStock = dlgBinding.etRefInitialStock.text?.toString()?.toIntOrNull() ?: 0

                    var selectedGiftId: Long? = null
                    if (dlgBinding.switchRefHasGift.isChecked) {
                        val newGiftName = dlgBinding.etRefNewGiftName.text?.toString()?.trim().orEmpty()
                        if (newGiftName.isNotEmpty()) {
                            selectedGiftId = repository.saveGift(
                                id = null,
                                name = newGiftName,
                                description = "",
                                isAvailable = true
                            )
                        } else {
                            val spinnerIdx = dlgBinding.spinnerRefGift.selectedItemPosition
                            if (spinnerIdx > 0) {
                                selectedGiftId = gifts[spinnerIdx - 1].id
                            }
                        }
                    }

                    repository.saveReference(
                        id = existing?.reference?.id,
                        modelId = model.id,
                        storageGb = dlgBinding.etRefStorage.text?.toString().orEmpty(),
                        ramGb = dlgBinding.etRefRam.text?.toString().orEmpty(),
                        color = dlgBinding.etRefColor.text?.toString().orEmpty(),
                        mainCameraMp = dlgBinding.etRefCameraMp.text?.toString(),
                        pluRaw = dlgBinding.etRefPlu.text?.toString().orEmpty(),
                        priceCop = priceCop,
                        initialStockIfNew = initStock,
                        giftId = selectedGiftId,
                        isActive = dlgBinding.switchRefActive.isChecked
                    )
                    Toast.makeText(requireContext(), "Referencia guardada", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "Error al guardar referencia", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showStockEntryDialog(ref: ReferenceDetail) {
        val dlgBinding = DialogStockEntryBinding.inflate(layoutInflater)
        dlgBinding.tvEntryRefInfo.text =
            "vivo ${ref.modelName} · ${ref.fullReferenceLabel}\nStock actual: ${ref.reference.stockQuantity} und."

        val gifts = repository.getAllGifts(onlyAvailable = false)
        val giftLabels = listOf("Seleccionar obsequio...") + gifts.map { it.name }
        dlgBinding.spinnerEntryGift.adapter =
            ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, giftLabels)

        dlgBinding.cbEntryWithGift.setOnCheckedChangeListener { _, isChecked ->
            dlgBinding.spinnerEntryGift.visibility = if (isChecked && gifts.isNotEmpty()) View.VISIBLE else View.GONE
        }

        if (ref.directGift != null) {
            val idx = gifts.indexOfFirst { it.id == ref.directGift.id }
            if (idx >= 0) dlgBinding.spinnerEntryGift.setSelection(idx + 1)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Ingreso de unidades")
            .setView(dlgBinding.root)
            .setPositiveButton("Registrar ingreso") { _, _ ->
                val qty = dlgBinding.etEntryQty.text?.toString()?.toIntOrNull() ?: 0
                if (qty <= 0) {
                    Toast.makeText(requireContext(), "Ingresa una cantidad válida mayor a 0", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                var giftIdToLink: Long? = null
                var giftNote: String? = null
                if (dlgBinding.cbEntryWithGift.isChecked) {
                    val pos = dlgBinding.spinnerEntryGift.selectedItemPosition
                    if (pos > 0) {
                        val chosen = gifts[pos - 1]
                        giftIdToLink = chosen.id
                        giftNote = "Ingreso con obsequio: ${chosen.name}"
                    } else {
                        giftNote = "Ingreso con obsequio"
                    }
                }
                repository.addStockUnits(
                    referenceId = ref.reference.id,
                    quantityToAdd = qty,
                    giftIdToAssociate = giftIdToLink,
                    giftNote = giftNote,
                    note = dlgBinding.etEntryNote.text?.toString()
                )
                Toast.makeText(requireContext(), "+$qty unidades registradas", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showStockAdjustDialog(ref: ReferenceDetail) {
        val dlgBinding = DialogStockAdjustBinding.inflate(layoutInflater)
        dlgBinding.tvAdjustRefInfo.text =
            "vivo ${ref.modelName} · ${ref.fullReferenceLabel}\nStock actual: ${ref.reference.stockQuantity} und."

        dlgBinding.rgAdjustMode.setOnCheckedChangeListener { _, checkedId ->
            dlgBinding.tilAdjustAmount.hint = if (checkedId == R.id.rbManualOut) {
                "Unidades a retirar"
            } else {
                "Nuevo stock exacto"
            }
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Salida manual o ajuste")
            .setView(dlgBinding.root)
            .setPositiveButton("Aplicar") { _, _ ->
                try {
                    val amount = dlgBinding.etAdjustAmount.text?.toString()?.toIntOrNull()
                    if (amount == null) {
                        Toast.makeText(requireContext(), "Ingresa un número válido", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    val note = dlgBinding.etAdjustNote.text?.toString()
                    if (dlgBinding.rbManualOut.isChecked) {
                        repository.registerManualStockOutput(ref.reference.id, amount, note)
                        Toast.makeText(requireContext(), "Salida de $amount und. registrada", Toast.LENGTH_SHORT).show()
                    } else {
                        repository.adjustStockExact(ref.reference.id, amount, note)
                        Toast.makeText(requireContext(), "Stock ajustado a $amount und.", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "No se pudo aplicar", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showGiftFormDialog(existing: Gift?) {
        val dlgBinding = DialogGiftFormBinding.inflate(layoutInflater)
        if (existing != null) {
            dlgBinding.etGiftName.setText(existing.name)
            dlgBinding.etGiftDesc.setText(existing.description)
            dlgBinding.switchGiftFormAvailable.isChecked = existing.isAvailable
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (existing == null) "Nuevo obsequio" else "Editar obsequio")
            .setView(dlgBinding.root)
            .setPositiveButton("Guardar") { _, _ ->
                try {
                    repository.saveGift(
                        id = existing?.id,
                        name = dlgBinding.etGiftName.text?.toString().orEmpty(),
                        description = dlgBinding.etGiftDesc.text?.toString().orEmpty(),
                        isAvailable = dlgBinding.switchGiftFormAvailable.isChecked
                    )
                    Toast.makeText(requireContext(), "Obsequio guardado", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), e.message ?: "Error al guardar", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // =========================================================================
    // ADAPTERS
    // =========================================================================

    private class InventoryModelsAdapter(
        private val items: List<ModelSummary>,
        private val lowStockThreshold: Int,
        private val onlyLowStockRefs: Boolean,
        private val onAddReference: (PhoneModel) -> Unit,
        private val onEditModel: (ModelSummary) -> Unit,
        private val onToggleModelActive: (PhoneModel) -> Unit,
        private val onDeleteModel: (ModelSummary) -> Unit,
        private val onStockIn: (ReferenceDetail) -> Unit,
        private val onStockAdjust: (ReferenceDetail) -> Unit,
        private val onPreviewBarcode: (ReferenceDetail) -> Unit,
        private val onEditReference: (PhoneModel, ReferenceDetail) -> Unit
    ) : RecyclerView.Adapter<InventoryModelsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvInvModelName)
            val tvDesc: TextView = v.findViewById(R.id.tvInvModelDesc)
            val tvTotalStock: TextView = v.findViewById(R.id.tvInvModelTotalStock)
            val tvModelGifts: TextView = v.findViewById(R.id.tvInvModelGifts)
            val btnAddRef: MaterialButton = v.findViewById(R.id.btnAddReference)
            val btnEditModel: MaterialButton = v.findViewById(R.id.btnEditModel)
            val btnToggleActive: MaterialButton = v.findViewById(R.id.btnToggleModelActive)
            val btnDeleteModel: MaterialButton = v.findViewById(R.id.btnDeleteModel)
            val containerRefs: LinearLayout = v.findViewById(R.id.containerModelReferences)
            val tvNoRefs: TextView = v.findViewById(R.id.tvNoRefsForModel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_inventory_model, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val summary = items[position]
            val model = summary.model
            val ctx = holder.itemView.context

            holder.tvName.text = if (model.isActive) "vivo ${model.name}" else "vivo ${model.name} (Inactivo)"
            if (model.description.isNotBlank()) {
                holder.tvDesc.visibility = View.VISIBLE
                holder.tvDesc.text = model.description
            } else {
                holder.tvDesc.visibility = View.GONE
            }

            holder.tvTotalStock.text = "${summary.totalStock} und."
            holder.btnToggleActive.text = if (model.isActive) "Desactivar" else "Activar"

            val activeModelGifts = summary.modelGifts.filter { it.isAvailable }
            if (activeModelGifts.isNotEmpty()) {
                holder.tvModelGifts.visibility = View.VISIBLE
                holder.tvModelGifts.text = "Obsequio del modelo: ${activeModelGifts.joinToString(", ") { it.name }}"
            } else {
                holder.tvModelGifts.visibility = View.GONE
            }

            holder.btnAddRef.visibility = if (model.isActive) View.VISIBLE else View.GONE
            holder.btnAddRef.setOnClickListener { onAddReference(model) }
            holder.btnEditModel.setOnClickListener { onEditModel(summary) }
            holder.btnToggleActive.setOnClickListener { onToggleModelActive(model) }
            if (!model.isActive) {
                holder.btnDeleteModel.visibility = View.VISIBLE
                holder.btnDeleteModel.setOnClickListener { onDeleteModel(summary) }
            } else {
                holder.btnDeleteModel.visibility = View.GONE
            }

            holder.containerRefs.removeAllViews()
            val refsToShow = if (onlyLowStockRefs) {
                summary.references.filter { it.reference.isActive && it.reference.stockQuantity <= lowStockThreshold }
            } else {
                summary.references
            }

            if (refsToShow.isEmpty()) {
                holder.tvNoRefs.visibility = View.VISIBLE
            } else {
                holder.tvNoRefs.visibility = View.GONE
                val inflater = LayoutInflater.from(ctx)
                for (refDetail in refsToShow) {
                    val row = inflater.inflate(R.layout.item_inventory_reference, holder.containerRefs, false)
                    val ref = refDetail.reference

                    val tvSpecs = row.findViewById<TextView>(R.id.tvRefSpecs)
                    val tvStock = row.findViewById<TextView>(R.id.tvRefStockBadge)
                    val tvCodes = row.findViewById<TextView>(R.id.tvRefCodes)
                    val tvGift = row.findViewById<TextView>(R.id.tvRefGift)

                    tvSpecs.text = if (ref.isActive) {
                        refDetail.fullReferenceLabel
                    } else {
                        "${refDetail.fullReferenceLabel} (Inactiva)"
                    }

                    tvStock.text = "${ref.stockQuantity} und."
                    when {
                        ref.stockQuantity <= 0 -> {
                            tvStock.setTextColor(ctx.getColor(R.color.status_cancelled_fg))
                            tvStock.setBackgroundColor(ctx.getColor(R.color.status_cancelled_bg))
                        }
                        ref.stockQuantity <= lowStockThreshold -> {
                            tvStock.setTextColor(ctx.getColor(R.color.status_pending_fg))
                            tvStock.setBackgroundColor(ctx.getColor(R.color.status_pending_bg))
                        }
                        else -> {
                            tvStock.setTextColor(ctx.getColor(R.color.status_confirmed_fg))
                            tvStock.setBackgroundColor(ctx.getColor(R.color.status_confirmed_bg))
                        }
                    }

                    val camStr = if (!ref.mainCameraMp.isNullOrBlank()) " · Cám: ${ref.mainCameraMp}" else ""
                    val priceStr = if (ref.priceCop != null) " · ${Formatters.formatCop(ref.priceCop)}" else ""
                    tvCodes.text = "PLU: ${ref.plu} · EAN-8: ${Ean8Generator.formatSpaced(ref.ean8)}$camStr$priceStr"

                    val gifts = refDetail.activeGifts
                    if (gifts.isNotEmpty()) {
                        tvGift.visibility = View.VISIBLE
                        tvGift.text = "Obsequio: ${gifts.joinToString(", ") { it.name }}"
                    } else {
                        tvGift.visibility = View.GONE
                    }

                    row.findViewById<View>(R.id.btnRefStockIn).setOnClickListener { onStockIn(refDetail) }
                    row.findViewById<View>(R.id.btnRefStockAdjust).setOnClickListener { onStockAdjust(refDetail) }
                    row.findViewById<View>(R.id.btnRefBarcode).setOnClickListener { onPreviewBarcode(refDetail) }
                    row.findViewById<View>(R.id.btnRefEdit).setOnClickListener { onEditReference(model, refDetail) }

                    holder.containerRefs.addView(row)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private class GiftsAdapter(
        private val gifts: List<Gift>,
        private val onToggleAvailable: (Gift, Boolean) -> Unit,
        private val onEdit: (Gift) -> Unit
    ) : RecyclerView.Adapter<GiftsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvGiftName)
            val tvDesc: TextView = v.findViewById(R.id.tvGiftDesc)
            val tvState: TextView = v.findViewById(R.id.tvGiftState)
            val switchAvailable: MaterialSwitch = v.findViewById(R.id.switchGiftAvailable)
            val btnEdit: ImageButton = v.findViewById(R.id.btnEditGift)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_gift, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val gift = gifts[position]
            val ctx = holder.itemView.context
            holder.tvName.text = gift.name
            if (gift.description.isNotBlank()) {
                holder.tvDesc.visibility = View.VISIBLE
                holder.tvDesc.text = gift.description
            } else {
                holder.tvDesc.visibility = View.GONE
            }
            holder.tvState.text = if (gift.isAvailable) "Disponible" else "No disponible"
            holder.tvState.setTextColor(
                ctx.getColor(if (gift.isAvailable) R.color.status_confirmed_fg else R.color.text_muted)
            )
            holder.switchAvailable.setOnCheckedChangeListener(null)
            holder.switchAvailable.isChecked = gift.isAvailable
            holder.switchAvailable.setOnCheckedChangeListener { _, checked ->
                onToggleAvailable(gift, checked)
            }
            holder.btnEdit.setOnClickListener { onEdit(gift) }
        }

        override fun getItemCount(): Int = gifts.size
    }

    private class MovementsAdapter(
        private val items: List<InventoryMovement>
    ) : RecyclerView.Adapter<MovementsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvType: TextView = v.findViewById(R.id.tvMovType)
            val tvDelta: TextView = v.findViewById(R.id.tvMovDelta)
            val tvRef: TextView = v.findViewById(R.id.tvMovRef)
            val tvNote: TextView = v.findViewById(R.id.tvMovNote)
            val tvFooter: TextView = v.findViewById(R.id.tvMovFooter)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_movement, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val mv = items[position]
            val ctx = holder.itemView.context

            holder.tvType.text = mv.type.displayName
            val deltaPrefix = if (mv.quantityDelta > 0) "+" else ""
            holder.tvDelta.text = "$deltaPrefix${mv.quantityDelta}"

            if (mv.quantityDelta >= 0) {
                holder.tvDelta.setTextColor(ctx.getColor(R.color.status_confirmed_fg))
                holder.tvDelta.setBackgroundColor(ctx.getColor(R.color.status_confirmed_bg))
            } else {
                holder.tvDelta.setTextColor(ctx.getColor(R.color.status_cancelled_fg))
                holder.tvDelta.setBackgroundColor(ctx.getColor(R.color.status_cancelled_bg))
            }

            holder.tvRef.text = "vivo ${mv.modelName} · ${mv.referenceLabel} (PLU ${mv.plu})"

            val noteParts = mutableListOf<String>()
            if (!mv.giftNote.isNullOrBlank()) noteParts.add(mv.giftNote)
            if (!mv.note.isNullOrBlank()) noteParts.add(mv.note)
            if (noteParts.isNotEmpty()) {
                holder.tvNote.visibility = View.VISIBLE
                holder.tvNote.text = noteParts.joinToString(" · ")
            } else {
                holder.tvNote.visibility = View.GONE
            }

            holder.tvFooter.text = "Stock resultante: ${mv.stockAfter} · ${Formatters.formatDateTime(mv.createdAt)}"
        }

        override fun getItemCount(): Int = items.size
    }
}
