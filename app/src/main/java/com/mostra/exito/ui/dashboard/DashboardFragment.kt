package com.mostra.exito.ui.dashboard

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mostra.exito.MainActivity
import com.mostra.exito.MostraApp
import com.mostra.exito.R
import com.mostra.exito.data.MostraRepository
import com.mostra.exito.databinding.FragmentDashboardBinding
import com.mostra.exito.domain.Formatters

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!
    private lateinit var repository: MostraRepository

    private val repoListener: () -> Unit = {
        activity?.runOnUiThread {
            if (_binding != null) renderDashboard()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = (requireActivity().application as MostraApp).repository

        val main = requireActivity() as MainActivity
        binding.btnQuickNewSale.setOnClickListener { main.navigateToNewSale() }
        binding.btnQuickPending.setOnClickListener { main.navigateToPendingSales() }
        binding.cardPending.setOnClickListener { main.navigateToPendingSales() }
        binding.btnQuickHistory.setOnClickListener { main.navigateToSalesHistory() }
        binding.btnQuickReports.setOnClickListener { main.navigateToReports() }
        binding.cardInventorySummary.setOnClickListener {
            val summary = repository.getDashboardSummary()
            main.navigateToInventory(lowStockOnly = summary.lowStockReferencesCount > 0)
        }
        binding.btnEditStore.setOnClickListener { showEditStoreDialog() }

        renderDashboard()
    }

    override fun onStart() {
        super.onStart()
        repository.addChangeListener(repoListener)
        renderDashboard()
    }

    override fun onStop() {
        super.onStop()
        repository.removeChangeListener(repoListener)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) renderDashboard()
    }

    private fun renderDashboard() {
        val settings = repository.getSettings()
        val summary = repository.getDashboardSummary()

        binding.tvStoreName.text = settings.storeName
        binding.tvTodayDate.text = Formatters.formatFriendlyDate(System.currentTimeMillis())

        binding.tvConfirmedTodayTotal.text = summary.confirmedTodayTotal.toString()
        binding.tvConfirmedSplit.text = "vivo: ${summary.confirmedTodayVivo} · Otras: ${summary.confirmedTodayOthers}"

        binding.tvPendingCount.text = summary.pendingCount.toString()
        binding.tvConfirmedOpsCount.text = summary.confirmedCountToday.toString()
        binding.tvCancelledOpsCount.text = summary.cancelledCountToday.toString()

        binding.btnQuickPending.text = if (summary.pendingCount > 0) {
            "Pendientes (${summary.pendingCount})"
        } else {
            "Pendientes"
        }

        binding.tvInventoryUnitsSummary.text =
            "${summary.totalVivoUnitsAvailable} unidades en ${summary.activeVivoModelsCount} modelos activos"

        if (summary.lowStockReferencesCount > 0) {
            binding.tvLowStockAlert.visibility = View.VISIBLE
            binding.tvLowStockAlert.text =
                "${summary.lowStockReferencesCount} referencia(s) con pocas unidades (≤ ${settings.lowStockThreshold})"
        } else {
            binding.tvLowStockAlert.visibility = View.GONE
        }

        binding.containerBrandBreakdown.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        for (item in summary.brandCountsToday) {
            val row = inflater.inflate(R.layout.item_dashboard_brand, binding.containerBrandBreakdown, false)
            val tvName = row.findViewById<TextView>(R.id.tvBrandRowName)
            val tvUnits = row.findViewById<TextView>(R.id.tvBrandRowUnits)

            tvName.text = if (item.brand.isPrimary) "${item.brand.displayName} (Propia)" else item.brand.displayName
            tvUnits.text = item.confirmedUnits.toString()
            if (item.brand.isPrimary) {
                tvName.setTextColor(requireContext().getColor(R.color.color_primary_dark))
                tvUnits.setTextColor(requireContext().getColor(R.color.color_primary_dark))
            }
            binding.containerBrandBreakdown.addView(row)
        }
    }

    private fun showEditStoreDialog() {
        val current = repository.getSettings().storeName
        val input = EditText(requireContext()).apply {
            setText(current)
            hint = "Ej. Éxito San Pedro"
            setSelection(text.length)
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Nombre del establecimiento")
            .setView(container)
            .setPositiveButton("Guardar") { _, _ ->
                repository.updateStoreName(input.text.toString())
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
