package com.sahl.recorder

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date

class MainActivity : Activity(), RecordingService.Listener {
    private enum class Tab { RECORD, LIBRARY }

    private var activeTab = Tab.RECORD
    private lateinit var p: SahlUi.Palette
    private var lastAppliedTheme = ""
    private var lastAppliedLang = ""
    private var lastAppliedNumerals = ""
    private var searchQuery = ""
    private var activeFilter = RecordingFilter.ALL
    private var allItems: List<RecordingItem> = emptyList()

    // Shared views
    private lateinit var contentFrame: FrameLayout
    private lateinit var recordPage: View
    private lateinit var libraryPage: View
    private lateinit var tabRecordBtn: LinearLayout
    private lateinit var tabLibraryBtn: LinearLayout
    private lateinit var tabRecordIcon: ImageView
    private lateinit var tabLibraryIcon: ImageView
    private lateinit var tabRecordLabel: TextView
    private lateinit var tabLibraryLabel: TextView
    private lateinit var qualityPill: TextView

    // Record screen views
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var timerText: TextView
    private lateinit var waveformView: LiveWaveformView
    private lateinit var activeMarksContainer: LinearLayout
    private lateinit var activeMarksTitle: TextView
    private lateinit var activeMarksRow: LinearLayout
    private lateinit var hintText: TextView
    private lateinit var primaryBtn: FrameLayout
    private lateinit var primaryBtnIcon: ImageView
    private lateinit var stopBtn: LinearLayout
    private lateinit var markBtn: LinearLayout

    // Library screen views
    private lateinit var filterRow: LinearLayout
    private lateinit var librarySummary: TextView
    private lateinit var libraryList: LinearLayout

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SahlUi.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastAppliedTheme = SahlUi.themePref(this)
        lastAppliedLang = SahlUi.langPref(this)
        lastAppliedNumerals = SahlUi.numeralStylePref(this).name
        SahlUi.edgeToEdge(this)
        buildUi()
        SahlUi.applySystemBarAppearance(this, p)
        SahlUi.applyFont(window)
        refreshLibrary()
    }

    override fun onResume() {
        super.onResume()
        val themeNow = SahlUi.themePref(this)
        val langNow = SahlUi.langPref(this)
        val numNow = SahlUi.numeralStylePref(this).name
        if (themeNow != lastAppliedTheme || langNow != lastAppliedLang || numNow != lastAppliedNumerals) {
            recreate()
            return
        }
        RecordingService.addListener(this)
        refreshQualityPill()
        refreshLibrary()
    }

    override fun onPause() {
        RecordingService.removeListener(this)
        super.onPause()
    }

    private fun buildUi() {
        p = SahlUi.palette(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.bg)
        }
        SahlUi.applyInsets(root)

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 12), SahlUi.dp(this@MainActivity, 10))
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(SahlUi.label(this, getString(R.string.app_name), p, 22f, bold = true))
        header.addView(titleCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        qualityPill = TextView(this).apply {
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.green)
            setPadding(SahlUi.dp(this@MainActivity, 12), SahlUi.dp(this@MainActivity, 6), SahlUi.dp(this@MainActivity, 12), SahlUi.dp(this@MainActivity, 6))
            val r = SahlUi.dp(this@MainActivity, 14)
            background = SahlUi.ripple(SahlUi.shape(p.greenSoft, r, SahlUi.dp(this@MainActivity, 1), p.greenBorder), p.green, r)
            setOnClickListener { showQualityPicker() }
        }
        refreshQualityPill()
        header.addView(qualityPill, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginEnd = SahlUi.dp(this@MainActivity, 6)
        })

        header.addView(
            SahlUi.iconButton(this, R.drawable.ic_settings, getString(R.string.settings), p, tint = p.ink) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        )
        root.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // Main content area
        contentFrame = FrameLayout(this)
        recordPage = buildRecordPage()
        libraryPage = buildLibraryPage()
        contentFrame.addView(recordPage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        contentFrame.addView(libraryPage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(contentFrame, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // Bottom segmented tab bar
        root.addView(buildBottomNav(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(root)
        switchTab(activeTab)
    }

    private fun buildRecordPage(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(SahlUi.dp(this@MainActivity, 20), SahlUi.dp(this@MainActivity, 12), SahlUi.dp(this@MainActivity, 20), SahlUi.dp(this@MainActivity, 16))
        }

        // Status pill
        val statusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 7), SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 7))
            background = SahlUi.shape(p.surface, SahlUi.dp(this@MainActivity, 20), SahlUi.dp(this@MainActivity, 1), p.ring)
        }
        statusDot = View(this).apply {
            background = SahlUi.oval(p.muted)
        }
        statusPill.addView(statusDot, LinearLayout.LayoutParams(SahlUi.dp(this, 9), SahlUi.dp(this, 9)).apply {
            marginEnd = SahlUi.dp(this@MainActivity, 8)
        })
        statusText = SahlUi.label(this, getString(R.string.status_ready), p, 13.5f, bold = true, color = p.muted)
        statusPill.addView(statusText)
        page.addView(statusPill, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@MainActivity, 8)
        })

        // Timer display
        timerText = TextView(this).apply {
            text = TimeFormatter.formatDuration(0L, SahlUi.numeralStylePref(this@MainActivity))
            textSize = 54f
            setTextColor(p.ink)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            letterSpacing = 0.03f
        }
        page.addView(timerText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@MainActivity, 18)
            bottomMargin = SahlUi.dp(this@MainActivity, 16)
        })

        // Waveform card
        val waveCard = FrameLayout(this).apply {
            setPadding(SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 18))
            background = SahlUi.shape(p.surface, SahlUi.dp(this@MainActivity, 22), SahlUi.dp(this@MainActivity, 1), p.ring)
        }
        waveformView = LiveWaveformView(this).apply { applyPalette(p) }
        waveCard.addView(waveformView, FrameLayout.LayoutParams(MATCH_PARENT, SahlUi.dp(this, 136)))
        page.addView(waveCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // Active recording bookmarks strip
        activeMarksContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        activeMarksTitle = SahlUi.label(this, "", p, 12.5f, bold = true, color = p.green).apply {
            setPadding(SahlUi.dp(this@MainActivity, 4), 0, SahlUi.dp(this@MainActivity, 4), SahlUi.dp(this@MainActivity, 6))
        }
        activeMarksContainer.addView(activeMarksTitle)
        val marksScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        activeMarksRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        marksScroll.addView(activeMarksRow)
        activeMarksContainer.addView(marksScroll)
        page.addView(activeMarksContainer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@MainActivity, 16)
        })

        // Spacer
        page.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        hintText = SahlUi.label(this, getString(R.string.record_hint), p, 13.5f, color = p.muted).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        page.addView(hintText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@MainActivity, 18)
        })

        // Control row: [Mark] [Primary Record/Pause/Resume] [Stop]
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        markBtn = buildSideActionButton(R.drawable.ic_bookmark, getString(R.string.action_mark), accent = true) {
            handleMarkTap()
        }
        markBtn.alpha = 0.35f
        markBtn.isEnabled = false
        controls.addView(markBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        primaryBtn = FrameLayout(this).apply {
            val sz = SahlUi.dp(this@MainActivity, 82)
            background = SahlUi.ripple(SahlUi.oval(p.primaryFill), p.onPrimary, sz / 2)
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.action_record)
            setOnClickListener { handlePrimaryTap() }
            primaryBtnIcon = ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_mic)
                imageTintList = ColorStateList.valueOf(p.onPrimary)
            }
            addView(primaryBtnIcon, FrameLayout.LayoutParams(SahlUi.dp(this@MainActivity, 36), SahlUi.dp(this@MainActivity, 36), Gravity.CENTER))
        }
        controls.addView(primaryBtn, LinearLayout.LayoutParams(SahlUi.dp(this, 82), SahlUi.dp(this, 82)).apply {
            marginStart = SahlUi.dp(this@MainActivity, 28)
            marginEnd = SahlUi.dp(this@MainActivity, 28)
        })

        stopBtn = buildSideActionButton(R.drawable.ic_stop, getString(R.string.action_stop), accent = false) {
            RecordingService.stop(this)
        }
        stopBtn.alpha = 0.35f
        stopBtn.isEnabled = false
        controls.addView(stopBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        page.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@MainActivity, 14)
        })

        return page
    }

    private fun buildSideActionButton(iconRes: Int, labelText: String, accent: Boolean, onClick: () -> Unit): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val circle = FrameLayout(this).apply {
            val sz = SahlUi.dp(this@MainActivity, 54)
            background = SahlUi.ripple(
                SahlUi.oval(
                    if (accent) p.greenSoft else p.redSoft,
                    SahlUi.dp(this@MainActivity, 1),
                    if (accent) p.greenBorder else 0x55E05A5A,
                ),
                if (accent) p.green else p.red,
                sz / 2,
            )
            addView(SahlUi.icon(this@MainActivity, iconRes, if (accent) p.green else p.red, 22), FrameLayout.LayoutParams(SahlUi.dp(this@MainActivity, 22), SahlUi.dp(this@MainActivity, 22), Gravity.CENTER))
        }
        col.addView(circle, LinearLayout.LayoutParams(SahlUi.dp(this, 54), SahlUi.dp(this, 54)))
        col.addView(SahlUi.label(this, labelText, p, 12f, bold = true, color = p.muted).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@MainActivity, 6)
        })
        return col
    }

    private fun buildLibraryPage(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@MainActivity, 16), SahlUi.dp(this@MainActivity, 6), SahlUi.dp(this@MainActivity, 16), 0)
        }

        // Search input box
        val searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 4), SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 4))
            background = SahlUi.shape(p.surface, SahlUi.dp(this@MainActivity, 16), SahlUi.dp(this@MainActivity, 1), p.ring)
        }
        searchBox.addView(SahlUi.icon(this, R.drawable.ic_search, p.muted, 20))
        val searchInput = EditText(this).apply {
            hint = getString(R.string.library_search_hint)
            setTextColor(p.ink)
            setHintTextColor(p.muted)
            textSize = 14.5f
            isSingleLine = true
            background = null
            setPadding(SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString().orEmpty()
                    renderLibraryList()
                }
            })
        }
        searchBox.addView(searchInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        page.addView(searchBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@MainActivity, 10)
        })

        // Filter chips row: All, Starred, Work, Meetings, Personal
        val filterScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        filterScroll.addView(filterRow)
        page.addView(filterScroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@MainActivity, 10)
        })
        renderFilterChips()

        librarySummary = SahlUi.label(this, "", p, 12.5f, bold = true, color = p.muted).apply {
            setPadding(SahlUi.dp(this@MainActivity, 4), 0, SahlUi.dp(this@MainActivity, 4), SahlUi.dp(this@MainActivity, 8))
        }
        page.addView(librarySummary, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        libraryList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, SahlUi.dp(this@MainActivity, 20))
        }
        scroll.addView(libraryList)
        page.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        return page
    }

    private fun buildBottomNav(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(SahlUi.dp(this@MainActivity, 16), SahlUi.dp(this@MainActivity, 8), SahlUi.dp(this@MainActivity, 16), SahlUi.dp(this@MainActivity, 12))
            background = SahlUi.shape(p.surface, 0)
        }
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(View(this).apply { setBackgroundColor(p.ring) }, LinearLayout.LayoutParams(MATCH_PARENT, SahlUi.dp(this, 1)))

        val r = SahlUi.dp(this, 18)
        tabRecordBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 10))
            background = SahlUi.ripple(null, p.green, r)
            setOnClickListener { switchTab(Tab.RECORD) }
            tabRecordIcon = SahlUi.icon(this@MainActivity, R.drawable.ic_mic, p.green, 20)
            tabRecordLabel = SahlUi.label(this@MainActivity, getString(R.string.tab_record), p, 14f, bold = true, color = p.green)
            addView(tabRecordIcon)
            addView(tabRecordLabel, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = SahlUi.dp(this@MainActivity, 8) })
        }
        tabLibraryBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 10), SahlUi.dp(this@MainActivity, 18), SahlUi.dp(this@MainActivity, 10))
            background = SahlUi.ripple(null, p.green, r)
            setOnClickListener { switchTab(Tab.LIBRARY) }
            tabLibraryIcon = SahlUi.icon(this@MainActivity, R.drawable.ic_library, p.muted, 20)
            tabLibraryLabel = SahlUi.label(this@MainActivity, getString(R.string.tab_library), p, 14f, bold = true, color = p.muted)
            addView(tabLibraryIcon)
            addView(tabLibraryLabel, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = SahlUi.dp(this@MainActivity, 8) })
        }
        bar.addView(tabRecordBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = SahlUi.dp(this@MainActivity, 6) })
        bar.addView(tabLibraryBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = SahlUi.dp(this@MainActivity, 6) })
        wrapper.addView(bar)
        return wrapper
    }

    private fun switchTab(tab: Tab) {
        activeTab = tab
        recordPage.visibility = if (tab == Tab.RECORD) View.VISIBLE else View.GONE
        libraryPage.visibility = if (tab == Tab.LIBRARY) View.VISIBLE else View.GONE
        val r = SahlUi.dp(this, 18)

        val recActive = tab == Tab.RECORD
        tabRecordBtn.background = SahlUi.ripple(if (recActive) SahlUi.shape(p.greenSoft, r) else null, p.green, r)
        tabRecordIcon.imageTintList = ColorStateList.valueOf(if (recActive) p.green else p.muted)
        tabRecordLabel.setTextColor(if (recActive) p.green else p.muted)

        val libActive = tab == Tab.LIBRARY
        tabLibraryBtn.background = SahlUi.ripple(if (libActive) SahlUi.shape(p.greenSoft, r) else null, p.green, r)
        tabLibraryIcon.imageTintList = ColorStateList.valueOf(if (libActive) p.green else p.muted)
        tabLibraryLabel.setTextColor(if (libActive) p.green else p.muted)

        if (libActive) refreshLibrary()
    }

    private fun refreshQualityPill() {
        val q = SahlUi.qualityPref(this)
        val style = SahlUi.numeralStylePref(this)
        qualityPill.text = getString(R.string.bitrate_kbps, NumeralFormatter.format(q.kbps, style))
    }

    private fun showQualityPicker() {
        if (RecordingService.currentSnapshot.state != RecordingService.State.IDLE) return
        val current = SahlUi.qualityPref(this)
        SahlUi.showOptionsSheet(
            activity = this,
            title = getString(R.string.setting_quality),
            options = listOf(
                SahlUi.SheetOption(
                    label = getString(R.string.quality_high),
                    subtitle = getString(R.string.quality_high_desc),
                    selected = current == RecordingQuality.HIGH,
                ) {
                    SahlUi.setQualityPref(this, RecordingQuality.HIGH)
                    refreshQualityPill()
                },
                SahlUi.SheetOption(
                    label = getString(R.string.quality_standard),
                    subtitle = getString(R.string.quality_standard_desc),
                    selected = current == RecordingQuality.STANDARD,
                ) {
                    SahlUi.setQualityPref(this, RecordingQuality.STANDARD)
                    refreshQualityPill()
                },
            ),
        )
    }

    private fun handlePrimaryTap() {
        primaryBtn.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        when (RecordingService.currentSnapshot.state) {
            RecordingService.State.IDLE -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    showMicPermissionSheet()
                    return
                }
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                }
                waveformView.reset()
                RecordingService.start(this, SahlUi.qualityPref(this))
            }
            RecordingService.State.RECORDING, RecordingService.State.PAUSED -> {
                RecordingService.pauseOrResume(this)
            }
        }
    }

    private fun handleMarkTap() {
        if (RecordingService.currentSnapshot.state == RecordingService.State.IDLE) return
        markBtn.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        val elapsedStr = TimeFormatter.formatBookmark(RecordingService.currentSnapshot.elapsedMs, SahlUi.numeralStylePref(this))
        RecordingService.mark(this, null)
        SahlUi.toast(contentFrame, getString(R.string.bookmark_added, elapsedStr))
    }

    private fun showMicPermissionSheet() {
        SahlUi.showSheet(
            activity = this,
            title = getString(R.string.perm_mic_title),
            body = getString(R.string.perm_mic_body),
            actions = listOf(
                SahlUi.SheetAction(getString(R.string.cancel)),
                SahlUi.SheetAction(getString(R.string.perm_mic_grant), primary = true) {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
                },
            ),
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                waveformView.reset()
                RecordingService.start(this, SahlUi.qualityPref(this))
            } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                SahlUi.showSheet(
                    activity = this,
                    title = getString(R.string.perm_mic_title),
                    body = getString(R.string.perm_mic_body),
                    actions = listOf(
                        SahlUi.SheetAction(getString(R.string.cancel)),
                        SahlUi.SheetAction(getString(R.string.perm_mic_settings), primary = true) {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                        },
                    ),
                )
            }
        }
    }

    override fun onSnapshot(snapshot: RecordingService.Snapshot) {
        val style = SahlUi.numeralStylePref(this)
        timerText.text = TimeFormatter.formatDuration(snapshot.elapsedMs, style)

        val btnSz = SahlUi.dp(this, 82)
        when (snapshot.state) {
            RecordingService.State.IDLE -> {
                statusDot.background = SahlUi.oval(p.muted)
                statusText.text = getString(R.string.status_ready)
                statusText.setTextColor(p.muted)
                primaryBtn.background = SahlUi.ripple(SahlUi.oval(p.primaryFill), p.onPrimary, btnSz / 2)
                primaryBtnIcon.setImageResource(R.drawable.ic_mic)
                primaryBtn.contentDescription = getString(R.string.action_record)
                markBtn.isEnabled = false
                markBtn.alpha = 0.35f
                stopBtn.isEnabled = false
                stopBtn.alpha = 0.35f
                hintText.visibility = View.VISIBLE
                waveformView.setState(isRecording = false, isPaused = false)
                activeMarksContainer.visibility = View.GONE
            }
            RecordingService.State.RECORDING -> {
                statusDot.background = SahlUi.oval(p.red)
                statusText.text = getString(R.string.status_recording)
                statusText.setTextColor(p.red)
                primaryBtn.background = SahlUi.ripple(SahlUi.oval(p.red), Color.WHITE, btnSz / 2)
                primaryBtnIcon.setImageResource(R.drawable.ic_pause)
                primaryBtn.contentDescription = getString(R.string.action_pause)
                markBtn.isEnabled = true
                markBtn.alpha = 1f
                stopBtn.isEnabled = true
                stopBtn.alpha = 1f
                hintText.visibility = View.INVISIBLE
                waveformView.setState(isRecording = true, isPaused = false)
                if (snapshot.amplitude > 0f) waveformView.pushAmplitude(snapshot.amplitude)
                renderActiveMarks(snapshot.bookmarks, style)
            }
            RecordingService.State.PAUSED -> {
                statusDot.background = SahlUi.oval(p.gold)
                statusText.text = getString(R.string.status_paused)
                statusText.setTextColor(p.gold)
                primaryBtn.background = SahlUi.ripple(SahlUi.oval(p.primaryFill), p.onPrimary, btnSz / 2)
                primaryBtnIcon.setImageResource(R.drawable.ic_play)
                primaryBtn.contentDescription = getString(R.string.action_resume)
                markBtn.isEnabled = true
                markBtn.alpha = 1f
                stopBtn.isEnabled = true
                stopBtn.alpha = 1f
                hintText.visibility = View.INVISIBLE
                waveformView.setState(isRecording = false, isPaused = true)
                renderActiveMarks(snapshot.bookmarks, style)
            }
        }
    }

    private fun renderActiveMarks(marks: List<RecordingBookmark>, style: NumeralStyle) {
        if (marks.isEmpty()) {
            activeMarksContainer.visibility = View.GONE
            return
        }
        activeMarksContainer.visibility = View.VISIBLE
        activeMarksTitle.text = getString(R.string.active_bookmarks, NumeralFormatter.format(marks.size, style))
        activeMarksRow.removeAllViews()
        for (m in marks) {
            val chip = SahlUi.badge(this, "${TimeFormatter.formatBookmark(m.positionMs, style)} · ${m.label}", p, accent = true)
            activeMarksRow.addView(chip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = SahlUi.dp(this@MainActivity, 8)
            })
        }
    }

    override fun onRecordingSaved(fileName: String) {
        SahlUi.toast(contentFrame, getString(R.string.recording_saved))
        waveformView.reset()
        refreshLibrary()
    }

    override fun onRecordingError(message: String) {
        SahlUi.toast(contentFrame, message)
        waveformView.reset()
    }

    private fun renderFilterChips() {
        filterRow.removeAllViews()
        val chips = listOf(
            Triple(RecordingFilter.ALL, R.string.filter_all, 0),
            Triple(RecordingFilter.STARRED, R.string.filter_starred, R.drawable.ic_star),
            Triple(RecordingFilter.WORK, R.string.category_work, 0),
            Triple(RecordingFilter.MEETINGS, R.string.category_meetings, 0),
            Triple(RecordingFilter.PERSONAL, R.string.category_personal, 0),
        )
        chips.forEachIndexed { idx, (filter, labelRes, iconRes) ->
            val chip = SahlUi.chip(
                ctx = this,
                text = getString(labelRes),
                p = p,
                selected = activeFilter == filter,
                iconRes = iconRes,
            ) {
                activeFilter = filter
                renderFilterChips()
                renderLibraryList()
            }
            filterRow.addView(chip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                if (idx > 0) marginStart = SahlUi.dp(this@MainActivity, 8)
            })
        }
    }

    private fun refreshLibrary() {
        allItems = RecordingStore.listRecordings(this)
        renderLibraryList()
    }

    private fun renderLibraryList() {
        libraryList.removeAllViews()
        val style = SahlUi.numeralStylePref(this)
        val arabic = SahlUi.isArabic(this)
        val totalBytes = allItems.sumOf { it.sizeBytes }
        librarySummary.text = when {
            allItems.isEmpty() -> ""
            allItems.size == 1 -> getString(R.string.library_summary_one, FileSizeFormatter.format(totalBytes, arabic, style))
            else -> getString(
                R.string.library_summary,
                NumeralFormatter.format(allItems.size, style),
                FileSizeFormatter.format(totalBytes, arabic, style),
            )
        }

        val filtered = SearchFilter.filter(allItems, searchQuery, activeFilter)
        if (filtered.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(SahlUi.dp(this@MainActivity, 28), SahlUi.dp(this@MainActivity, 56), SahlUi.dp(this@MainActivity, 28), SahlUi.dp(this@MainActivity, 40))
            }
            empty.addView(SahlUi.icon(this, R.drawable.ic_mic, p.muted, 44).apply { alpha = 0.45f })
            empty.addView(
                SahlUi.label(
                    this,
                    getString(if (allItems.isEmpty()) R.string.library_empty_title else R.string.library_no_results),
                    p,
                    16.5f,
                    bold = true,
                ).apply {
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@MainActivity, 14) },
            )
            if (allItems.isEmpty()) {
                empty.addView(
                    SahlUi.label(this, getString(R.string.library_empty_body), p, 13.5f, color = p.muted).apply {
                        gravity = Gravity.CENTER
                        textAlignment = View.TEXT_ALIGNMENT_CENTER
                    },
                    LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@MainActivity, 6) },
                )
            }
            libraryList.addView(empty)
            return
        }

        val dateFmt = SimpleDateFormat("dd MMM yyyy · HH:mm", resources.configuration.locales[0])
        for (item in filtered) {
            val r = SahlUi.dp(this, 18)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 12), SahlUi.dp(this@MainActivity, 8), SahlUi.dp(this@MainActivity, 12))
                background = SahlUi.ripple(SahlUi.shape(p.surface, r, SahlUi.dp(this@MainActivity, 1), p.ring), p.green, r)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_FILE_NAME, item.meta.fileName))
                }
            }

            // Play circle
            val playCircle = FrameLayout(this).apply {
                background = SahlUi.oval(p.greenSoft, SahlUi.dp(this@MainActivity, 1), p.greenBorder)
                addView(SahlUi.icon(this@MainActivity, R.drawable.ic_play, p.green, 22), FrameLayout.LayoutParams(SahlUi.dp(this@MainActivity, 22), SahlUi.dp(this@MainActivity, 22), Gravity.CENTER))
            }
            card.addView(playCircle, LinearLayout.LayoutParams(SahlUi.dp(this, 44), SahlUi.dp(this, 44)).apply {
                marginEnd = SahlUi.dp(this@MainActivity, 12)
            })

            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(SahlUi.label(this, item.meta.title, p, 15.5f, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val dateStr = NumeralFormatter.format(dateFmt.format(Date(item.meta.createdAtMs)), style)
            val sizeStr = FileSizeFormatter.format(item.sizeBytes, arabic, style)
            col.addView(SahlUi.label(this, "$dateStr · $sizeStr", p, 12f, color = p.muted).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@MainActivity, 2) })

            val badges = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            badges.addView(SahlUi.badge(this, TimeFormatter.formatDuration(item.meta.durationMs, style), p, accent = true))
            val catLabel = SahlUi.categoryLabel(this, item.meta.category)
            if (catLabel != null) {
                badges.addView(
                    SahlUi.badge(this, catLabel, p),
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = SahlUi.dp(this@MainActivity, 6) },
                )
            } else {
                badges.addView(
                    SahlUi.badge(this, getString(R.string.bitrate_kbps, NumeralFormatter.format(BitrateHelper.toKbps(item.meta.bitrateBps), style)), p),
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = SahlUi.dp(this@MainActivity, 6) },
                )
            }
            if (item.meta.bookmarks.isNotEmpty()) {
                val markLabel = if (item.meta.bookmarks.size == 1) {
                    getString(R.string.marks_count_one)
                } else {
                    getString(R.string.marks_count, NumeralFormatter.format(item.meta.bookmarks.size, style))
                }
                badges.addView(
                    SahlUi.badge(this, markLabel, p, accent = true),
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = SahlUi.dp(this@MainActivity, 6) },
                )
            }
            if (item.meta.note.isNotBlank()) {
                badges.addView(
                    SahlUi.icon(this, R.drawable.ic_note, p.gold, 14),
                    LinearLayout.LayoutParams(SahlUi.dp(this@MainActivity, 14), SahlUi.dp(this@MainActivity, 14)).apply {
                        marginStart = SahlUi.dp(this@MainActivity, 6)
                        gravity = Gravity.CENTER_VERTICAL
                    },
                )
            }
            col.addView(badges, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@MainActivity, 6) })
            card.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

            card.addView(
                SahlUi.iconButton(
                    this,
                    if (item.meta.starred) R.drawable.ic_star else R.drawable.ic_star_outline,
                    getString(if (item.meta.starred) R.string.action_unstar else R.string.action_star),
                    p,
                    tint = if (item.meta.starred) p.gold else p.muted,
                    sizeDp = 36,
                ) {
                    RecordingStore.toggleStarred(this, item.meta.fileName)
                    refreshLibrary()
                }
            )
            card.addView(
                SahlUi.iconButton(this, R.drawable.ic_more, getString(R.string.more), p, tint = p.muted, sizeDp = 38) {
                    showItemActions(item)
                }
            )

            libraryList.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = SahlUi.dp(this@MainActivity, 10)
            })
        }
    }

    private fun showItemActions(item: RecordingItem) {
        SahlUi.showOptionsSheet(
            activity = this,
            title = item.meta.title,
            options = listOf(
                SahlUi.SheetOption(getString(R.string.play), iconRes = R.drawable.ic_play) {
                    startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_FILE_NAME, item.meta.fileName))
                },
                SahlUi.SheetOption(getString(R.string.trim_action), iconRes = R.drawable.ic_trim) {
                    startActivity(Intent(this, TrimActivity::class.java).putExtra(TrimActivity.EXTRA_FILE_NAME, item.meta.fileName))
                },
                SahlUi.SheetOption(getString(R.string.send_to_sahlnotes), iconRes = R.drawable.ic_notes_send, tint = p.green) {
                    SahlUi.shareToSahlNotes(this, item)
                },
                SahlUi.SheetOption(getString(R.string.share), iconRes = R.drawable.ic_share) {
                    shareRecording(item)
                },
                SahlUi.SheetOption(getString(R.string.category_choose), iconRes = R.drawable.ic_library) {
                    showCategorySheet(item)
                },
                SahlUi.SheetOption(
                    getString(if (item.meta.starred) R.string.action_unstar else R.string.action_star),
                    iconRes = if (item.meta.starred) R.drawable.ic_star else R.drawable.ic_star_outline,
                    tint = if (item.meta.starred) p.gold else null,
                ) {
                    RecordingStore.toggleStarred(this, item.meta.fileName)
                    refreshLibrary()
                },
                SahlUi.SheetOption(getString(R.string.rename), iconRes = R.drawable.ic_edit) {
                    SahlUi.showInputSheet(
                        activity = this,
                        title = getString(R.string.rename_title),
                        hint = getString(R.string.rename_hint),
                        initialText = item.meta.title,
                        confirmLabel = getString(R.string.save),
                    ) { newTitle ->
                        RecordingStore.rename(this, item.meta.fileName, newTitle)
                        refreshLibrary()
                    }
                },
                SahlUi.SheetOption(getString(R.string.delete), iconRes = R.drawable.ic_delete, tint = p.red) {
                    SahlUi.showSheet(
                        activity = this,
                        title = getString(R.string.delete_title),
                        body = getString(R.string.delete_body, item.meta.title),
                        actions = listOf(
                            SahlUi.SheetAction(getString(R.string.cancel)),
                            SahlUi.SheetAction(getString(R.string.delete), primary = true, danger = true) {
                                RecordingStore.delete(this, item.meta.fileName)
                                SahlUi.toast(contentFrame, getString(R.string.deleted_toast))
                                refreshLibrary()
                            },
                        ),
                    )
                },
            ),
        )
    }

    private fun showCategorySheet(item: RecordingItem) {
        val current = item.meta.category
        SahlUi.showOptionsSheet(
            activity = this,
            title = getString(R.string.category_choose),
            options = listOf(
                SahlUi.SheetOption(getString(R.string.category_none), selected = current == RecordingCategory.NONE) {
                    RecordingStore.updateCategory(this, item.meta.fileName, RecordingCategory.NONE); refreshLibrary()
                },
                SahlUi.SheetOption(getString(R.string.category_work), selected = current == RecordingCategory.WORK) {
                    RecordingStore.updateCategory(this, item.meta.fileName, RecordingCategory.WORK); refreshLibrary()
                },
                SahlUi.SheetOption(getString(R.string.category_meetings), selected = current == RecordingCategory.MEETINGS) {
                    RecordingStore.updateCategory(this, item.meta.fileName, RecordingCategory.MEETINGS); refreshLibrary()
                },
                SahlUi.SheetOption(getString(R.string.category_personal), selected = current == RecordingCategory.PERSONAL) {
                    RecordingStore.updateCategory(this, item.meta.fileName, RecordingCategory.PERSONAL); refreshLibrary()
                },
            ),
        )
    }

    private fun shareRecording(item: RecordingItem) {
        val uri = RecordingFileProvider.uriFor(packageName, item.meta.fileName)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, item.meta.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_chooser)))
    }

    companion object {
        private const val REQ_MIC = 201
        private const val REQ_NOTIF = 202
    }
}
