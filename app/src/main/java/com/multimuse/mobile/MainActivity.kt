package com.multimuse.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.multimuse.mobile.data.AccountSlot
import com.multimuse.mobile.data.AppPreferences
import com.multimuse.mobile.data.LanguageOption
import com.multimuse.mobile.data.PromptItem
import com.multimuse.mobile.databinding.ActivityMainBinding
import com.multimuse.mobile.service.KeepAliveService
import com.multimuse.mobile.ui.AccountsAdapter
import com.multimuse.mobile.ui.HighCraftMotion
import com.multimuse.mobile.ui.PromptsAdapter
import org.json.JSONObject
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPreferences

    private val slots = mutableListOf<AccountSlot>()
    private val prompts = mutableListOf<PromptItem>()
    private val webViews = mutableMapOf<Int, WebView>()
    private val quickChips = mutableMapOf<Int, TextView>()

    private lateinit var accountsAdapter: AccountsAdapter
    private lateinit var promptsAdapter: PromptsAdapter

    private var activeSlotId: Int = 1
    private var selectedCategory: String = "All"
    private var searchQuery: String = ""
    private var multiProfileSupported: Boolean = false
    private var isSearchExpanded: Boolean = false

    private val categories = listOf("All", "Writing", "Coding", "Marketing", "Research")
    private val languages = listOf(
        LanguageOption("en", "English"),
        LanguageOption("bn", "বাংলা (Bangla)"),
        LanguageOption("hi", "हिन्दी (Hindi)"),
        LanguageOption("ur", "اردو (Urdu · RTL)", isRtl = true),
        LanguageOption("ar", "العربية (Arabic · RTL)", isRtl = true),
        LanguageOption("es", "Español")
    )

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = matches?.firstOrNull()?.trim()
            if (!text.isNullOrEmpty()) {
                injectTextIntoActiveWebView(text)
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            KeepAliveService.startOrUpdate(this)
            toast(getString(R.string.keep_alive_running))
        } else {
            prefs.keepAliveEnabled = false
            binding.switchKeepAlive.isChecked = false
        }
    }

    private val slotSwitchReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val slotId = intent?.getIntExtra(KeepAliveService.EXTRA_SLOT_ID, -1) ?: -1
            if (slotId in 1..AppPreferences.MAX_SLOTS) {
                switchToSlot(slotId, openWorkspace = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AppPreferences(this)
        multiProfileSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        slots.clear()
        slots.addAll(prefs.loadSlots())
        prompts.clear()
        prompts.addAll(prefs.loadPrompts())
        activeSlotId = prefs.activeSlotId

        setupTopBar()
        setupBottomNavigation()
        setupQuickSlotStrip()
        setupAccountsTab()
        setupPromptsTab()
        setupSupportTab()
        setupBackHandler()

        switchToSlot(activeSlotId, openWorkspace = true, showToast = false, withSkeleton = false)

        if (prefs.keepAliveEnabled) {
            KeepAliveService.startOrUpdate(this)
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            slotSwitchReceiver,
            IntentFilter(KeepAliveService.BROADCAST_SWITCH_SLOT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onPause() {
        super.onPause()
        flushAllCookies()
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(slotSwitchReceiver)
        } catch (_: Exception) {
        }
        flushAllCookies()
    }

    override fun onDestroy() {
        webViews.values.forEach { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        webViews.clear()
        super.onDestroy()
    }

    private fun setupTopBar() {
        // #8 Origin-aware menu anchored directly to active account pill
        binding.btnActiveAccountPill.setOnClickListener {
            toggleOriginAwareAccountMenu()
        }
        binding.originMenuOverlay.setOnClickListener {
            HighCraftMotion.hideOriginAwarePopup(binding.originMenuOverlay, binding.originMenuCard)
        }

        // #1 Magnetic buttons on key actions
        HighCraftMotion.attachMagnetic(binding.btnVoiceShortcut, maxOffsetDp = 5f)
        HighCraftMotion.attachMagnetic(binding.btnReload, maxOffsetDp = 4f)
        HighCraftMotion.attachMagnetic(binding.btnAddPrompt, maxOffsetDp = 5f)

        binding.btnVoiceShortcut.setOnClickListener {
            launchVoiceShortcut()
        }
        binding.btnReload.setOnClickListener {
            binding.webErrorOverlay.visibility = View.GONE
            HighCraftMotion.runSkeletonHandoff(binding.workspaceSkeleton, binding.webViewContainer, 240L)
            getOrCreateWebView(currentSlot()).reload()
        }
        binding.btnWebRetry.setOnClickListener {
            binding.webErrorOverlay.visibility = View.GONE
            getOrCreateWebView(currentSlot()).loadUrl(currentSlot().url)
        }
        binding.btnWebExternal.setOnClickListener {
            openExternalUrl(currentSlot().url)
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            binding.originMenuOverlay.visibility = View.GONE
            binding.tabWorkspace.visibility = if (item.itemId == R.id.nav_workspace) View.VISIBLE else View.GONE
            binding.tabAccounts.visibility = if (item.itemId == R.id.nav_accounts) View.VISIBLE else View.GONE
            binding.tabPrompts.visibility = if (item.itemId == R.id.nav_prompts) View.VISIBLE else View.GONE
            binding.tabSupport.visibility = if (item.itemId == R.id.nav_support) View.VISIBLE else View.GONE
            if (item.itemId == R.id.nav_accounts) {
                accountsAdapter.updateData(slots, activeSlotId)
            } else if (item.itemId == R.id.nav_prompts) {
                HighCraftMotion.runSkeletonHandoff(binding.promptsSkeleton, binding.rvPrompts, 190L)
            }
            true
        }
    }

    private fun setupQuickSlotStrip() {
        binding.quickSlotStrip.removeAllViews()
        quickChips.clear()
        val density = resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (7 * density).toInt()
        val marginEnd = (6 * density).toInt()

        binding.quickSlotGlidePill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(ContextCompat.getColor(this@MainActivity, R.color.mm_ink))
        }

        slots.forEach { slot ->
            val tv = TextView(this).apply {
                text = "${slot.id} · ${slot.name}"
                textSize = 12f
                isSingleLine = true
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (32 * density).toInt()
                ).apply {
                    this.marginEnd = marginEnd
                }
                gravity = Gravity.CENTER
                setOnClickListener {
                    switchToSlot(slot.id, openWorkspace = true)
                }
                setOnLongClickListener {
                    showEditSlotDialog(slot)
                    true
                }
            }
            quickChips[slot.id] = tv
            binding.quickSlotStrip.addView(tv)
        }
        refreshQuickChipStyles(animateGlide = false)
    }

    private fun refreshQuickChipStyles(animateGlide: Boolean = true) {
        slots.forEach { slot ->
            val chip = quickChips[slot.id] ?: return@forEach
            val isActive = slot.id == activeSlotId
            chip.text = "${slot.id} · ${slot.name}"
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (isActive) R.color.mm_ink_inverse else R.color.mm_ink_secondary
                )
            )
            chip.background = if (isActive) {
                null // #3 Tab Pill Glide draws the sliding active pill behind this chip
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(ContextCompat.getColor(this@MainActivity, R.color.mm_surface_subtle))
                    setStroke(1, ContextCompat.getColor(this@MainActivity, R.color.mm_border))
                }
            }
        }
        quickChips[activeSlotId]?.let { activeChip ->
            HighCraftMotion.glidePillTo(binding.quickSlotGlidePill, activeChip, animate = animateGlide)
        }
    }

    private fun setupAccountsTab() {
        binding.tvIsolationStatus.text = getString(
            if (multiProfileSupported) R.string.multi_profile_ok else R.string.multi_profile_warn
        )
        accountsAdapter = AccountsAdapter(
            slots = slots,
            activeSlotId = activeSlotId,
            onOpen = { slot -> switchToSlot(slot.id, openWorkspace = true) },
            onEdit = { slot -> showEditSlotDialog(slot) },
            // #4 Hold-to-confirm triggers direct clear without extra popup friction!
            onClear = { slot -> clearSlotSessionDirect(slot) }
        )
        binding.rvAccounts.layoutManager = GridLayoutManager(this, 2)
        binding.rvAccounts.adapter = accountsAdapter

        // #9 Velocity tilt on account cards scroll
        HighCraftMotion.attachVelocityTilt(binding.rvAccounts, maxDegrees = 6f)
    }

    private fun setupPromptsTab() {
        binding.chipGroupCategories.removeAllViews()
        categories.forEach { cat ->
            val chip = Chip(this).apply {
                text = localizedCategory(cat)
                isCheckable = true
                isChecked = cat == selectedCategory
                setOnClickListener {
                    selectedCategory = cat
                    filterPrompts()
                    // #7 Skeleton handoff when changing prompt categories
                    HighCraftMotion.runSkeletonHandoff(binding.promptsSkeleton, binding.rvPrompts, 190L)
                }
            }
            binding.chipGroupCategories.addView(chip)
        }

        // #6 Search Expand toggle
        binding.btnSearchExpand.setOnClickListener {
            isSearchExpanded = true
            binding.btnSearchExpand.visibility = View.GONE
            HighCraftMotion.toggleSearchExpand(
                searchBox = binding.searchExpandBox,
                searchInput = binding.etSearchPrompts,
                titleGroup = binding.promptHeaderTitleGroup,
                addButton = binding.btnAddPrompt,
                expand = true
            )
        }
        binding.btnSearchClose.setOnClickListener {
            isSearchExpanded = false
            binding.etSearchPrompts.setText("")
            searchQuery = ""
            filterPrompts()
            HighCraftMotion.toggleSearchExpand(
                searchBox = binding.searchExpandBox,
                searchInput = binding.etSearchPrompts,
                titleGroup = binding.promptHeaderTitleGroup,
                addButton = binding.btnAddPrompt,
                expand = false
            )
            binding.btnSearchExpand.visibility = View.VISIBLE
        }

        binding.etSearchPrompts.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                filterPrompts()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.btnAddPrompt.setOnClickListener {
            showEditPromptDialog(null)
        }

        promptsAdapter = PromptsAdapter(
            items = prompts,
            categoryLabel = ::localizedCategory,
            onSend = { item ->
                injectTextIntoActiveWebView(item.body)
                binding.bottomNav.selectedItemId = R.id.nav_workspace
            },
            onCopy = { item ->
                copyToClipboard(item.body)
                toast(getString(R.string.copied_toast))
            },
            onEdit = { item -> showEditPromptDialog(item) },
            onDelete = { item ->
                prompts.removeAll { it.id == item.id }
                prefs.savePrompts(prompts)
                filterPrompts()
                toast(getString(R.string.prompt_deleted))
            },
            onLikeToggle = {
                // #10 Liquid heart state persisted
                prefs.savePrompts(prompts)
            }
        )

        binding.rvPrompts.layoutManager = LinearLayoutManager(this)
        binding.rvPrompts.adapter = promptsAdapter

        // #9 Velocity tilt on prompt cards scroll
        HighCraftMotion.attachVelocityTilt(binding.rvPrompts, maxDegrees = 5.5f)
        filterPrompts()
    }

    private fun filterPrompts() {
        val filtered = prompts.filter { item ->
            val matchesCat = selectedCategory == "All" || item.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchQuery.isEmpty() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.body.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesQuery
        }
        promptsAdapter.updateData(filtered)
        binding.tvEmptyPrompts.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun setupSupportTab() {
        binding.switchKeepAlive.isChecked = prefs.keepAliveEnabled
        binding.switchKeepAlive.setOnCheckedChangeListener { buttonView, isChecked ->
            // #2 Toggle squash on Keep-Alive switch
            HighCraftMotion.applyToggleSquash(buttonView)
            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    prefs.keepAliveEnabled = true
                    KeepAliveService.startOrUpdate(this)
                    toast(getString(R.string.keep_alive_running))
                }
            } else {
                prefs.keepAliveEnabled = false
                KeepAliveService.stop(this)
                toast(getString(R.string.keep_alive_stopped))
            }
        }

        val currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifBlank { "en" }
        binding.chipGroupLanguages.removeAllViews()
        languages.forEach { lang ->
            val chip = Chip(this).apply {
                text = lang.nativeLabel
                isCheckable = true
                isChecked = currentTag.startsWith(lang.code)
                setOnClickListener {
                    val locales = LocaleListCompat.forLanguageTags(lang.code)
                    AppCompatDelegate.setApplicationLocales(locales)
                }
            }
            binding.chipGroupLanguages.addView(chip)
        }

        // Rounded Telegram button background + #1 Magnetic + #5 Button to Progress
        val density = resources.displayMetrics.density
        val skyColor = ContextCompat.getColor(this, R.color.mm_sky)
        binding.btnJoinTelegram.background = GradientDrawable().apply {
            cornerRadius = 12f * density
            setColor(skyColor)
        }
        HighCraftMotion.attachMagnetic(binding.btnJoinTelegram, maxOffsetDp = 4f)
        binding.btnJoinTelegram.setOnClickListener {
            HighCraftMotion.morphButtonToProgress(
                button = binding.btnJoinTelegram,
                spinner = binding.telegramSpinner,
                doneLabel = "✓ Opened",
                originalLabel = getString(R.string.telegram_btn),
                originalBgColor = skyColor,
                durationMs = 700L
            ) {
                openExternalUrl(MultiMuseApp.TELEGRAM_COMMUNITY_URL, R.string.telegram_error)
            }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.originMenuOverlay.visibility == View.VISIBLE) {
                    HighCraftMotion.hideOriginAwarePopup(binding.originMenuOverlay, binding.originMenuCard)
                    return
                }
                if (isSearchExpanded) {
                    binding.btnSearchClose.performClick()
                    return
                }
                if (binding.bottomNav.selectedItemId != R.id.nav_workspace) {
                    binding.bottomNav.selectedItemId = R.id.nav_workspace
                    return
                }
                val activeWv = webViews[activeSlotId]
                if (activeWv != null && activeWv.canGoBack()) {
                    activeWv.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun switchToSlot(
        slotId: Int,
        openWorkspace: Boolean = false,
        showToast: Boolean = true,
        withSkeleton: Boolean = true
    ) {
        val targetSlot = slots.find { it.id == slotId } ?: return
        activeSlotId = targetSlot.id
        prefs.activeSlotId = targetSlot.id
        targetSlot.hasSession = true
        prefs.saveSlots(slots)

        binding.tvTopActiveSlot.text = targetSlot.name
        binding.webErrorOverlay.visibility = View.GONE

        val activeWv = getOrCreateWebView(targetSlot)
        webViews.forEach { (id, wv) ->
            wv.visibility = if (id == targetSlot.id) View.VISIBLE else View.GONE
        }
        // #7 Skeleton handoff when switching accounts
        if (withSkeleton) {
            HighCraftMotion.runSkeletonHandoff(binding.workspaceSkeleton, activeWv, 210L)
        } else {
            activeWv.alpha = 1f
        }

        refreshQuickChipStyles(animateGlide = withSkeleton)
        accountsAdapter.updateData(slots, activeSlotId)

        if (openWorkspace && binding.bottomNav.selectedItemId != R.id.nav_workspace) {
            binding.bottomNav.selectedItemId = R.id.nav_workspace
        }
        if (prefs.keepAliveEnabled) {
            KeepAliveService.startOrUpdate(this)
        }
        if (showToast) {
            toast(getString(R.string.switched_to, targetSlot.name))
        }
    }

    /** #8 Origin-aware quick switcher menu expanding directly from the active account pill */
    private fun toggleOriginAwareAccountMenu() {
        if (binding.originMenuOverlay.visibility == View.VISIBLE) {
            HighCraftMotion.hideOriginAwarePopup(binding.originMenuOverlay, binding.originMenuCard)
            return
        }
        val list = binding.originMenuList
        list.removeAllViews()
        val density = resources.displayMetrics.density

        slots.forEach { slot ->
            val isActive = slot.id == activeSlotId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                if (isActive) {
                    background = GradientDrawable().apply {
                        cornerRadius = 12f * density
                        setColor(ContextCompat.getColor(this@MainActivity, R.color.mm_surface_subtle))
                    }
                }
                setOnClickListener {
                    HighCraftMotion.hideOriginAwarePopup(binding.originMenuOverlay, binding.originMenuCard)
                    switchToSlot(slot.id, openWorkspace = true)
                }
            }

            val badge = TextView(this).apply {
                text = slot.id.toString()
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams((26 * density).toInt(), (26 * density).toInt())
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(try { Color.parseColor(slot.colorHex) } catch (_: Exception) { Color.BLACK })
                }
            }
            val label = TextView(this).apply {
                text = slot.name
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.mm_ink))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }
            val status = TextView(this).apply {
                text = when {
                    isActive -> getString(R.string.status_active)
                    slot.hasSession -> getString(R.string.status_ready)
                    else -> getString(R.string.status_standby)
                }
                textSize = 11f
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (isActive || slot.hasSession) R.color.mm_emerald_text else R.color.mm_ink_muted
                    )
                )
            }
            row.addView(badge)
            row.addView(label)
            row.addView(status)
            list.addView(row)
        }

        HighCraftMotion.showOriginAwarePopup(
            anchor = binding.btnActiveAccountPill,
            overlay = binding.originMenuOverlay,
            card = binding.originMenuCard
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebView(slot: AccountSlot): WebView {
        webViews[slot.id]?.let { return it }

        val webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.WHITE)
        }

        if (multiProfileSupported) {
            try {
                WebViewCompat.setProfile(webView, slot.profileName)
            } catch (_: Exception) {
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = userAgentString.replace("; wv", "")
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (slot.id != activeSlotId) return
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase()
                if (scheme == "https" || scheme == "http") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                flushAllCookies()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && slot.id == activeSlotId) {
                    binding.webErrorOverlay.visibility = View.VISIBLE
                }
            }
        }

        webView.loadUrl(slot.url)
        binding.webViewContainer.addView(webView)
        webViews[slot.id] = webView
        return webView
    }

    private fun flushAllCookies() {
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
    }

    private fun showEditSlotDialog(slot: AccountSlot) {
        val view = layoutInflater.inflate(R.layout.dialog_edit_slot, null)
        val etName = view.findViewById<TextInputEditText>(R.id.etSlotName)
        val etUrl = view.findViewById<TextInputEditText>(R.id.etSlotUrl)
        etName.setText(slot.name)
        etUrl.setText(slot.url)

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.edit_slot_title, slot.id))
            .setView(view)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val newName = etName.text?.toString()?.trim().orEmpty()
                val newUrl = etUrl.text?.toString()?.trim().orEmpty()
                if (!newUrl.startsWith("https://") && !newUrl.startsWith("http://")) {
                    toast(getString(R.string.invalid_url))
                    return@setPositiveButton
                }
                if (newName.isNotEmpty()) slot.name = newName
                val urlChanged = slot.url != newUrl
                slot.url = newUrl
                prefs.saveSlots(slots)
                refreshQuickChipStyles(animateGlide = false)
                accountsAdapter.updateData(slots, activeSlotId)
                if (slot.id == activeSlotId) {
                    binding.tvTopActiveSlot.text = slot.name
                }
                if (urlChanged) {
                    webViews[slot.id]?.loadUrl(slot.url)
                }
                toast(getString(R.string.slot_saved_msg))
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun clearSlotSessionDirect(slot: AccountSlot) {
        if (multiProfileSupported) {
            try {
                val profile = ProfileStore.getInstance().getProfile(slot.profileName)
                profile?.cookieManager?.removeAllCookies(null)
                profile?.webStorage?.deleteAllData()
            } catch (_: Exception) {
            }
        } else {
            CookieManager.getInstance().removeAllCookies(null)
        }
        webViews[slot.id]?.clearCache(true)
        webViews[slot.id]?.loadUrl(slot.url)
        slot.hasSession = (slot.id == activeSlotId)
        prefs.saveSlots(slots)
        accountsAdapter.updateData(slots, activeSlotId)
        toast(getString(R.string.slot_cleared_msg, slot.name))
    }

    private fun showEditPromptDialog(existing: PromptItem?) {
        val view = layoutInflater.inflate(R.layout.dialog_edit_prompt, null)
        val etTitle = view.findViewById<TextInputEditText>(R.id.etPromptTitle)
        val etBody = view.findViewById<TextInputEditText>(R.id.etPromptBody)
        val spinner = view.findViewById<Spinner>(R.id.spinnerCategory)

        val editableCats = categories.filter { it != "All" }
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            editableCats.map(::localizedCategory)
        )
        spinner.adapter = adapter

        if (existing != null) {
            etTitle.setText(existing.title)
            etBody.setText(existing.body)
            val idx = editableCats.indexOfFirst { it.equals(existing.category, ignoreCase = true) }
            if (idx >= 0) spinner.setSelection(idx)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.btn_add_prompt else R.string.btn_edit)
            .setView(view)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val title = etTitle.text?.toString()?.trim().orEmpty()
                val body = etBody.text?.toString()?.trim().orEmpty()
                val category = editableCats[spinner.selectedItemPosition]
                if (title.isEmpty() || body.isEmpty()) return@setPositiveButton

                if (existing == null) {
                    prompts.add(0, PromptItem(UUID.randomUUID().toString(), title, category, body, likes = 1, liked = true))
                } else {
                    existing.title = title
                    existing.body = body
                    existing.category = category
                }
                prefs.savePrompts(prompts)
                filterPrompts()
                toast(getString(R.string.prompt_saved))
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun launchVoiceShortcut() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt_hint, currentSlot().name))
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            showVoiceFallbackDialog()
        }
    }

    private fun showVoiceFallbackDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_voice_fallback, null)
        val etVoiceText = view.findViewById<TextInputEditText>(R.id.etVoiceText)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.voice_fallback_title)
            .setView(view)
            .setPositiveButton(R.string.btn_insert) { _, _ ->
                val text = etVoiceText.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    injectTextIntoActiveWebView(text)
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun injectTextIntoActiveWebView(text: String) {
        copyToClipboard(text)
        val slot = currentSlot()
        val wv = getOrCreateWebView(slot)
        val safeJson = JSONObject.quote(text)
        val script = """
            (function() {
                var val = $safeJson;
                var el = document.querySelector('textarea:not([disabled]), [contenteditable="true"], input[type="text"]:not([disabled])');
                if (!el) return false;
                el.focus();
                if (el.isContentEditable) {
                    el.innerText = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                } else {
                    el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }
                return true;
            })();
        """.trimIndent()
        wv.evaluateJavascript(script, null)
        toast(getString(R.string.voice_injected, slot.name))
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("MULTI Muse Prompt", text))
    }

    private fun openExternalUrl(url: String, errorRes: Int = R.string.web_error_title) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast(getString(errorRes))
        }
    }

    private fun localizedCategory(cat: String): String = when (cat) {
        "All" -> getString(R.string.cat_all)
        "Writing" -> getString(R.string.cat_writing)
        "Coding" -> getString(R.string.cat_coding)
        "Marketing" -> getString(R.string.cat_marketing)
        "Research" -> getString(R.string.cat_research)
        else -> cat
    }

    private fun currentSlot(): AccountSlot = slots.find { it.id == activeSlotId } ?: slots.first()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
