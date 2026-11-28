package com.lumatech.notivo.ui

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.annotation.ColorInt
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.google.android.material.color.MaterialColors
import com.lumatech.notivo.NotivoApplication
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.ActivityMainBinding
import com.lumatech.notivo.domain.model.AppFontFamily
import com.lumatech.notivo.ui.common.NotivoSnackbarHelper
import com.lumatech.notivo.ui.common.ThemeTransitionController
import com.lumatech.notivo.util.NoteColorPalette

/**
 * Single-activity host managing edge-to-edge insets, bottom navigation tabs, and screen privacy.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private var lastBackPressTimeMillis: Long = 0L
    private var activeThemeRevealCleanup: (() -> Unit)? = null

    var currentTopLevelTabIndex: Int = 0
        private set

    private val topLevelTabOrder = listOf(
        R.id.noteListFragment,
        R.id.taskListFragment,
        R.id.dashboardFragment
    )

    private val topLevelBackCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val tabsFragment = findMainTabsFragment()
            val expandedFab = tabsFragment?.findActiveExpandedFab()
            if (expandedFab != null) {
                expandedFab.collapse()
                return
            }

            if (currentTopLevelTabIndex != 0) {
                switchBottomTab(R.id.noteListFragment)
                return
            }

            val now = SystemClock.elapsedRealtime()
            if (now - lastBackPressTimeMillis <= DOUBLE_BACK_EXIT_WINDOW_MS) {
                finish()
            } else {
                lastBackPressTimeMillis = now
                NotivoSnackbarHelper.show(
                    view = binding.root,
                    messageRes = R.string.exit_double_tap_msg,
                    iconRes = R.drawable.ic_info
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (ThemeTransitionController.hasFreshReveal()) {
            window.setWindowAnimations(R.style.Notivo_WindowAnimation_ThemeReveal)
        }
        super.onCreate(savedInstanceState)
        val prefs = (application as NotivoApplication).serviceLocator.preferencesRepository
            .getCurrentPreferences()
        applyFontOverlay(prefs.fontFamily)
        enableEdgeToEdge()

        currentTopLevelTabIndex = (savedInstanceState?.getInt(KEY_TOP_LEVEL_TAB_INDEX) ?: 0)
            .coerceIn(0, topLevelTabOrder.lastIndex)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        activeThemeRevealCleanup = ThemeTransitionController.attachRevealIfPending(
            activity = this,
            contentRoot = binding.mainRoot
        )

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        navController = navHostFragment.navController
        setupBottomNavigation()

        setupWindowInsets()
        observeDestinationChanges()
        onBackPressedDispatcher.addCallback(this, topLevelBackCallback)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TOP_LEVEL_TAB_INDEX, currentTopLevelTabIndex)
    }

    override fun onDestroy() {
        activeThemeRevealCleanup?.invoke()
        activeThemeRevealCleanup = null
        super.onDestroy()
    }

    private fun applyFontOverlay(fontFamily: AppFontFamily) {
        val overlayRes = when (fontFamily) {
            AppFontFamily.MISANS -> R.style.ThemeOverlay_Notivo_Font_MiSans
            AppFontFamily.SYSTEM -> R.style.ThemeOverlay_Notivo_Font_System
            AppFontFamily.OUTFIT -> R.style.ThemeOverlay_Notivo_Font_Outfit
        }
        theme.applyStyle(overlayRes, true)
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
            val isBottomNavVisible = binding.bottomNavigation.visibility == View.VISIBLE

            val bottomContainerPadding = if (isBottomNavVisible) {
                0
            } else {
                maxOf(systemBars.bottom, imeInsets.bottom)
            }

            binding.navHostFragment.updatePadding(
                left = systemBars.left,
                top = systemBars.top,
                right = systemBars.right,
                bottom = bottomContainerPadding
            )

            binding.bottomNavigation.updatePadding(
                left = systemBars.left,
                right = systemBars.right,
                bottom = systemBars.bottom
            )
            insets
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            (application as NotivoApplication).serviceLocator.privateFolderSession.lockAll()
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val targetIndex = topLevelTabOrder.indexOf(item.itemId)
            if (targetIndex >= 0) {
                navigateToTopLevelTab(targetIndex)
                true
            } else {
                false
            }
        }
        binding.bottomNavigation.setOnItemReselectedListener { item ->
            val targetIndex = topLevelTabOrder.indexOf(item.itemId)
            if (targetIndex >= 0) {
                navigateToTopLevelTab(targetIndex)
            }
        }
    }

    private fun observeDestinationChanges() {
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val showBottomNav = destination.id == R.id.mainTabsFragment
            binding.bottomNavigation.visibility = if (showBottomNav) View.VISIBLE else View.GONE
            if (showBottomNav) {
                val itemId = topLevelTabOrder[currentTopLevelTabIndex.coerceIn(0, topLevelTabOrder.lastIndex)]
                binding.bottomNavigation.menu.findItem(itemId)?.isChecked = true
            }
            topLevelBackCallback.isEnabled = showBottomNav
            if (destination.id != R.id.noteEditorFragment) {
                setSystemBarSurfaceColor(null)
            }
            val keepPrivateSession = (destination.id == R.id.mainTabsFragment && currentTopLevelTabIndex == 0) ||
                destination.id == R.id.noteEditorFragment ||
                destination.id == R.id.pinVerifyFragment ||
                destination.id == R.id.pinSetupFragment
            if (!keepPrivateSession) {
                (application as NotivoApplication).serviceLocator.privateFolderSession.lockAll()
            }
            if (destination.id != R.id.noteEditorFragment &&
                destination.id != R.id.pinVerifyFragment &&
                destination.id != R.id.pinSetupFragment
            ) {
                setScreenSecurity(false)
            }
            ViewCompat.requestApplyInsets(binding.mainRoot)
        }
    }

    fun onPagerTabSelected(index: Int) {
        val target = index.coerceIn(0, topLevelTabOrder.lastIndex)
        currentTopLevelTabIndex = target
    }

    fun onPagerTabSettled(index: Int) {
        val target = index.coerceIn(0, topLevelTabOrder.lastIndex)
        currentTopLevelTabIndex = target
        val item = binding.bottomNavigation.menu.findItem(topLevelTabOrder[target])
        if (item != null && !item.isChecked) {
            item.isChecked = true
        }
        if (target != 0 && navController.currentDestination?.id == R.id.mainTabsFragment) {
            (application as NotivoApplication).serviceLocator.privateFolderSession.lockAll()
        }
    }

    fun setSystemBarSurfaceColor(@ColorInt backgroundColor: Int?) {
        val defaultSurface = MaterialColors.getColor(
            binding.mainRoot,
            com.google.android.material.R.attr.colorSurface
        )
        val effectiveColor = backgroundColor ?: defaultSurface
        binding.mainRoot.setBackgroundColor(effectiveColor)

        val useLightBarIcons = if (backgroundColor != null) {
            ColorUtils.calculateLuminance(effectiveColor) >= 0.5
        } else {
            !NoteColorPalette.isDarkThemeActive(this)
        }

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = useLightBarIcons
        controller.isAppearanceLightNavigationBars = useLightBarIcons

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = (backgroundColor == null)
        }
    }

    fun switchBottomTab(@IdRes destinationId: Int) {
        val targetIndex = topLevelTabOrder.indexOf(destinationId)
        if (targetIndex < 0) return
        binding.bottomNavigation.menu.findItem(destinationId)?.isChecked = true
        navigateToTopLevelTab(targetIndex)
    }

    private fun navigateToTopLevelTab(targetIndex: Int) {
        val target = targetIndex.coerceIn(0, topLevelTabOrder.lastIndex)
        currentTopLevelTabIndex = target
        if (navController.currentDestination?.id != R.id.mainTabsFragment) {
            runCatching { navController.popBackStack(R.id.mainTabsFragment, false) }
        }
        findMainTabsFragment()?.selectTab(target, smooth = true)
    }

    private fun findMainTabsFragment(): MainTabsFragment? {
        val navHost = supportFragmentManager.findFragmentById(R.id.navHostFragment) as? NavHostFragment
            ?: return null
        return (navHost.childFragmentManager.primaryNavigationFragment as? MainTabsFragment)
            ?: (navHost.childFragmentManager.fragments.firstOrNull { it is MainTabsFragment } as? MainTabsFragment)
    }

    fun setScreenSecurity(secure: Boolean) {
        if (secure) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        private const val DOUBLE_BACK_EXIT_WINDOW_MS = 2000L
        private const val KEY_TOP_LEVEL_TAB_INDEX = "key_top_level_tab_index"
    }
}
