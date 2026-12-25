package com.sahl.recorder

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SettingsActivity : Activity() {
    private lateinit var p: SahlUi.Palette
    private lateinit var content: LinearLayout

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SahlUi.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SahlUi.edgeToEdge(this)
        buildUi()
        SahlUi.applySystemBarAppearance(this, p)
        SahlUi.applyFont(window)
    }

    private fun buildUi() {
        p = SahlUi.palette(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.bg)
        }
        SahlUi.applyInsets(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@SettingsActivity, 8), SahlUi.dp(this@SettingsActivity, 10), SahlUi.dp(this@SettingsActivity, 16), SahlUi.dp(this@SettingsActivity, 6))
        }
        header.addView(SahlUi.iconButton(this, R.drawable.ic_back, getString(R.string.back), p) { finish() })
        header.addView(SahlUi.label(this, getString(R.string.settings), p, 20f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = SahlUi.dp(this@SettingsActivity, 6)
        })
        root.addView(header)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@SettingsActivity, 18), SahlUi.dp(this@SettingsActivity, 8), SahlUi.dp(this@SettingsActivity, 18), SahlUi.dp(this@SettingsActivity, 28))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        populate()
    }

    private fun populate() {
        content.removeAllViews()
        val style = SahlUi.numeralStylePref(this)

        // Recording section
        addSectionTitle(getString(R.string.section_recording))
        val q = SahlUi.qualityPref(this)
        addRow(
            title = getString(R.string.setting_quality),
            value = getString(if (q == RecordingQuality.HIGH) R.string.quality_high_desc else R.string.quality_standard_desc),
        ) {
            SahlUi.showOptionsSheet(
                activity = this,
                title = getString(R.string.setting_quality),
                options = listOf(
                    SahlUi.SheetOption(getString(R.string.quality_high), getString(R.string.quality_high_desc), selected = q == RecordingQuality.HIGH) {
                        SahlUi.setQualityPref(this, RecordingQuality.HIGH)
                        populate()
                    },
                    SahlUi.SheetOption(getString(R.string.quality_standard), getString(R.string.quality_standard_desc), selected = q == RecordingQuality.STANDARD) {
                        SahlUi.setQualityPref(this, RecordingQuality.STANDARD)
                        populate()
                    },
                ),
            )
        }
        addToggleRow(
            title = getString(R.string.setting_audio_enhance),
            subtitle = getString(
                if (AudioEnhancement.isAnyAvailable()) R.string.setting_audio_enhance_desc
                else R.string.setting_audio_enhance_unavailable
            ),
            checked = SahlUi.enhancePref(this),
        ) { checked ->
            SahlUi.setEnhancePref(this, checked)
        }
        addToggleRow(
            title = getString(R.string.skip_silence),
            subtitle = getString(R.string.setting_skip_silence_desc),
            checked = SahlUi.skipSilencePref(this),
        ) { checked ->
            SahlUi.setSkipSilencePref(this, checked)
        }

        // Appearance & Language
        addSectionTitle(getString(R.string.section_appearance))
        addRow(
            title = getString(R.string.setting_numerals),
            value = getString(if (style == NumeralStyle.ARABIC_INDIC) R.string.numerals_arabic else R.string.numerals_western),
        ) {
            SahlUi.showOptionsSheet(
                activity = this,
                title = getString(R.string.setting_numerals),
                options = listOf(
                    SahlUi.SheetOption(getString(R.string.numerals_western), selected = style == NumeralStyle.WESTERN) {
                        SahlUi.setNumeralStylePref(this, NumeralStyle.WESTERN)
                        populate()
                    },
                    SahlUi.SheetOption(getString(R.string.numerals_arabic), selected = style == NumeralStyle.ARABIC_INDIC) {
                        SahlUi.setNumeralStylePref(this, NumeralStyle.ARABIC_INDIC)
                        populate()
                    },
                ),
            )
        }

        val lang = SahlUi.langPref(this)
        addRow(
            title = getString(R.string.setting_language),
            value = when (lang) {
                "en" -> getString(R.string.lang_en)
                "ar" -> getString(R.string.lang_ar)
                else -> getString(R.string.lang_system)
            },
        ) {
            SahlUi.showOptionsSheet(
                activity = this,
                title = getString(R.string.setting_language),
                options = listOf(
                    SahlUi.SheetOption(getString(R.string.lang_system), selected = lang == "system") {
                        SahlUi.setLangPref(this, "system"); recreate()
                    },
                    SahlUi.SheetOption(getString(R.string.lang_en), selected = lang == "en") {
                        SahlUi.setLangPref(this, "en"); recreate()
                    },
                    SahlUi.SheetOption(getString(R.string.lang_ar), selected = lang == "ar") {
                        SahlUi.setLangPref(this, "ar"); recreate()
                    },
                ),
            )
        }

        val theme = SahlUi.themePref(this)
        addRow(
            title = getString(R.string.setting_theme),
            value = when (theme) {
                "light" -> getString(R.string.theme_light)
                "system" -> getString(R.string.theme_system)
                else -> getString(R.string.theme_dark)
            },
        ) {
            SahlUi.showOptionsSheet(
                activity = this,
                title = getString(R.string.setting_theme),
                options = listOf(
                    SahlUi.SheetOption(getString(R.string.theme_dark), selected = theme == "dark") {
                        SahlUi.setThemePref(this, "dark"); recreate()
                    },
                    SahlUi.SheetOption(getString(R.string.theme_system), selected = theme == "system") {
                        SahlUi.setThemePref(this, "system"); recreate()
                    },
                    SahlUi.SheetOption(getString(R.string.theme_light), selected = theme == "light") {
                        SahlUi.setThemePref(this, "light"); recreate()
                    },
                ),
            )
        }

        // Updates section
        addSectionTitle(getString(R.string.section_updates))
        addToggleRow(
            title = getString(R.string.setting_auto_update),
            checked = Updater.automatic(this),
        ) { checked ->
            Updater.setAutomatic(this, checked)
        }
        addRow(
            title = getString(R.string.setting_check_now),
            value = getString(R.string.version_label, BuildConfig.VERSION_NAME),
        ) { checkForUpdate() }

        // Footer
        content.addView(
            SahlUi.label(this, getString(R.string.version_label, BuildConfig.VERSION_NAME), p, 13f, bold = true, color = p.green).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@SettingsActivity, 28) },
        )
        content.addView(
            SahlUi.label(this, getString(R.string.offline_note), p, 12f, color = p.muted).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = SahlUi.dp(this@SettingsActivity, 4) },
        )
    }

    private fun addSectionTitle(text: String) {
        content.addView(
            SahlUi.label(this, text, p, 12.5f, bold = true, color = p.green),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = SahlUi.dp(this@SettingsActivity, 16)
                bottomMargin = SahlUi.dp(this@SettingsActivity, 8)
                marginStart = SahlUi.dp(this@SettingsActivity, 4)
            },
        )
    }

    private fun addRow(title: String, value: String, onClick: () -> Unit) {
        val r = SahlUi.dp(this, 16)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(SahlUi.dp(this@SettingsActivity, 16), SahlUi.dp(this@SettingsActivity, 14), SahlUi.dp(this@SettingsActivity, 16), SahlUi.dp(this@SettingsActivity, 14))
            background = SahlUi.ripple(SahlUi.shape(p.surface, r, SahlUi.dp(this@SettingsActivity, 1), p.ring), p.green, r)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        row.addView(SahlUi.label(this, title, p, 15.5f, bold = true))
        row.addView(SahlUi.label(this, value, p, 13f, color = p.muted), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = SahlUi.dp(this@SettingsActivity, 3)
        })
        content.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@SettingsActivity, 8)
        })
    }

    private fun addToggleRow(title: String, subtitle: String? = null, checked: Boolean, onToggle: (Boolean) -> Unit) {
        val r = SahlUi.dp(this, 16)
        val toggle = SahlToggleView(this).apply {
            applyPalette(p)
            this.checked = checked
            this.onToggle = onToggle
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(SahlUi.dp(this@SettingsActivity, 16), SahlUi.dp(this@SettingsActivity, 12), SahlUi.dp(this@SettingsActivity, 14), SahlUi.dp(this@SettingsActivity, 12))
            background = SahlUi.shape(p.surface, r, SahlUi.dp(this@SettingsActivity, 1), p.ring)
            setOnClickListener {
                toggle.checked = !toggle.checked
                onToggle(toggle.checked)
            }
        }
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(SahlUi.label(this, title, p, 15f, bold = true))
        if (!subtitle.isNullOrBlank()) {
            textCol.addView(SahlUi.label(this, subtitle, p, 12f, color = p.muted), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = SahlUi.dp(this@SettingsActivity, 2)
            })
        }
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginEnd = SahlUi.dp(this@SettingsActivity, 12)
        })
        row.addView(toggle)
        content.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = SahlUi.dp(this@SettingsActivity, 8)
        })
    }

    private fun checkForUpdate() {
        SahlUi.toast(content, getString(R.string.update_checking))
        Updater.check(this, manual = true) { result ->
            result.onSuccess { release ->
                if (release == null) {
                    SahlUi.toast(content, getString(R.string.update_up_to_date))
                } else {
                    SahlUi.showSheet(
                        activity = this,
                        title = getString(R.string.update_available_title),
                        body = getString(R.string.update_available_body, release.tag),
                        actions = listOf(
                            SahlUi.SheetAction(getString(R.string.open_release_page)) {
                                Updater.openPage(this, release)
                            },
                            SahlUi.SheetAction(getString(R.string.update_download), primary = true) {
                                startDownload(release)
                            },
                        ),
                    )
                }
            }.onFailure {
                SahlUi.toast(content, getString(R.string.update_failed))
            }
        }
    }

    private fun startDownload(release: Updater.Release) {
        val statusLabel: TextView = SahlUi.label(this, getString(R.string.update_downloading, "0"), p, 14f, color = p.green)
        val dialog = SahlUi.showSheet(this, getString(R.string.update_available_title), customView = statusLabel)
        Updater.download(
            activity = this,
            release = release,
            progress = { pct ->
                statusLabel.text = getString(R.string.update_downloading, NumeralFormatter.format(pct, SahlUi.numeralStylePref(this)))
            },
            done = { ok ->
                dialog.dismiss()
                if (ok) {
                    Updater.install(this)
                } else {
                    SahlUi.showSheet(
                        activity = this,
                        title = getString(R.string.update_available_title),
                        body = getString(R.string.update_download_failed),
                        actions = listOf(
                            SahlUi.SheetAction(getString(R.string.cancel)),
                            SahlUi.SheetAction(getString(R.string.open_release_page), primary = true) {
                                Updater.openPage(this, release)
                            },
                        ),
                    )
                }
            },
        )
    }
}
