package com.mostra.exito

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.mostra.exito.data.MostraRepository
import com.mostra.exito.databinding.ActivityMainBinding
import com.mostra.exito.ui.dashboard.DashboardFragment
import com.mostra.exito.ui.inventory.InventoryFragment
import com.mostra.exito.ui.reports.ReportsFragment
import com.mostra.exito.ui.sales.SalesFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: MostraRepository

    private lateinit var dashboardFragment: DashboardFragment
    private lateinit var salesFragment: SalesFragment
    private lateinit var inventoryFragment: InventoryFragment
    private lateinit var reportsFragment: ReportsFragment

    private var activeTabId: Int = R.id.nav_home

    private val repoListener: () -> Unit = {
        runOnUiThread { updatePendingBadge() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = (application as MostraApp).repository

        if (savedInstanceState == null) {
            dashboardFragment = DashboardFragment()
            salesFragment = SalesFragment()
            inventoryFragment = InventoryFragment()
            reportsFragment = ReportsFragment()

            supportFragmentManager.beginTransaction()
                .add(R.id.fragmentContainer, reportsFragment, TAG_REPORTS).hide(reportsFragment)
                .add(R.id.fragmentContainer, inventoryFragment, TAG_INVENTORY).hide(inventoryFragment)
                .add(R.id.fragmentContainer, salesFragment, TAG_SALES).hide(salesFragment)
                .add(R.id.fragmentContainer, dashboardFragment, TAG_HOME)
                .commit()
        } else {
            dashboardFragment = supportFragmentManager.findFragmentByTag(TAG_HOME) as? DashboardFragment ?: DashboardFragment()
            salesFragment = supportFragmentManager.findFragmentByTag(TAG_SALES) as? SalesFragment ?: SalesFragment()
            inventoryFragment = supportFragmentManager.findFragmentByTag(TAG_INVENTORY) as? InventoryFragment ?: InventoryFragment()
            reportsFragment = supportFragmentManager.findFragmentByTag(TAG_REPORTS) as? ReportsFragment ?: ReportsFragment()
            activeTabId = savedInstanceState.getInt(KEY_ACTIVE_TAB, R.id.nav_home)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            switchTab(item.itemId)
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (activeTabId == R.id.nav_sales && salesFragment.handleBackNavigation()) {
                    return
                }
                if (activeTabId != R.id.nav_home) {
                    binding.bottomNav.selectedItemId = R.id.nav_home
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })

        updatePendingBadge()
    }

    override fun onStart() {
        super.onStart()
        repository.addChangeListener(repoListener)
        updatePendingBadge()
    }

    override fun onStop() {
        super.onStop()
        repository.removeChangeListener(repoListener)
    }

    private fun switchTab(tabId: Int) {
        if (activeTabId == tabId) return
        val current = fragmentForTab(activeTabId)
        val target = fragmentForTab(tabId)
        supportFragmentManager.beginTransaction()
            .hide(current)
            .show(target)
            .commit()
        activeTabId = tabId
    }

    private fun fragmentForTab(tabId: Int): Fragment = when (tabId) {
        R.id.nav_sales -> salesFragment
        R.id.nav_inventory -> inventoryFragment
        R.id.nav_reports -> reportsFragment
        else -> dashboardFragment
    }

    private fun updatePendingBadge() {
        val pendingCount = repository.getPendingSales().size
        val badge = binding.bottomNav.getOrCreateBadge(R.id.nav_sales)
        if (pendingCount > 0) {
            badge.isVisible = true
            badge.number = pendingCount
            badge.backgroundColor = getColor(R.color.status_pending_fg)
            badge.badgeTextColor = getColor(R.color.white)
        } else {
            badge.isVisible = false
            badge.clearNumber()
        }
    }

    fun navigateToNewSale() {
        binding.bottomNav.selectedItemId = R.id.nav_sales
        salesFragment.openSection(SalesFragment.Section.NEW_SALE)
    }

    fun navigateToPendingSales() {
        binding.bottomNav.selectedItemId = R.id.nav_sales
        salesFragment.openSection(SalesFragment.Section.PENDING)
    }

    fun navigateToSalesHistory() {
        binding.bottomNav.selectedItemId = R.id.nav_sales
        salesFragment.openSection(SalesFragment.Section.HISTORY)
    }

    fun navigateToInventory(lowStockOnly: Boolean = false) {
        binding.bottomNav.selectedItemId = R.id.nav_inventory
        inventoryFragment.openModelsSection(lowStockOnly = lowStockOnly)
    }

    fun navigateToReports() {
        binding.bottomNav.selectedItemId = R.id.nav_reports
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ACTIVE_TAB, activeTabId)
    }

    companion object {
        private const val KEY_ACTIVE_TAB = "active_tab"
        private const val TAG_HOME = "tab_home"
        private const val TAG_SALES = "tab_sales"
        private const val TAG_INVENTORY = "tab_inventory"
        private const val TAG_REPORTS = "tab_reports"
    }
}
