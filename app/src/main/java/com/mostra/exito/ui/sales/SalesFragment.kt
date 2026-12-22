package com.mostra.exito.ui.sales

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mostra.exito.MostraApp
import com.mostra.exito.R
import com.mostra.exito.data.MostraRepository
import com.mostra.exito.databinding.FragmentSalesBinding
import com.mostra.exito.domain.*
import com.mostra.exito.ui.barcode.BarcodeOverlayDialog
import java.util.Calendar

class SalesFragment : Fragment() {

    enum class Section { NEW_SALE, PENDING, HISTORY }
    private enum class VivoStep { MODELS, CONFIGS, COLORS }

    private var _binding: FragmentSalesBinding? = null
    private val binding get() = _binding!!
    private lateinit var repository: MostraRepository

    private var currentSection = Section.NEW_SALE
    private var isVivoMode = true
    private var vivoStep = VivoStep.MODELS
    private var selectedModelId: Long? = null
    private var selectedModelName: String = ""
    private var selectedStorageKey: String? = null
    private var selectedConfigLabel: String = ""
    private val expandedConfigKeys = mutableSetOf<String>()

    // History filters
    private var historyPeriodIndex = 0 // 0=Hoy, 1=7 días, 2=Este mes, 3=Todo
    private var historyBrandId: String? = null
    private var historyStatus: SaleStatus? = null
    private var historyQuery: String = ""
    private var brandFilterOptions: List<Brand> = emptyList()

    private val repoListener: () -> Unit = {
        activity?.runOnUiThread {
            if (_binding != null) refreshCurrentView()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSalesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = (requireActivity().application as MostraApp).repository

        setupTopTabs()
        setupNewSaleMode()
        setupHistoryFilters()

        binding.rvPending.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCompetitors.layoutManager = GridLayoutManager(requireContext(), 2)

        binding.btnWireframeBack.setOnClickListener { handleBackNavigation() }
        binding.btnCleanHistory.setOnClickListener { showCleanHistoryDialog() }

        updateSectionVisibility()
        refreshCurrentView()
    }

    override fun onStart() {
        super.onStart()
        repository.addChangeListener(repoListener)
        refreshCurrentView()
    }

    override fun onStop() {
        super.onStop()
        repository.removeChangeListener(repoListener)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) refreshCurrentView()
    }

    fun openSection(section: Section) {
        currentSection = section
        if (_binding == null) return
        val btnId = when (section) {
            Section.NEW_SALE -> R.id.btnTabNewSale
            Section.PENDING -> R.id.btnTabPending
            Section.HISTORY -> R.id.btnTabHistory
        }
        binding.toggleSalesSection.check(btnId)
        updateSectionVisibility()
        refreshCurrentView()
    }

    fun handleBackNavigation(): Boolean {
        if (currentSection != Section.NEW_SALE || !isVivoMode) return false
        return when (vivoStep) {
            VivoStep.COLORS -> {
                vivoStep = VivoStep.CONFIGS
                selectedStorageKey = null
                renderVivoFlow()
                true
            }
            VivoStep.CONFIGS -> {
                vivoStep = VivoStep.MODELS
                selectedModelId = null
                expandedConfigKeys.clear()
                renderVivoFlow()
                true
            }
            VivoStep.MODELS -> false
        }
    }

    private fun setupTopTabs() {
        binding.toggleSalesSection.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            currentSection = when (checkedId) {
                R.id.btnTabPending -> Section.PENDING
                R.id.btnTabHistory -> Section.HISTORY
                else -> Section.NEW_SALE
            }
            updateSectionVisibility()
            refreshCurrentView()
        }
    }

    private fun setupNewSaleMode() {
        binding.chipGroupSaleMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val checked = checkedIds.firstOrNull() ?: R.id.chipModeVivo
            isVivoMode = (checked == R.id.chipModeVivo)
            binding.containerVivoFlow.visibility = if (isVivoMode) View.VISIBLE else View.GONE
            binding.containerCompetitors.visibility = if (isVivoMode) View.GONE else View.VISIBLE
            if (isVivoMode) renderVivoFlow() else renderCompetitors()
        }
    }

    private fun setupHistoryFilters() {
        val periods = listOf("Hoy", "Últimos 7 días", "Este mes", "Todo")
        binding.spinnerHistoryPeriod.adapter =
            ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, periods)
        binding.spinnerHistoryPeriod.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                historyPeriodIndex = position
                renderHistory()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        brandFilterOptions = repository.getAllBrands()
        val brandNames = listOf("Todas las marcas") + brandFilterOptions.map { it.displayName }
        binding.spinnerHistoryBrand.adapter =
            ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, brandNames)
        binding.spinnerHistoryBrand.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                historyBrandId = if (position == 0) null else brandFilterOptions[position - 1].id
                renderHistory()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val statuses = listOf("Todos", "Confirmadas", "Pendientes", "Canceladas")
        binding.spinnerHistoryStatus.adapter =
            ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, statuses)
        binding.spinnerHistoryStatus.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                historyStatus = when (position) {
                    1 -> SaleStatus.CONFIRMED
                    2 -> SaleStatus.PENDING
                    3 -> SaleStatus.CANCELLED
                    else -> null
                }
                renderHistory()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.etHistorySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                historyQuery = s?.toString().orEmpty()
                renderHistory()
            }
        })
    }

    private fun updateSectionVisibility() {
        binding.sectionNewSale.visibility = if (currentSection == Section.NEW_SALE) View.VISIBLE else View.GONE
        binding.sectionPending.visibility = if (currentSection == Section.PENDING) View.VISIBLE else View.GONE
        binding.sectionHistory.visibility = if (currentSection == Section.HISTORY) View.VISIBLE else View.GONE
    }

    private fun refreshCurrentView() {
        val pendingCount = repository.getPendingSales().size
        binding.btnTabPending.text = if (pendingCount > 0) "Pendientes ($pendingCount)" else "Pendientes"

        when (currentSection) {
            Section.NEW_SALE -> {
                binding.containerVivoFlow.visibility = if (isVivoMode) View.VISIBLE else View.GONE
                binding.containerCompetitors.visibility = if (isVivoMode) View.GONE else View.VISIBLE
                if (isVivoMode) renderVivoFlow() else renderCompetitors()
            }
            Section.PENDING -> renderPending()
            Section.HISTORY -> renderHistory()
        }
    }

    // =========================================================================
    // VIVO 4-STEP WIREFRAME FLOW
    // =========================================================================

    private fun renderVivoFlow() {
        when (vivoStep) {
            VivoStep.MODELS -> {
                binding.wireframeHeader.visibility = View.GONE
                val activeModels = repository.getAllModelSummaries().filter { it.model.isActive }
                if (activeModels.isEmpty()) {
                    binding.rvVivoFlow.visibility = View.GONE
                    binding.tvVivoEmpty.visibility = View.VISIBLE
                    binding.tvVivoEmpty.text = "No hay modelos activos de vivo.\nAgrega uno desde la pestaña Inventario."
                } else {
                    binding.tvVivoEmpty.visibility = View.GONE
                    binding.rvVivoFlow.visibility = View.VISIBLE
                    binding.rvVivoFlow.layoutManager = GridLayoutManager(requireContext(), 2)
                    binding.rvVivoFlow.adapter = WireframeModelsAdapter(activeModels) { modelSummary ->
                        selectedModelId = modelSummary.model.id
                        selectedModelName = modelSummary.model.name
                        expandedConfigKeys.clear()
                        vivoStep = VivoStep.CONFIGS
                        renderVivoFlow()
                    }
                }
            }

            VivoStep.CONFIGS -> {
                val modelId = selectedModelId
                if (modelId == null) {
                    vivoStep = VivoStep.MODELS
                    renderVivoFlow()
                    return
                }
                binding.wireframeHeader.visibility = View.VISIBLE
                binding.tvWireframeTitle.text = selectedModelName
                binding.tvWireframeSubtitle.visibility = View.GONE

                val groups = repository.getStorageRamGroupsForModel(modelId)
                if (groups.isEmpty()) {
                    binding.rvVivoFlow.visibility = View.GONE
                    binding.tvVivoEmpty.visibility = View.VISIBLE
                    binding.tvVivoEmpty.text = "Este modelo aún no tiene referencias activas.\nAgrega referencias con PLU en Inventario."
                } else {
                    binding.tvVivoEmpty.visibility = View.GONE
                    binding.rvVivoFlow.visibility = View.VISIBLE
                    binding.rvVivoFlow.layoutManager = LinearLayoutManager(requireContext())
                    binding.rvVivoFlow.adapter = WireframeConfigsAdapter(
                        groups = groups,
                        expandedKeys = expandedConfigKeys,
                        onToggleInfo = { key ->
                            if (expandedConfigKeys.contains(key)) {
                                expandedConfigKeys.remove(key)
                            } else {
                                expandedConfigKeys.add(key)
                            }
                            binding.rvVivoFlow.adapter?.notifyDataSetChanged()
                        },
                        onSelectConfig = { group ->
                            selectedStorageKey = "${group.storageGb.uppercase()}|${group.ramGb.uppercase()}"
                            selectedConfigLabel = "${group.storageGb} · ${group.ramGb} RAM"
                            vivoStep = VivoStep.COLORS
                            renderVivoFlow()
                        }
                    )
                }
            }

            VivoStep.COLORS -> {
                val modelId = selectedModelId
                val key = selectedStorageKey
                if (modelId == null || key == null) {
                    vivoStep = VivoStep.MODELS
                    renderVivoFlow()
                    return
                }
                binding.wireframeHeader.visibility = View.VISIBLE
                binding.tvWireframeTitle.text = selectedModelName
                binding.tvWireframeSubtitle.visibility = View.VISIBLE
                binding.tvWireframeSubtitle.text = selectedConfigLabel

                val group = repository.getStorageRamGroupsForModel(modelId)
                    .firstOrNull { "${it.storageGb.uppercase()}|${it.ramGb.uppercase()}" == key }

                if (group == null || group.references.isEmpty()) {
                    vivoStep = VivoStep.CONFIGS
                    renderVivoFlow()
                    return
                }

                binding.tvVivoEmpty.visibility = View.GONE
                binding.rvVivoFlow.visibility = View.VISIBLE
                binding.rvVivoFlow.layoutManager = LinearLayoutManager(requireContext())
                binding.rvVivoFlow.adapter = WireframeColorsAdapter(group.references) { refDetail ->
                    onSelectVivoColorToSell(refDetail)
                }
            }
        }
    }

    private fun onSelectVivoColorToSell(refDetail: ReferenceDetail) {
        val op = repository.createPendingVivoSale(refDetail.reference.id)
        val caption = "vivo ${refDetail.modelName} · ${refDetail.fullReferenceLabel}"
        val dialog = BarcodeOverlayDialog.newInstance(
            ean8 = op.ean8.orEmpty(),
            plu = op.plu.orEmpty(),
            caption = caption,
            gifts = op.giftsDelivered.orEmpty(),
            saleId = op.id,
            previewOnly = false
        )
        dialog.show(childFragmentManager, "barcode_sale_${op.id}")
    }

    // =========================================================================
    // COMPETITOR 1-TAP BRAND COUNTERS
    // =========================================================================

    private fun renderCompetitors() {
        val summary = repository.getDashboardSummary()
        val competitorItems = summary.brandCountsToday.filter { !it.brand.isPrimary }
        binding.rvCompetitors.adapter = CompetitorBrandsAdapter(
            items = competitorItems,
            onAddOne = { brand, view ->
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                repository.registerQuickCompetitorSale(brand.id)
                Toast.makeText(requireContext(), "+1 ${brand.displayName}", Toast.LENGTH_SHORT).show()
            },
            onUndoOne = { brand ->
                val undone = repository.undoLatestCompetitorSaleToday(brand.id)
                val msg = if (undone) {
                    "Última venta de ${brand.displayName} de hoy cancelada"
                } else {
                    "No hay ventas confirmadas de ${brand.displayName} hoy"
                }
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    // =========================================================================
    // PENDING OPERATIONS
    // =========================================================================

    private fun renderPending() {
        val pending = repository.getPendingSales()
        if (pending.isEmpty()) {
            binding.rvPending.visibility = View.GONE
            binding.tvPendingEmpty.visibility = View.VISIBLE
            binding.tvPendingHint.visibility = View.GONE
        } else {
            binding.tvPendingEmpty.visibility = View.GONE
            binding.rvPending.visibility = View.VISIBLE
            binding.tvPendingHint.visibility = View.VISIBLE
            binding.rvPending.adapter = SalesOperationsAdapter(
                items = pending,
                showPendingActions = true,
                onConfirm = { op -> handleConfirmSale(op) },
                onCancel = { op -> handleCancelSale(op) },
                onShowBarcode = { op -> openBarcodeForSale(op) },
                onRollback = { op -> handleRollbackConfirmedSale(op) },
                onDeleteCancelled = { op -> handleDeleteCancelledSale(op) },
                onClickDetail = { op -> showSaleDetailDialog(op) }
            )
        }
    }

    private fun handleConfirmSale(op: SaleOperation) {
        if (op.brandId == "vivo" && op.referenceId != null) {
            val detail = repository.getReferenceDetailById(op.referenceId)
            val currentStock = detail?.reference?.stockQuantity ?: 0
            if (currentStock <= 0) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Sin stock disponible")
                    .setMessage("La referencia ${op.modelName.orEmpty()} (${op.referenceLabel.orEmpty()}) figura con 0 unidades en inventario. ¿Deseas confirmar la venta de todas formas?")
                    .setPositiveButton("Confirmar igual") { _, _ -> executeConfirmSale(op.id) }
                    .setNegativeButton("Cancelar", null)
                    .show()
                return
            }
        }
        executeConfirmSale(op.id)
    }

    private fun executeConfirmSale(saleId: Long) {
        val result = repository.confirmPendingSale(saleId)
        if (result.confirmed) {
            val msg = if (result.remainingStock != null) {
                "Venta confirmada · Stock restante: ${result.remainingStock}"
            } else {
                "Venta confirmada"
            }
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleCancelSale(op: SaleOperation) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Cancelar operación #${op.id}")
            .setMessage("La operación pasará a estado Cancelada y no descontará inventario.")
            .setPositiveButton("Sí, cancelar") { _, _ ->
                if (repository.cancelPendingSale(op.id)) {
                    Toast.makeText(requireContext(), "Operación cancelada", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Volver", null)
            .show()
    }

    // =========================================================================
    // SALES HISTORY
    // =========================================================================

    private fun renderHistory() {
        val now = System.currentTimeMillis()
        val (startMillis, endMillis) = when (historyPeriodIndex) {
            0 -> Formatters.startOfDay(now) to Formatters.endOfDay(now)
            1 -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = now
                    add(Calendar.DAY_OF_YEAR, -6)
                }
                Formatters.startOfDay(cal.timeInMillis) to Formatters.endOfDay(now)
            }
            2 -> {
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                Formatters.monthRange(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
            }
            else -> null to null
        }

        val items = repository.getSalesHistory(
            brandId = historyBrandId,
            status = historyStatus,
            startMillis = startMillis,
            endMillis = endMillis,
            query = historyQuery
        )

        if (items.isEmpty()) {
            binding.rvHistory.visibility = View.GONE
            binding.tvHistoryEmpty.visibility = View.VISIBLE
        } else {
            binding.tvHistoryEmpty.visibility = View.GONE
            binding.rvHistory.visibility = View.VISIBLE
            binding.rvHistory.adapter = SalesOperationsAdapter(
                items = items,
                showPendingActions = true,
                onConfirm = { op -> handleConfirmSale(op) },
                onCancel = { op -> handleCancelSale(op) },
                onShowBarcode = { op -> openBarcodeForSale(op) },
                onRollback = { op -> handleRollbackConfirmedSale(op) },
                onDeleteCancelled = { op -> handleDeleteCancelledSale(op) },
                onClickDetail = { op -> showSaleDetailDialog(op) }
            )
        }
    }

    private fun handleRollbackConfirmedSale(op: SaleOperation) {
        if (op.brandId == "vivo") {
            val detailText = buildString {
                append("¿Deseas revertir la venta confirmada #${op.id}")
                if (!op.modelName.isNullOrBlank()) append(" (vivo ${op.modelName}")
                if (!op.referenceLabel.isNullOrBlank()) append(" · ${op.referenceLabel}")
                if (!op.modelName.isNullOrBlank()) append(")")
                append("?\n\nSe devolverá +${op.quantity} unidad al inventario de vivo automáticamente.")
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Revertir venta confirmada")
                .setMessage(detailText)
                .setPositiveButton("Revertir y quitar") { _, _ ->
                    if (repository.rollbackConfirmedSale(op.id, returnToPending = false)) {
                        Toast.makeText(
                            requireContext(),
                            "Venta revertida · +${op.quantity} und. devuelta al inventario",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNeutralButton("Volver a Pendiente") { _, _ ->
                    if (repository.rollbackConfirmedSale(op.id, returnToPending = true)) {
                        Toast.makeText(
                            requireContext(),
                            "Devuelta a Pendientes · +${op.quantity} und. restaurada",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        } else {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Quitar venta confirmada")
                .setMessage("¿Quitar esta venta confirmada de ${op.brandName} (#${op.id})?")
                .setPositiveButton("Quitar") { _, _ ->
                    if (repository.rollbackConfirmedSale(op.id, returnToPending = false)) {
                        Toast.makeText(requireContext(), "Venta de ${op.brandName} eliminada", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun handleDeleteCancelledSale(op: SaleOperation) {
        if (repository.deleteCancelledSale(op.id)) {
            Toast.makeText(requireContext(), "Operación cancelada eliminada", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showCleanHistoryDialog() {
        val options = arrayOf(
            "Limpiar solo canceladas",
            "Revertir confirmadas de vivo de hoy (devuelve stock)",
            "Limpiar confirmadas y canceladas de hoy (devuelve stock vivo)"
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Limpiar historial")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val removed = repository.clearAllCancelledSales()
                        Toast.makeText(
                            requireContext(),
                            if (removed > 0) "$removed cancelada(s) eliminada(s)" else "No hay canceladas para limpiar",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    1 -> {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Revertir confirmadas de vivo de hoy")
                            .setMessage("Se devolverá al inventario cada unidad de vivo confirmada hoy y se limpiarán esas confirmaciones.")
                            .setPositiveButton("Sí, revertir") { _, _ ->
                                val count = repository.rollbackTodayConfirmedVivoSales()
                                Toast.makeText(
                                    requireContext(),
                                    if (count > 0) "$count venta(s) de vivo revertida(s) con stock devuelto" else "No hay ventas de vivo confirmadas hoy",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                    2 -> {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Limpiar confirmadas y canceladas de hoy")
                            .setMessage("Se limpiarán las ventas confirmadas y canceladas de hoy y se devolverá el stock de vivo.")
                            .setPositiveButton("Sí, limpiar") { _, _ ->
                                val count = repository.clearTodayConfirmedAndCancelled()
                                Toast.makeText(
                                    requireContext(),
                                    if (count > 0) "Historial de hoy limpiado ($count registros)" else "No hay registros confirmados o cancelados hoy",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun openBarcodeForSale(op: SaleOperation) {
        val ean8 = op.ean8 ?: return
        val caption = buildString {
            append(op.brandName)
            if (!op.modelName.isNullOrBlank()) append(" ").append(op.modelName)
            if (!op.referenceLabel.isNullOrBlank()) append(" · ").append(op.referenceLabel)
        }
        BarcodeOverlayDialog.newInstance(
            ean8 = ean8,
            plu = op.plu.orEmpty(),
            caption = caption,
            gifts = op.giftsDelivered.orEmpty(),
            saleId = op.id,
            previewOnly = op.status != SaleStatus.PENDING
        ).show(childFragmentManager, "barcode_view_${op.id}")
    }

    private fun showSaleDetailDialog(op: SaleOperation) {
        val sb = StringBuilder()
        sb.append("ID operación: #").append(op.id).append('\n')
        sb.append("Estado: ").append(op.status.displayName).append('\n')
        sb.append("Marca: ").append(op.brandName).append('\n')
        if (!op.modelName.isNullOrBlank()) sb.append("Modelo: ").append(op.modelName).append('\n')
        if (!op.referenceLabel.isNullOrBlank()) sb.append("Referencia: ").append(op.referenceLabel).append('\n')
        sb.append("Cantidad: ").append(op.quantity).append(" und.\n")
        if (op.priceCop != null) sb.append("Precio: ").append(Formatters.formatCop(op.priceCop)).append('\n')
        if (!op.plu.isNullOrBlank()) sb.append("PLU: ").append(op.plu).append('\n')
        if (!op.ean8.isNullOrBlank()) sb.append("EAN-8: ").append(Ean8Generator.formatSpaced(op.ean8)).append('\n')
        if (!op.giftsDelivered.isNullOrBlank()) sb.append("Obsequios: ").append(op.giftsDelivered).append('\n')
        sb.append("Creada: ").append(Formatters.formatDateTime(op.createdAt))
        if (op.confirmedAt != null) sb.append("\nConfirmada: ").append(Formatters.formatDateTime(op.confirmedAt))
        if (op.cancelledAt != null) sb.append("\nCancelada: ").append(Formatters.formatDateTime(op.cancelledAt))

        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Detalle de operación #${op.id}")
            .setMessage(sb.toString())
            .setPositiveButton("Cerrar", null)

        if (!op.ean8.isNullOrBlank()) {
            builder.setNeutralButton("Ver código EAN-8") { _, _ -> openBarcodeForSale(op) }
        }
        builder.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // =========================================================================
    // ADAPTERS
    // =========================================================================

    private class WireframeModelsAdapter(
        private val models: List<ModelSummary>,
        private val onClick: (ModelSummary) -> Unit
    ) : RecyclerView.Adapter<WireframeModelsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: View = v.findViewById(R.id.tileModelRoot)
            val tvName: TextView = v.findViewById(R.id.tvModelTileName)
            val tvStock: TextView = v.findViewById(R.id.tvModelTileStock)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_wireframe_model, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = models[position]
            holder.tvName.text = item.model.name
            holder.tvStock.text = "${item.totalStock} und."
            holder.root.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = models.size
    }

    private class WireframeConfigsAdapter(
        private val groups: List<StorageRamGroup>,
        private val expandedKeys: Set<String>,
        private val onToggleInfo: (String) -> Unit,
        private val onSelectConfig: (StorageRamGroup) -> Unit
    ) : RecyclerView.Adapter<WireframeConfigsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val rowHeader: View = v.findViewById(R.id.rowConfigHeader)
            val tvTitle: TextView = v.findViewById(R.id.tvConfigTitle)
            val ivGift: ImageView = v.findViewById(R.id.ivConfigGift)
            val btnInfo: ImageButton = v.findViewById(R.id.btnConfigInfo)
            val panelInfo: View = v.findViewById(R.id.panelConfigInfo)
            val badgeGift: View = v.findViewById(R.id.badgeConfigGift)
            val tvGiftName: TextView = v.findViewById(R.id.tvConfigGiftName)
            val tvUnits: TextView = v.findViewById(R.id.tvConfigUnits)
            val tvCamera: TextView = v.findViewById(R.id.tvConfigCamera)
            val tvPrice: TextView = v.findViewById(R.id.tvConfigPrice)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_wireframe_config, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val group = groups[position]
            val key = "${group.storageGb.uppercase()}|${group.ramGb.uppercase()}"
            holder.tvTitle.text = group.title

            val gifts = group.availableGifts
            holder.ivGift.visibility = if (gifts.isNotEmpty()) View.VISIBLE else View.GONE

            val isExpanded = expandedKeys.contains(key)
            holder.panelInfo.visibility = if (isExpanded) View.VISIBLE else View.GONE

            if (gifts.isNotEmpty()) {
                holder.badgeGift.visibility = View.VISIBLE
                holder.tvGiftName.text = gifts.joinToString(" + ") { it.name }
            } else {
                holder.badgeGift.visibility = View.GONE
            }

            holder.tvUnits.text = "• Unidades existentes: ${group.totalStock}"
            val cameraLabel = group.mainCameraLabel
            if (!cameraLabel.isNullOrBlank()) {
                holder.tvCamera.visibility = View.VISIBLE
                holder.tvCamera.text = "• Cámara principal: $cameraLabel"
            } else {
                holder.tvCamera.visibility = View.GONE
            }
            holder.tvPrice.text = "• Precio: ${Formatters.formatPriceRange(group.minPriceCop, group.maxPriceCop)}"

            holder.rowHeader.setOnClickListener { onSelectConfig(group) }
            holder.btnInfo.setOnClickListener { onToggleInfo(key) }
        }

        override fun getItemCount(): Int = groups.size
    }

    private class WireframeColorsAdapter(
        private val refs: List<ReferenceDetail>,
        private val onSelectColor: (ReferenceDetail) -> Unit
    ) : RecyclerView.Adapter<WireframeColorsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: View = v.findViewById(R.id.rowColorRoot)
            val tvColor: TextView = v.findViewById(R.id.tvColorName)
            val tvPlu: TextView = v.findViewById(R.id.tvColorPlu)
            val tvStock: TextView = v.findViewById(R.id.tvColorStock)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_wireframe_color, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = refs[position]
            val ctx = holder.itemView.context
            holder.tvColor.text = item.reference.color
            holder.tvPlu.text = "PLU ${item.reference.plu}"
            val qty = item.reference.stockQuantity
            holder.tvStock.text = if (qty > 0) "$qty und." else "Sin stock"
            holder.tvStock.setTextColor(
                ctx.getColor(if (qty > 0) R.color.text_primary else R.color.status_cancelled_fg)
            )
            holder.root.setOnClickListener { onSelectColor(item) }
        }

        override fun getItemCount(): Int = refs.size
    }

    private class CompetitorBrandsAdapter(
        private val items: List<BrandCount>,
        private val onAddOne: (Brand, View) -> Unit,
        private val onUndoOne: (Brand) -> Unit
    ) : RecyclerView.Adapter<CompetitorBrandsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val card: View = v.findViewById(R.id.cardCompetitorBrand)
            val tvName: TextView = v.findViewById(R.id.tvCompetitorName)
            val tvCount: TextView = v.findViewById(R.id.tvCompetitorCount)
            val btnMinus: View = v.findViewById(R.id.btnCompetitorMinus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_competitor_brand, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.tvName.text = item.brand.displayName
            holder.tvCount.text = item.confirmedUnits.toString()
            holder.card.setOnClickListener { onAddOne(item.brand, it) }
            holder.btnMinus.setOnClickListener { onUndoOne(item.brand) }
        }

        override fun getItemCount(): Int = items.size
    }

    private class SalesOperationsAdapter(
        private val items: List<SaleOperation>,
        private val showPendingActions: Boolean,
        private val onConfirm: (SaleOperation) -> Unit,
        private val onCancel: (SaleOperation) -> Unit,
        private val onShowBarcode: (SaleOperation) -> Unit,
        private val onRollback: (SaleOperation) -> Unit,
        private val onDeleteCancelled: (SaleOperation) -> Unit,
        private val onClickDetail: (SaleOperation) -> Unit
    ) : RecyclerView.Adapter<SalesOperationsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvTitle: TextView = v.findViewById(R.id.tvSaleTitle)
            val tvStatus: TextView = v.findViewById(R.id.tvSaleStatus)
            val tvRef: TextView = v.findViewById(R.id.tvSaleRef)
            val tvMeta: TextView = v.findViewById(R.id.tvSaleMeta)
            val tvGift: TextView = v.findViewById(R.id.tvSaleGift)
            val rowActions: View = v.findViewById(R.id.rowPendingActions)
            val btnConfirm: MaterialButton = v.findViewById(R.id.btnConfirmSale)
            val btnCancel: MaterialButton = v.findViewById(R.id.btnCancelSale)
            val btnBarcode: MaterialButton = v.findViewById(R.id.btnShowBarcode)
            val rowHistoryActions: View = v.findViewById(R.id.rowHistoryActions)
            val btnRollback: MaterialButton = v.findViewById(R.id.btnRollbackSale)
            val btnDeleteCancelled: MaterialButton = v.findViewById(R.id.btnDeleteCancelled)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_sale_operation, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val op = items[position]
            val ctx = holder.itemView.context

            holder.tvTitle.text = if (!op.modelName.isNullOrBlank()) {
                "${op.brandName} ${op.modelName}"
            } else {
                op.brandName
            }

            holder.tvStatus.text = op.status.displayName
            when (op.status) {
                SaleStatus.CONFIRMED -> {
                    holder.tvStatus.setTextColor(ctx.getColor(R.color.status_confirmed_fg))
                    holder.tvStatus.setBackgroundColor(ctx.getColor(R.color.status_confirmed_bg))
                }
                SaleStatus.PENDING -> {
                    holder.tvStatus.setTextColor(ctx.getColor(R.color.status_pending_fg))
                    holder.tvStatus.setBackgroundColor(ctx.getColor(R.color.status_pending_bg))
                }
                SaleStatus.CANCELLED -> {
                    holder.tvStatus.setTextColor(ctx.getColor(R.color.status_cancelled_fg))
                    holder.tvStatus.setBackgroundColor(ctx.getColor(R.color.status_cancelled_bg))
                }
            }

            if (!op.referenceLabel.isNullOrBlank()) {
                holder.tvRef.visibility = View.VISIBLE
                holder.tvRef.text = op.referenceLabel
            } else {
                holder.tvRef.visibility = View.GONE
            }

            val metaParts = mutableListOf<String>()
            metaParts.add("#${op.id}")
            if (!op.ean8.isNullOrBlank()) metaParts.add("EAN-8: ${Ean8Generator.formatSpaced(op.ean8)}")
            metaParts.add("Cant: ${op.quantity}")
            metaParts.add(Formatters.formatDateTime(op.createdAt))
            holder.tvMeta.text = metaParts.joinToString(" · ")

            if (!op.giftsDelivered.isNullOrBlank()) {
                holder.tvGift.visibility = View.VISIBLE
                holder.tvGift.text = "Obsequio: ${op.giftsDelivered}"
            } else {
                holder.tvGift.visibility = View.GONE
            }

            if (showPendingActions && op.status == SaleStatus.PENDING) {
                holder.rowActions.visibility = View.VISIBLE
                holder.rowHistoryActions.visibility = View.GONE
                holder.btnConfirm.setOnClickListener { onConfirm(op) }
                holder.btnCancel.setOnClickListener { onCancel(op) }
                if (!op.ean8.isNullOrBlank()) {
                    holder.btnBarcode.visibility = View.VISIBLE
                    holder.btnBarcode.setOnClickListener { onShowBarcode(op) }
                } else {
                    holder.btnBarcode.visibility = View.GONE
                }
            } else if (op.status == SaleStatus.CONFIRMED) {
                holder.rowActions.visibility = View.GONE
                holder.rowHistoryActions.visibility = View.VISIBLE
                holder.btnRollback.visibility = View.VISIBLE
                holder.btnDeleteCancelled.visibility = View.GONE
                holder.btnRollback.text = if (op.brandId == "vivo") "Revertir y devolver stock" else "Quitar venta"
                holder.btnRollback.setOnClickListener { onRollback(op) }
            } else if (op.status == SaleStatus.CANCELLED) {
                holder.rowActions.visibility = View.GONE
                holder.rowHistoryActions.visibility = View.VISIBLE
                holder.btnRollback.visibility = View.GONE
                holder.btnDeleteCancelled.visibility = View.VISIBLE
                holder.btnDeleteCancelled.setOnClickListener { onDeleteCancelled(op) }
            } else {
                holder.rowActions.visibility = View.GONE
                holder.rowHistoryActions.visibility = View.GONE
            }

            holder.itemView.setOnClickListener { onClickDetail(op) }
        }

        override fun getItemCount(): Int = items.size
    }
}
