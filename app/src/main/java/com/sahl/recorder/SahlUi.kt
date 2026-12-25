package com.sahl.recorder

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.aly.typography.ArabicFonts
import java.util.Locale

/**
 * Sahl UI kit for Sahl Recorder: 100% pure platform Views (no AndroidX / Material,
 * no AlertDialog.Builder, no stock Switch/SeekBar). Canonical Classic SahlOS palette
 * (#0F1715 / #18221F / #1E8A70 with #E2C25B micro-accents) matching SahlAdhan & SahlTasks.
 */
object SahlUi {
    const val EMERALD_BG = 0xFF0F1715.toInt()
    const val EMERALD_CARD = 0xFF18221F.toInt()
    const val EMERALD_ELEVATED = 0xFF1E2925.toInt()
    const val EMERALD_BORDER = 0xFF2A3531.toInt()
    const val EMERALD_LIGHT = 0xFF1E8A70.toInt()
    const val EMERALD_DARK = 0xFF0A2A23.toInt()
    const val GOLD = 0xFFE2C25B.toInt()
    const val RECORD_RED = 0xFFE05A5A.toInt()

    const val PREFS = "sahl_recorder"
    private const val PREF_LANG = "lang"
    private const val PREF_THEME = "theme"
    private const val PREF_QUALITY = "quality"
    private const val PREF_NUMERALS = "numerals"
    private const val PREF_ENHANCE = "audio_enhance"
    private const val PREF_SKIP_SILENCE = "skip_silence"

    class Palette(val dark: Boolean) {
        val bg = if (dark) EMERALD_BG else 0xFFF7F5EE.toInt()
        val surface = if (dark) EMERALD_CARD else 0xFFFFFFFF.toInt()
        val surfaceAlt = if (dark) EMERALD_ELEVATED else 0xFFF9F7F2.toInt()
        val ring = if (dark) EMERALD_BORDER else 0xFFDDD8CC.toInt()
        val ink = if (dark) 0xFFEDEBE4.toInt() else 0xFF1B2A26.toInt()
        val muted = if (dark) 0xFF9BA8A3.toInt() else 0xFF5E6B66.toInt()
        val green = if (dark) EMERALD_LIGHT else 0xFF0B5D4B.toInt()
        val emeraldDark = if (dark) EMERALD_DARK else 0xFF073D32.toInt()
        val greenSoft = if (dark) 0xFF16342A.toInt() else 0xFFE2F2EA.toInt()
        val greenBorder = if (dark) 0x551E8A70.toInt() else 0x550B5D4B.toInt()
        val primaryFill = green
        val onPrimary = Color.WHITE
        val switchOffTrack = if (dark) 0xFF2B3A35.toInt() else 0xFFD5DCD9.toInt()
        val gold = if (dark) GOLD else 0xFFD4AF37.toInt()
        val goldBorder = if (dark) 0x55E2C25B.toInt() else 0x66D4AF37.toInt()
        val red = if (dark) RECORD_RED else 0xFFB23A3A.toInt()
        val redSoft = if (dark) 0xFF331818.toInt() else 0xFFF8E3E3.toInt()
    }

    class SheetAction(
        val label: String,
        val primary: Boolean = false,
        val danger: Boolean = false,
        val dismiss: Boolean = true,
        val onClick: () -> Unit = {},
    )

    class SheetOption(
        val label: String,
        val subtitle: String? = null,
        val iconRes: Int = 0,
        val selected: Boolean = false,
        val tint: Int? = null,
        val onClick: () -> Unit,
    )

    // ------------------------------------------------------------------ preferences

    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun langPref(c: Context): String = prefs(c).getString(PREF_LANG, "system") ?: "system"
    fun setLangPref(c: Context, v: String) = prefs(c).edit().putString(PREF_LANG, v).apply()

    fun themePref(c: Context): String = prefs(c).getString(PREF_THEME, "dark") ?: "dark"
    fun setThemePref(c: Context, v: String) = prefs(c).edit().putString(PREF_THEME, v).apply()

    fun qualityPref(c: Context): RecordingQuality =
        RecordingQuality.fromName(prefs(c).getString(PREF_QUALITY, RecordingQuality.HIGH.name))
    fun setQualityPref(c: Context, q: RecordingQuality) =
        prefs(c).edit().putString(PREF_QUALITY, q.name).apply()

    fun numeralStylePref(c: Context): NumeralStyle =
        NumeralStyle.fromName(prefs(c).getString(PREF_NUMERALS, null))
    fun setNumeralStylePref(c: Context, s: NumeralStyle) =
        prefs(c).edit().putString(PREF_NUMERALS, s.name).apply()

    fun enhancePref(c: Context): Boolean = prefs(c).getBoolean(PREF_ENHANCE, false)
    fun setEnhancePref(c: Context, enabled: Boolean) =
        prefs(c).edit().putBoolean(PREF_ENHANCE, enabled).apply()

    fun skipSilencePref(c: Context): Boolean = prefs(c).getBoolean(PREF_SKIP_SILENCE, false)
    fun setSkipSilencePref(c: Context, enabled: Boolean) =
        prefs(c).edit().putBoolean(PREF_SKIP_SILENCE, enabled).apply()

    fun categoryLabel(ctx: Context, category: RecordingCategory): String? = when (category) {
        RecordingCategory.NONE -> null
        RecordingCategory.WORK -> ctx.getString(R.string.category_work)
        RecordingCategory.MEETINGS -> ctx.getString(R.string.category_meetings)
        RecordingCategory.PERSONAL -> ctx.getString(R.string.category_personal)
    }

    fun localize(base: Context): Context {
        val lang = langPref(base)
        if (lang == "system") return base
        val cfg = Configuration(base.resources.configuration)
        val locale = Locale(lang)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }

    fun isArabic(ctx: Context): Boolean = ctx.resources.configuration.locales[0].language == "ar"

    fun isDark(ctx: Context): Boolean = when (themePref(ctx)) {
        "light" -> false
        "system" -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        else -> true
    }

    fun palette(ctx: Context) = Palette(isDark(ctx))
    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()
    fun dpF(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    // ------------------------------------------------------------------ typography & insets

    fun applyFont(root: View) { runCatching { ArabicFonts.watchRoot(root) } }
    fun applyFont(window: Window?) { runCatching { ArabicFonts.watch(window) } }

    fun edgeToEdge(a: Activity) {
        val w = a.window
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        @Suppress("DEPRECATION")
        run {
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= 28) {
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
    }

    fun applySystemBarAppearance(a: Activity, p: Palette) {
        val light = !p.dark
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            a.window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            @Suppress("DEPRECATION")
            run {
                var f = a.window.decorView.systemUiVisibility
                val bits = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                f = if (light) f or bits else f and bits.inv()
                a.window.decorView.systemUiVisibility = f
            }
        }
    }

    fun applyInsets(view: View) {
        val l = view.paddingLeft; val t = view.paddingTop; val r = view.paddingRight; val b = view.paddingBottom
        view.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.navigationBars()
                )
                val ime = insets.getInsets(WindowInsets.Type.ime())
                v.setPadding(l + bars.left, t + bars.top, r + bars.right, b + maxOf(bars.bottom, ime.bottom))
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    l + insets.systemWindowInsetLeft,
                    t + insets.systemWindowInsetTop,
                    r + insets.systemWindowInsetRight,
                    b + insets.systemWindowInsetBottom,
                )
            }
            insets
        }
        view.requestApplyInsets()
    }

    // ------------------------------------------------------------------ drawables

    fun shape(fill: Int, radiusPx: Int, strokePx: Int = 0, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radiusPx.toFloat()
            if (strokePx > 0) setStroke(strokePx, stroke)
        }

    fun oval(fill: Int, strokePx: Int = 0, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (strokePx > 0) setStroke(strokePx, stroke)
        }

    fun ripple(content: Drawable?, color: Int, radiusPx: Int): Drawable {
        val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = radiusPx.toFloat() }
        val rc = Color.argb(46, Color.red(color), Color.green(color), Color.blue(color))
        return RippleDrawable(ColorStateList.valueOf(rc), content, mask)
    }

    // ------------------------------------------------------------------ widgets

    fun label(
        ctx: Context,
        text: CharSequence,
        p: Palette,
        sizeSp: Float = 14f,
        bold: Boolean = false,
        color: Int = p.ink,
    ) = TextView(ctx).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    fun icon(ctx: Context, res: Int, tint: Int, sizeDp: Int = 22) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun iconButton(
        ctx: Context,
        res: Int,
        desc: String,
        p: Palette,
        tint: Int = p.ink,
        bgColor: Int = Color.TRANSPARENT,
        sizeDp: Int = 44,
        onClick: () -> Unit,
    ) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = desc
        val r = dp(ctx, sizeDp / 2)
        background = ripple(if (bgColor != Color.TRANSPARENT) oval(bgColor) else null, p.green, r)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
    }

    fun pillButton(
        ctx: Context,
        text: String,
        p: Palette,
        primary: Boolean = false,
        danger: Boolean = false,
        onClick: () -> Unit,
    ): TextView {
        val r = dp(ctx, 22)
        val fill = when {
            danger && primary -> p.red
            primary -> p.primaryFill
            else -> Color.TRANSPARENT
        }
        val fg = when {
            danger && primary -> Color.WHITE
            primary -> p.onPrimary
            danger -> p.red
            else -> p.green
        }
        val strokeColor = when {
            primary -> Color.TRANSPARENT
            danger -> p.red
            else -> p.ring
        }
        return TextView(ctx).apply {
            this.text = text
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(fg)
            minHeight = dp(ctx, 44)
            setPadding(dp(ctx, 18), dp(ctx, 10), dp(ctx, 18), dp(ctx, 10))
            background = ripple(
                shape(fill, r, if (!primary) dp(ctx, 1) else 0, strokeColor),
                if (primary) p.onPrimary else fg,
                r,
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    fun badge(ctx: Context, text: String, p: Palette, accent: Boolean = false) = TextView(ctx).apply {
        this.text = text
        textSize = 11.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (accent) p.green else p.muted)
        setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3))
        background = shape(
            if (accent) p.greenSoft else p.surfaceAlt,
            dp(ctx, 10),
            dp(ctx, 1),
            if (accent) p.greenBorder else p.ring,
        )
    }

    fun chip(
        ctx: Context,
        text: String,
        p: Palette,
        selected: Boolean,
        iconRes: Int = 0,
        onClick: () -> Unit,
    ): LinearLayout {
        val r = dp(ctx, 16)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ctx, 34)
            setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5))
            background = ripple(
                shape(
                    if (selected) p.greenSoft else Color.TRANSPARENT,
                    r,
                    dp(ctx, 1),
                    if (selected) p.green else p.ring,
                ),
                p.green,
                r,
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            if (iconRes != 0) {
                addView(icon(ctx, iconRes, if (selected) p.green else p.muted, 15))
                addView(View(ctx), LinearLayout.LayoutParams(dp(ctx, 5), 1))
            }
            addView(
                label(ctx, text, p, 13f, bold = selected, color = if (selected) p.green else p.ink).apply {
                    isSingleLine = true
                }
            )
        }
    }

    /** Shares a recording + formatted note & timestamped bookmarks straight to SahlNotes (or chooser fallback). */
    fun shareToSahlNotes(activity: Activity, item: RecordingItem) {
        val style = numeralStylePref(activity)
        val noteText = ShareFormatter.buildNoteText(
            meta = item.meta,
            categoryLabel = categoryLabel(activity, item.meta.category),
            noteHeader = activity.getString(R.string.notes_section),
            bookmarksHeader = activity.getString(R.string.bookmarks_section),
            durationLabel = activity.getString(R.string.trim_duration_label),
            style = style,
        )
        val uri = RecordingFileProvider.uriFor(activity.packageName, item.meta.fileName)
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_TITLE, item.meta.title)
            putExtra(android.content.Intent.EXTRA_SUBJECT, item.meta.title)
            putExtra(android.content.Intent.EXTRA_TEXT, noteText)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage("com.sahl.notes")
        }
        val targetInstalled = intent.resolveActivity(activity.packageManager) != null
        if (targetInstalled) {
            runCatching { activity.startActivity(intent) }.onFailure {
                intent.setPackage(null)
                activity.startActivity(android.content.Intent.createChooser(intent, activity.getString(R.string.send_to_sahlnotes)))
            }
        } else {
            intent.setPackage(null)
            activity.startActivity(android.content.Intent.createChooser(intent, activity.getString(R.string.send_to_sahlnotes)))
        }
    }

    // ------------------------------------------------------------------ custom sheets (zero AlertDialog.Builder)

    fun showSheet(
        activity: Activity,
        title: String,
        body: String? = null,
        customView: View? = null,
        actions: List<SheetAction> = emptyList(),
    ): Dialog {
        val p = palette(activity)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 14), dp(activity, 20), dp(activity, 20))
            background = shape(p.surface, dp(activity, 24), dp(activity, 1), p.ring)
        }
        // Handle bar
        root.addView(View(activity).apply {
            background = shape(p.ring, dp(activity, 2))
            layoutParams = LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(activity, 16)
            }
        })
        root.addView(label(activity, title, p, 18f, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = dp(activity, if (body != null || customView != null) 8 else 14)
            }
        })
        if (body != null) {
            root.addView(label(activity, body, p, 14f, color = p.muted).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    bottomMargin = dp(activity, 16)
                }
            })
        }
        if (customView != null) {
            root.addView(customView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 16)
            })
        }
        if (actions.isNotEmpty()) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            actions.forEachIndexed { idx, act ->
                val btn = pillButton(activity, act.label, p, primary = act.primary, danger = act.danger) {
                    if (act.dismiss) dialog.dismiss()
                    act.onClick()
                }
                row.addView(btn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                    if (idx > 0) marginStart = dp(activity, 10)
                })
            }
            root.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, WRAP_CONTENT)
            attributes = attributes.apply {
                dimAmount = 0.62f
                verticalMargin = 0.02f
            }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        applyFont(dialog.window)
        dialog.show()
        return dialog
    }

    fun showOptionsSheet(
        activity: Activity,
        title: String,
        options: List<SheetOption>,
    ): Dialog {
        val p = palette(activity)
        val scroll = ScrollView(activity)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var dialogRef: Dialog? = null
        for (opt in options) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 52)
                setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10))
                val r = dp(activity, 14)
                background = ripple(
                    if (opt.selected) shape(p.greenSoft, r, dp(activity, 1), p.greenBorder) else shape(p.surfaceAlt, r),
                    p.green,
                    r,
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialogRef?.dismiss()
                    opt.onClick()
                }
            }
            if (opt.iconRes != 0) {
                row.addView(icon(activity, opt.iconRes, opt.tint ?: if (opt.selected) p.green else p.muted, 20))
                row.addView(View(activity), LinearLayout.LayoutParams(dp(activity, 12), 1))
            }
            val textCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            textCol.addView(label(activity, opt.label, p, 15f, bold = opt.selected, color = opt.tint ?: p.ink))
            if (!opt.subtitle.isNullOrBlank()) {
                textCol.addView(label(activity, opt.subtitle, p, 12.5f, color = p.muted))
            }
            row.addView(textCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (opt.selected) {
                row.addView(icon(activity, R.drawable.ic_check, p.green, 20))
            }
            list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 8)
            })
        }
        scroll.addView(list)
        dialogRef = showSheet(activity, title, customView = scroll)
        return dialogRef
    }

    fun showInputSheet(
        activity: Activity,
        title: String,
        hint: String,
        initialText: String,
        confirmLabel: String,
        multiline: Boolean = false,
        onConfirm: (String) -> Unit,
    ): Dialog {
        val p = palette(activity)
        val input = EditText(activity).apply {
            this.hint = hint
            setText(initialText)
            setSelection(initialText.length)
            setTextColor(p.ink)
            setHintTextColor(p.muted)
            textSize = 15.5f
            if (multiline) {
                isSingleLine = false
                minLines = 3
                maxLines = 6
                gravity = Gravity.TOP or Gravity.START
            } else {
                isSingleLine = true
            }
            setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
            background = shape(p.surfaceAlt, dp(activity, 14), dp(activity, 1), p.ring)
        }
        val dialog = showSheet(
            activity = activity,
            title = title,
            customView = input,
            actions = listOf(
                SheetAction(activity.getString(R.string.cancel)),
                SheetAction(confirmLabel, primary = true, onClick = {
                    onConfirm(input.text?.toString().orEmpty())
                }),
            ),
        )
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        input.requestFocus()
        return dialog
    }

    fun toast(view: View, message: String) {
        android.widget.Toast.makeText(view.context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}
