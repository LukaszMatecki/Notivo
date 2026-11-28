package com.lumatech.notivo.ui.settings

import android.animation.Animator
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.lumatech.notivo.BuildConfig
import com.lumatech.notivo.NotivoApplication
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.FragmentSettingsBinding
import com.lumatech.notivo.domain.model.AppFontFamily
import com.lumatech.notivo.domain.model.NoteLayoutMode
import com.lumatech.notivo.domain.model.SortOrder
import com.lumatech.notivo.domain.model.ThemeMode
import com.lumatech.notivo.ui.common.ARG_REVEAL_CENTER_X
import com.lumatech.notivo.ui.common.ARG_REVEAL_CENTER_Y
import com.lumatech.notivo.ui.common.ARG_REVEAL_START_RADIUS
import com.lumatech.notivo.ui.common.BindingFragment
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.common.NotivoConfirmDialog
import com.lumatech.notivo.ui.common.NotivoOptionSheet
import com.lumatech.notivo.ui.common.NotivoSnackbarHelper
import com.lumatech.notivo.ui.common.NotivoViewModelFactory
import com.lumatech.notivo.ui.common.ThemeTransitionController
import com.lumatech.notivo.ui.common.applyNotivoSheetStyle
import com.lumatech.notivo.ui.common.collectWithLifecycle
import com.lumatech.notivo.ui.common.navigateSafely
import com.lumatech.notivo.ui.common.serviceLocator
import com.lumatech.notivo.ui.security.AuthGateHelper

/**
 * Grouped settings screen covering appearance, hardware security, data export, and trash.
 */
class SettingsFragment : BindingFragment<FragmentSettingsBinding>(
    FragmentSettingsBinding::inflate
) {
    private val viewModel: SettingsViewModel by viewModels {
        NotivoViewModelFactory(serviceLocator)
    }

    private var pendingExportJson: String? = null
    private var suppressSwitchCallbacks = false
    private var revealAnimator: Animator? = null

    private val createJsonDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingExportJson
        pendingExportJson = null
        if (uri == null || json == null) return@registerForActivityResult

        val success = runCatching {
            requireContext().contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
            }
        }.isSuccess

        val msgRes = if (success) R.string.settings_export_success else R.string.settings_export_error
        NotivoSnackbarHelper.show(
            view = binding.root,
            messageRes = msgRes,
            isError = !success
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setFragmentResultListener(REQ_PIN_CHANGED) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                viewModel.refreshPinStatus()
            }
        }

        setFragmentResultListener(REQ_VERIFY_BEFORE_CHANGE_PIN) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                AuthGateHelper.navigateToPinSetup(this, REQ_PIN_CHANGED)
            }
        }

        setFragmentResultListener(REQ_VERIFY_BEFORE_REMOVE_PIN) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                viewModel.removePin()
                NotivoSnackbarHelper.show(
                    view = binding.root,
                    messageRes = R.string.settings_pin_removed,
                    iconRes = R.drawable.ic_lock_open
                )
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnSettingsBack.setOnClickListener { findNavController().popBackStack() }
        binding.tvAppVersion.text = BuildConfig.VERSION_NAME

        setupClickListeners()
        observeViewModel()
        startSettingsRevealIfNeeded(savedInstanceState)
    }

    private fun startSettingsRevealIfNeeded(savedInstanceState: Bundle?) {
        if (savedInstanceState != null) return
        val args = arguments ?: return
        if (!args.containsKey(ARG_REVEAL_CENTER_X) || !args.containsKey(ARG_REVEAL_CENTER_Y)) return

        val centerX = args.getInt(ARG_REVEAL_CENTER_X)
        val centerY = args.getInt(ARG_REVEAL_CENTER_Y)
        val startRadius = args.getFloat(ARG_REVEAL_START_RADIUS, 0f)
        args.remove(ARG_REVEAL_CENTER_X)
        args.remove(ARG_REVEAL_CENTER_Y)
        args.remove(ARG_REVEAL_START_RADIUS)

        NotivoAnimations.playSettingsReveal(
            rootView = binding.settingsRoot,
            toolbar = binding.settingsToolbar,
            sectionsContainer = binding.settingsContentContainer,
            revealCenterX = centerX,
            revealCenterY = centerY,
            startRadius = startRadius
        ) { animator ->
            if (isAdded && view != null) {
                revealAnimator = animator
            } else {
                animator.cancel()
            }
        }
    }

    override fun onDestroyView() {
        revealAnimator?.cancel()
        revealAnimator = null
        binding.settingsRoot.animate().cancel()
        binding.settingsToolbar.animate().cancel()
        for (i in 0 until binding.settingsContentContainer.childCount) {
            binding.settingsContentContainer.getChildAt(i).animate().cancel()
        }
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPinStatus()
    }

    private fun setupClickListeners() {
        binding.rowFontFamily.setOnClickListener { showFontFamilySheet() }
        binding.rowSortOrder.setOnClickListener { showSortOrderSheet() }
        binding.rowLayoutMode.setOnClickListener { showLayoutModeSheet() }
        binding.rowThemeMode.setOnClickListener { showThemeSheet() }

        binding.switchBiometric.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            viewModel.setBiometricEnabled(isChecked)
        }

        binding.switchHighPriority.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            viewModel.setHighPriorityNotifications(isChecked)
        }

        binding.rowChangePin.setOnClickListener {
            if (viewModel.uiState.value.isPinConfigured) {
                AuthGateHelper.requestUnlock(
                    fragment = this,
                    requestKey = REQ_VERIFY_BEFORE_CHANGE_PIN,
                    subtitle = getString(R.string.settings_change_pin),
                    onBiometricSuccess = {
                        AuthGateHelper.navigateToPinSetup(this, REQ_PIN_CHANGED)
                    }
                )
            } else {
                AuthGateHelper.navigateToPinSetup(this, REQ_PIN_CHANGED)
            }
        }

        binding.btnRemovePinText.setOnClickListener {
            AuthGateHelper.requestUnlock(
                fragment = this,
                requestKey = REQ_VERIFY_BEFORE_REMOVE_PIN,
                subtitle = getString(R.string.settings_remove_pin),
                onBiometricSuccess = {
                    viewModel.removePin()
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = R.string.settings_pin_removed,
                        iconRes = R.drawable.ic_lock_open
                    )
                }
            )
        }

        binding.rowExportJson.setOnClickListener {
            viewModel.prepareNotesExport()
        }

        binding.rowTrash.setOnClickListener {
            navigateSafely(R.id.trashFragment)
        }

        binding.rowPrivacyPolicy.setOnClickListener {
            NotivoConfirmDialog.show(
                context = requireContext(),
                title = getString(R.string.settings_privacy_info),
                message = getString(R.string.settings_privacy_dialog_msg),
                positiveText = getString(R.string.action_ok),
                iconRes = R.drawable.ic_lock
            )
        }
    }

    private fun observeViewModel() {
        collectWithLifecycle(viewModel.uiState) { state ->
            val prefs = state.preferences
            binding.tvValueFontFamily.setText(
                when (prefs.fontFamily) {
                    AppFontFamily.MISANS -> R.string.font_family_misans
                    AppFontFamily.SYSTEM -> R.string.font_family_system
                    AppFontFamily.OUTFIT -> R.string.font_family_outfit
                }
            )
            binding.tvValueSortOrder.setText(
                when (prefs.sortOrder) {
                    SortOrder.UPDATED_DESC -> R.string.sort_updated_desc
                    SortOrder.CREATED_DESC -> R.string.sort_created_desc
                    SortOrder.TITLE_ASC -> R.string.sort_title_asc
                    SortOrder.COLOR -> R.string.sort_color
                }
            )
            binding.tvValueLayoutMode.setText(
                when (prefs.noteLayoutMode) {
                    NoteLayoutMode.GRID -> R.string.layout_grid
                    NoteLayoutMode.LIST -> R.string.layout_list
                }
            )
            binding.tvValueTheme.setText(
                when (prefs.themeMode) {
                    ThemeMode.SYSTEM -> R.string.theme_system
                    ThemeMode.LIGHT -> R.string.theme_light
                    ThemeMode.DARK -> R.string.theme_dark
                }
            )

            binding.tvValuePinStatus.setText(
                if (state.isPinConfigured) R.string.settings_pin_status_set else R.string.settings_pin_status_unset
            )
            binding.rowRemovePin.visibility = if (state.isPinConfigured) View.VISIBLE else View.GONE

            val bioAvailable = serviceLocator.biometricHelper.isBiometricAvailable(requireContext())
            binding.switchBiometric.isEnabled = bioAvailable
            binding.tvBiometricSubtitle.setText(
                if (bioAvailable) R.string.settings_biometric_desc else R.string.settings_biometric_unavailable
            )

            suppressSwitchCallbacks = true
            binding.switchBiometric.isChecked = bioAvailable && prefs.biometricEnabled
            binding.switchHighPriority.isChecked = prefs.highPriorityNotifications
            suppressSwitchCallbacks = false
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is SettingsEvent.ExportJsonReady -> {
                    pendingExportJson = event.jsonContent
                    createJsonDocumentLauncher.launch("notivo-notes-export.json")
                }
                is SettingsEvent.ThemeChanged -> {
                    NotivoApplication.applyThemeMode(requireContext(), event.mode)
                }
                is SettingsEvent.ShowMessage -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        message = event.message,
                        iconRes = R.drawable.ic_info
                    )
                }
            }
        }
    }

    private fun showFontFamilySheet() {
        val current = viewModel.uiState.value.preferences.fontFamily
        val entries = AppFontFamily.entries
        val options = entries.mapIndexed { index, family ->
            val (titleRes, descRes, fontRes) = when (family) {
                AppFontFamily.MISANS -> Triple(
                    R.string.font_family_misans,
                    R.string.font_family_misans_desc,
                    R.font.misans
                )
                AppFontFamily.SYSTEM -> Triple(
                    R.string.font_family_system,
                    R.string.font_family_system_desc,
                    0
                )
                AppFontFamily.OUTFIT -> Triple(
                    R.string.font_family_outfit,
                    R.string.font_family_outfit_desc,
                    R.font.outfit_semibold
                )
            }
            NotivoOptionSheet.OptionItem(
                id = index,
                title = getString(titleRes),
                subtitle = getString(descRes),
                iconRes = R.drawable.ic_font,
                isSelected = family == current,
                previewFontRes = fontRes
            )
        }
        NotivoOptionSheet.show(
            context = requireContext(),
            title = getString(R.string.settings_font_family),
            options = options
        ) { selected ->
            val chosen = entries[selected.id]
            if (chosen != current) {
                viewModel.updateFontFamily(chosen)
                requireActivity().recreate()
            }
        }
    }

    private fun showSortOrderSheet() {
        val current = viewModel.uiState.value.preferences.sortOrder
        val entries = SortOrder.entries
        val labelRes = listOf(
            R.string.sort_updated_desc,
            R.string.sort_created_desc,
            R.string.sort_title_asc,
            R.string.sort_color
        )
        showEnumOptionSheet(
            titleRes = R.string.settings_sort_order,
            entries = entries,
            current = current,
            labels = labelRes.map { getString(it) },
            iconRes = R.drawable.ic_sort,
            onChosen = viewModel::updateSortOrder
        )
    }

    private fun showLayoutModeSheet() {
        val current = viewModel.uiState.value.preferences.noteLayoutMode
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(requireContext())
        val sheetBinding = com.lumatech.notivo.databinding.BottomSheetLayoutModeBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val selectedContainer = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_primary_container)
        val selectedContent = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_on_primary_container)
        val normalContainer = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_surface)
        val frameContainer = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_surface_container)
        val blockNeutral = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_surface_container_high)
        val normalTitleColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_on_surface)
        val normalDescColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_on_surface_variant)
        val primaryColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.notivo_primary)
        val accentBlock = androidx.core.graphics.ColorUtils.blendARGB(blockNeutral, primaryColor, 0.28f)

        fun stylePreviewCard(
            selected: Boolean,
            outerCard: com.google.android.material.card.MaterialCardView,
            frameCard: com.google.android.material.card.MaterialCardView,
            headerPill: View,
            featuredBlock: View,
            otherBlocks: List<View>,
            titleView: android.widget.TextView,
            statusView: android.widget.TextView
        ) {
            outerCard.setCardBackgroundColor(if (selected) selectedContainer else normalContainer)
            outerCard.strokeWidth = 0
            frameCard.setCardBackgroundColor(frameContainer)
            frameCard.strokeWidth = 0
            headerPill.backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (selected) primaryColor else normalDescColor
            )
            featuredBlock.backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (selected) accentBlock else blockNeutral
            )
            otherBlocks.forEach { block ->
                block.backgroundTintList = android.content.res.ColorStateList.valueOf(blockNeutral)
            }
            titleView.setTextColor(if (selected) selectedContent else normalTitleColor)
            statusView.setTextColor(if (selected) selectedContent else normalDescColor)
        }

        fun updateCardStyles(selectedMode: NoteLayoutMode) {
            stylePreviewCard(
                selected = selectedMode == NoteLayoutMode.GRID,
                outerCard = sheetBinding.cardLayoutGrid,
                frameCard = sheetBinding.previewGridFrame,
                headerPill = sheetBinding.previewGridHeaderPill,
                featuredBlock = sheetBinding.previewGridBlock1,
                otherBlocks = listOf(
                    sheetBinding.previewGridBlock2,
                    sheetBinding.previewGridBlock3,
                    sheetBinding.previewGridBlock4
                ),
                titleView = sheetBinding.tvGridTitle,
                statusView = sheetBinding.tvGridStatus
            )
            stylePreviewCard(
                selected = selectedMode == NoteLayoutMode.LIST,
                outerCard = sheetBinding.cardLayoutList,
                frameCard = sheetBinding.previewListFrame,
                headerPill = sheetBinding.previewListHeaderPill,
                featuredBlock = sheetBinding.previewListRow1,
                otherBlocks = listOf(
                    sheetBinding.previewListRow2,
                    sheetBinding.previewListRow3
                ),
                titleView = sheetBinding.tvListTitle,
                statusView = sheetBinding.tvListStatus
            )
        }

        updateCardStyles(current)

        sheetBinding.cardLayoutGrid.setOnClickListener {
            sheetBinding.cardLayoutGrid.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            updateCardStyles(NoteLayoutMode.GRID)
            viewModel.updateLayoutMode(NoteLayoutMode.GRID)
            sheetBinding.root.postDelayed({ dialog.dismiss() }, 180)
        }

        sheetBinding.cardLayoutList.setOnClickListener {
            sheetBinding.cardLayoutList.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            updateCardStyles(NoteLayoutMode.LIST)
            viewModel.updateLayoutMode(NoteLayoutMode.LIST)
            sheetBinding.root.postDelayed({ dialog.dismiss() }, 180)
        }

        dialog.applyNotivoSheetStyle(sheetBinding.root)
        dialog.show()
    }

    private fun showThemeSheet() {
        val current = viewModel.uiState.value.preferences.themeMode
        val entries = ThemeMode.entries
        val labelRes = listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark)
        val options = entries.mapIndexed { index, item ->
            NotivoOptionSheet.OptionItem(
                id = index,
                title = getString(labelRes[index]),
                isSelected = item == current
            )
        }
        NotivoOptionSheet.show(
            context = requireContext(),
            title = getString(R.string.settings_theme),
            options = options,
            awaitDismissBeforeNotify = true
        ) { selected ->
            val chosen = entries[selected.id]
            if (chosen == current || !isAdded || view == null) return@show
            binding.root.post {
                if (!isAdded || view == null) return@post
                ThemeTransitionController.prepareReveal(
                    activity = requireActivity(),
                    anchorView = binding.rowThemeMode,
                    targetMode = chosen
                )
                viewModel.updateThemeMode(chosen)
            }
        }
    }

    private fun <T> showEnumOptionSheet(
        titleRes: Int,
        entries: List<T>,
        current: T,
        labels: List<String>,
        iconRes: Int? = null,
        onChosen: (T) -> Unit
    ) {
        val options = entries.mapIndexed { index, item ->
            NotivoOptionSheet.OptionItem(
                id = index,
                title = labels[index],
                iconRes = iconRes,
                isSelected = item == current
            )
        }
        NotivoOptionSheet.show(
            context = requireContext(),
            title = getString(titleRes),
            options = options
        ) { selected ->
            onChosen(entries[selected.id])
        }
    }

    companion object {
        private const val REQ_PIN_CHANGED = "req_pin_changed"
        private const val REQ_VERIFY_BEFORE_CHANGE_PIN = "req_verify_before_change_pin"
        private const val REQ_VERIFY_BEFORE_REMOVE_PIN = "req_verify_before_remove_pin"
    }
}
