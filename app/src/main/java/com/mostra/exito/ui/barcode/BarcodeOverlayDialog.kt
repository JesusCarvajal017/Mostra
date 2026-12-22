package com.mostra.exito.ui.barcode

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.mostra.exito.MostraApp
import com.mostra.exito.R
import com.mostra.exito.barcode.Ean8BitmapRenderer
import com.mostra.exito.databinding.DialogBarcodeOverlayBinding
import com.mostra.exito.domain.Ean8Generator
import com.mostra.exito.domain.SaleStatus

class BarcodeOverlayDialog : DialogFragment() {

    private var _binding: DialogBarcodeOverlayBinding? = null
    private val binding get() = _binding!!

    override fun getTheme(): Int = R.style.Theme_Mostra_BarcodeDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.apply {
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            // Slightly boost screen brightness so customer photos capture crisp barcodes
            val lp = attributes
            lp.screenBrightness = 0.9f
            attributes = lp
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogBarcodeOverlayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val args = requireArguments()
        val ean8 = args.getString(ARG_EAN8).orEmpty()
        val plu = args.getString(ARG_PLU).orEmpty()
        val caption = args.getString(ARG_CAPTION).orEmpty()
        val gifts = args.getString(ARG_GIFTS).orEmpty()
        val saleId = args.getLong(ARG_SALE_ID, -1L)
        val isPreviewOnly = args.getBoolean(ARG_PREVIEW_ONLY, false)

        val bitmap = Ean8BitmapRenderer.render(ean8)
        binding.ivBarcode.setImageBitmap(bitmap)
        binding.tvBarcodeRefCaption.text = caption

        val metaParts = mutableListOf<String>()
        if (plu.isNotBlank()) metaParts.add("PLU $plu")
        if (gifts.isNotBlank()) metaParts.add("Obsequio: $gifts")
        binding.tvBarcodePluAndGift.text = metaParts.joinToString(" · ")
        binding.tvBarcodePluAndGift.visibility = if (metaParts.isEmpty()) View.GONE else View.VISIBLE

        val repository = (requireActivity().application as MostraApp).repository

        if (isPreviewOnly) {
            binding.tvBarcodeStatusTag.text = "Vista de código EAN-8"
            binding.btnConfirmNow.visibility = View.GONE
            binding.btnCloseBarcode.text = "Cerrar"
        } else {
            val sale = if (saleId > 0L) repository.getSaleById(saleId) else null
            if (sale != null && sale.status == SaleStatus.PENDING) {
                binding.tvBarcodeStatusTag.text = "Operación #${sale.id} · Pendiente"
                binding.btnConfirmNow.visibility = View.VISIBLE
            } else {
                binding.tvBarcodeStatusTag.text = "Código EAN-8"
                binding.btnConfirmNow.visibility = View.GONE
            }
        }

        binding.btnCopyEan.setOnClickListener {
            val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("EAN-8", ean8))
            Toast.makeText(
                requireContext(),
                "Código ${Ean8Generator.formatSpaced(ean8)} copiado",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnSaveImage.setOnClickListener {
            val saved = Ean8BitmapRenderer.saveToGallery(requireContext(), ean8, caption)
            Toast.makeText(
                requireContext(),
                if (saved) "Imagen guardada en Galería (Mostra)" else "No se pudo guardar la imagen",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnShareBarcode.setOnClickListener {
            try {
                val uri = Ean8BitmapRenderer.exportToShareableUri(requireContext(), ean8, caption)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "$caption\nEAN-8: ${Ean8Generator.formatSpaced(ean8)}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Compartir código de barras"))
            } catch (_: Exception) {
                Toast.makeText(requireContext(), "No se pudo compartir la imagen", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnConfirmNow.setOnClickListener {
            if (saleId > 0L) {
                val result = repository.confirmPendingSale(saleId)
                if (result.confirmed) {
                    val msg = if (result.stockWasZero) {
                        "Venta confirmada (inventario ya estaba en 0)"
                    } else {
                        "Venta confirmada · Stock restante: ${result.remainingStock ?: "-"}"
                    }
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    dismiss()
                }
            }
        }

        binding.btnCloseBarcode.setOnClickListener { dismiss() }
        binding.rootBarcodeScrim.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_EAN8 = "ean8"
        private const val ARG_PLU = "plu"
        private const val ARG_CAPTION = "caption"
        private const val ARG_GIFTS = "gifts"
        private const val ARG_SALE_ID = "sale_id"
        private const val ARG_PREVIEW_ONLY = "preview_only"

        fun newInstance(
            ean8: String,
            plu: String,
            caption: String,
            gifts: String = "",
            saleId: Long = -1L,
            previewOnly: Boolean = false
        ): BarcodeOverlayDialog {
            return BarcodeOverlayDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_EAN8, ean8)
                    putString(ARG_PLU, plu)
                    putString(ARG_CAPTION, caption)
                    putString(ARG_GIFTS, gifts)
                    putLong(ARG_SALE_ID, saleId)
                    putBoolean(ARG_PREVIEW_ONLY, previewOnly)
                }
            }
        }
    }
}
