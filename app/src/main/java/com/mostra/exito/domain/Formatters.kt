package com.mostra.exito.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Formatters {

    private val localeEsCo = Locale("es", "CO")

    private val priceFormat = DecimalFormat("#,###", DecimalFormatSymbols(localeEsCo).apply {
        groupingSeparator = '.'
    })

    fun formatCop(amount: Long?): String {
        if (amount == null) return "Sin precio"
        return "$${priceFormat.format(amount)}"
    }

    fun formatPriceRange(minCop: Long?, maxCop: Long?): String {
        if (minCop == null && maxCop == null) return "Sin precio"
        if (minCop != null && (maxCop == null || minCop == maxCop)) {
            return formatCop(minCop)
        }
        return "${formatCop(minCop)} - ${formatCop(maxCop)}"
    }

    fun formatDateTime(millis: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", localeEsCo)
        return sdf.format(Date(millis))
    }

    fun formatTime(millis: Long): String {
        val sdf = SimpleDateFormat("hh:mm a", localeEsCo)
        return sdf.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy", localeEsCo)
        return sdf.format(Date(millis))
    }

    fun formatFriendlyDate(millis: Long): String {
        val sdf = SimpleDateFormat("EEE, dd MMM yyyy", localeEsCo)
        val raw = sdf.format(Date(millis))
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(localeEsCo) else it.toString() }
    }

    fun formatMonthYear(year: Int, monthZeroBased: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val sdf = SimpleDateFormat("MMMM yyyy", localeEsCo)
        val raw = sdf.format(cal.time)
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(localeEsCo) else it.toString() }
    }

    fun startOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun monthRange(year: Int, monthZeroBased: Int): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val end = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        return start to end
    }
}
