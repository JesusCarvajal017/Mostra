package com.mostra.exito.ui.reports

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mostra.exito.MostraApp
import com.mostra.exito.R
import com.mostra.exito.data.MostraRepository
import com.mostra.exito.databinding.FragmentReportsBinding
import com.mostra.exito.domain.Formatters
import com.mostra.exito.domain.ReportPeriodType
import java.util.Calendar

class ReportsFragment : Fragment() {

    private var _binding: FragmentReportsBinding? = null
    private val binding get() = _binding!!
    private lateinit var repository: MostraRepository

    private var periodType = ReportPeriodType.DAY
    private var selectedDayMillis = System.currentTimeMillis()
    private var rangeStartMillis = System.currentTimeMillis()
    private var rangeEndMillis = System.currentTimeMillis()
    private var selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    private var selectedMonth: Int = Calendar.getInstance().get(Calendar.MONTH)

    private var latestMessage: String = ""

    private val repoListener: () -> Unit = {
        activity?.runOnUiThread {
            if (_binding != null) renderReport()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = (requireActivity().application as MostraApp).repository

        binding.toggleReportPeriod.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            periodType = when (checkedId) {
                R.id.btnPeriodRange -> ReportPeriodType.RANGE
                R.id.btnPeriodMonth -> ReportPeriodType.MONTH
                else -> ReportPeriodType.DAY
            }
            updatePeriodControlsVisibility()
            renderReport()
        }

        binding.btnPickDay.setOnClickListener {
            pickDate(selectedDayMillis) { picked ->
                selectedDayMillis = picked
                renderReport()
            }
        }

        binding.btnRangeStart.setOnClickListener {
            pickDate(rangeStartMillis) { picked ->
                rangeStartMillis = picked
                if (rangeStartMillis > rangeEndMillis) rangeEndMillis = rangeStartMillis
                renderReport()
            }
        }

        binding.btnRangeEnd.setOnClickListener {
            pickDate(rangeEndMillis) { picked ->
                rangeEndMillis = picked
                if (rangeEndMillis < rangeStartMillis) rangeStartMillis = rangeEndMillis
                renderReport()
            }
        }

        binding.btnPrevMonth.setOnClickListener {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, selectedYear)
                set(Calendar.MONTH, selectedMonth)
                add(Calendar.MONTH, -1)
            }
            selectedYear = cal.get(Calendar.YEAR)
            selectedMonth = cal.get(Calendar.MONTH)
            renderReport()
        }

        binding.btnNextMonth.setOnClickListener {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, selectedYear)
                set(Calendar.MONTH, selectedMonth)
                add(Calendar.MONTH, 1)
            }
            selectedYear = cal.get(Calendar.YEAR)
            selectedMonth = cal.get(Calendar.MONTH)
            renderReport()
        }

        binding.cbGroupRedmi.setOnCheckedChangeListener { _, isChecked ->
            if (repository.getSettings().groupRedmiInXiaomi != isChecked) {
                repository.updateGroupRedmiInXiaomi(isChecked)
            }
        }

        binding.btnChangeStoreName.setOnClickListener { showEditStoreDialog() }

        binding.btnCopyReport.setOnClickListener {
            val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Reporte comercial", latestMessage))
            Toast.makeText(requireContext(), "Mensaje copiado al portapapeles", Toast.LENGTH_SHORT).show()
        }

        binding.btnShareReport.setOnClickListener {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, latestMessage)
            }
            startActivity(Intent.createChooser(sendIntent, "Compartir reporte"))
        }

        updatePeriodControlsVisibility()
        renderReport()
    }

    override fun onStart() {
        super.onStart()
        repository.addChangeListener(repoListener)
        renderReport()
    }

    override fun onStop() {
        super.onStop()
        repository.removeChangeListener(repoListener)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) renderReport()
    }

    private fun updatePeriodControlsVisibility() {
        binding.controlsDay.visibility = if (periodType == ReportPeriodType.DAY) View.VISIBLE else View.GONE
        binding.controlsRange.visibility = if (periodType == ReportPeriodType.RANGE) View.VISIBLE else View.GONE
        binding.controlsMonth.visibility = if (periodType == ReportPeriodType.MONTH) View.VISIBLE else View.GONE
    }

    private fun renderReport() {
        val settings = repository.getSettings()
        binding.tvReportStoreName.text = "📍 ${settings.storeName}"
        if (binding.cbGroupRedmi.isChecked != settings.groupRedmiInXiaomi) {
            binding.cbGroupRedmi.isChecked = settings.groupRedmiInXiaomi
        }

        val todayStart = Formatters.startOfDay(System.currentTimeMillis())
        val (startMillis, endMillis, periodHeaderLabel) = when (periodType) {
            ReportPeriodType.DAY -> {
                val start = Formatters.startOfDay(selectedDayMillis)
                val end = Formatters.endOfDay(selectedDayMillis)
                val isToday = start == todayStart
                binding.tvSelectedDay.text = if (isToday) {
                    "Hoy · ${Formatters.formatShortDate(selectedDayMillis)}"
                } else {
                    Formatters.formatFriendlyDate(selectedDayMillis)
                }
                Triple(start, end, if (isToday) "" else Formatters.formatShortDate(selectedDayMillis))
            }
            ReportPeriodType.RANGE -> {
                val start = Formatters.startOfDay(rangeStartMillis)
                val end = Formatters.endOfDay(rangeEndMillis)
                val startStr = Formatters.formatShortDate(start)
                val endStr = Formatters.formatShortDate(end)
                binding.btnRangeStart.text = "Desde: $startStr"
                binding.btnRangeEnd.text = "Hasta: $endStr"
                Triple(start, end, "$startStr - $endStr")
            }
            ReportPeriodType.MONTH -> {
                val (start, end) = Formatters.monthRange(selectedYear, selectedMonth)
                val label = Formatters.formatMonthYear(selectedYear, selectedMonth)
                binding.tvSelectedMonth.text = label
                Triple(start, end, label)
            }
        }

        val report = repository.generateCommercialReport(startMillis, endMillis, periodHeaderLabel)
        latestMessage = report.formattedMessage
        binding.tvMessagePreview.text = report.formattedMessage
        binding.tvReportTotalLabel.text = "Detalle confirmado (${report.totalConfirmedUnits} unidades en total)"

        binding.containerReportDetail.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        // vivo main row
        addDetailRow(inflater, "vivo (Total confirmado)", report.vivoConfirmedUnits, highlight = true)
        for (modelCount in report.vivoByModel) {
            addDetailRow(inflater, "   • ${modelCount.modelName}", modelCount.confirmedUnits, highlight = false)
        }
        // Other brands
        for (item in report.otherBrands) {
            addDetailRow(inflater, item.brand.displayName, item.confirmedUnits, highlight = false)
        }
    }

    private fun addDetailRow(inflater: LayoutInflater, label: String, units: Int, highlight: Boolean) {
        val row = inflater.inflate(R.layout.item_dashboard_brand, binding.containerReportDetail, false)
        val tvName = row.findViewById<TextView>(R.id.tvBrandRowName)
        val tvUnits = row.findViewById<TextView>(R.id.tvBrandRowUnits)
        tvName.text = label
        tvUnits.text = units.toString()
        if (highlight) {
            tvName.setTextColor(requireContext().getColor(R.color.color_primary_dark))
            tvUnits.setTextColor(requireContext().getColor(R.color.color_primary_dark))
        }
        binding.containerReportDetail.addView(row)
    }

    private fun pickDate(initialMillis: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = initialMillis }
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                val result = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                }
                onPicked(result.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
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
