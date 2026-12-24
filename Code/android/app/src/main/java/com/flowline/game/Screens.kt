package com.flowline.game

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private fun d(a: Context, v: Float): Int = Ui.dp(a, v)

private fun num(id: Int): String = String.format(java.util.Locale.US, "%02d", id)

private fun levelTag(a: MainActivity): String = when {
    a.level.isDaily -> a.getString(R.string.tag_daily)
    a.level.isProcedural -> a.getString(R.string.tag_endless)
    else -> a.getString(R.string.tag_chamber_fmt, a.level.code)
}

private fun tierColor(difficulty: String): Int = when (difficulty) {
    "Easy" -> Pal.emerald400
    "Medium" -> Pal.amber300
    "Hard" -> Pal.lime400
    "Master" -> Pal.sky400
    "Expert" -> Pal.fuchsia400
    "Insane" -> Pal.rose400
    "Nightmare" -> Pal.rose500
    else -> Pal.amber300
}

/** Wide rail layout: tablets and landscape phones. */
private fun isWideLayout(a: MainActivity): Boolean {
    val cfg = a.resources.configuration
    return cfg.screenWidthDp >= 1024 || (cfg.screenWidthDp >= 640 && cfg.screenHeightDp < 520)
}

/** Contextual one-line coaching for the opening campaign chambers. */
private fun coachRes(level: LevelBlueprint): Int? {
    if (level.isProcedural || level.isDaily) return null
    return when (level.id) {
        1 -> R.string.coach_1
        2 -> R.string.coach_2
        3 -> R.string.coach_3
        4 -> R.string.coach_4
        5 -> R.string.coach_5
        6 -> R.string.coach_6
        else -> null
    }
}

// ---------------------------------------------------------------------------- chrome

/** Vertical/horizontal scrim behind menu copy. */
class GradientScrim(ctx: Context, private val vertical: Boolean = false) : View(ctx) {
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (vertical) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(
                    Color.argb(232, 5, 13, 24),
                    Color.argb(96, 5, 13, 24),
                    Color.argb(246, 5, 13, 24)
                ),
                floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
            )
        } else {
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), 0f,
                intArrayOf(
                    Color.argb(242, 5, 13, 24),
                    Color.argb(208, 5, 13, 24),
                    Color.argb(140, 5, 13, 24)
                ),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

/** Rounded meter used for hull integrity. */
class BarView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var progress = 100f
    var fillColor = Pal.emerald400

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = height / 2f
        paint.color = Pal.slate800
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
        val w = width * (progress.coerceIn(0f, 100f) / 100f)
        if (w > 0f) {
            paint.color = fillColor
            canvas.drawRoundRect(0f, 0f, w, height.toFloat(), r, r, paint)
        }
    }
}

private fun card(a: MainActivity, fill: Int = Pal.glass, radius: Float = 18f): LinearLayout =
    LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.roundedBg(a, fill, radius, Color.argb(64, 148, 163, 184), 1f)
        setPadding(d(a, 13f), d(a, 12f), d(a, 13f), d(a, 12f))
    }

private fun sectionLabel(a: MainActivity, text: String): TextView =
    Ui.text(a, text.uppercase(), 10f, Pal.amber300, Fonts.mono(a), bold = true).apply {
        letterSpacing = 0.2f
        setPadding(0, d(a, 4f), 0, 0)
    }

private fun infoChip(a: MainActivity, label: String, iconRes: Int? = null, tint: Int = Pal.slate200): LinearLayout {
    val row = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(d(a, 11f), d(a, 7f), d(a, 11f), d(a, 7f))
        background = Ui.roundedBg(a, Color.argb(200, 15, 32, 54), 18f, Color.argb(76, 148, 163, 184), 1f)
    }
    if (iconRes != null) {
        row.addView(Ui.icon(a, iconRes, 13f, tint))
        row.addView(Ui.spacer(a, 6, 0))
    }
    row.addView(Ui.text(a, label, 11f, Pal.slate100, Fonts.mono(a), bold = true))
    return row
}

private fun brandMark(a: MainActivity): View {
    val row = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(d(a, 4f), 0, d(a, 4f), 0)
    }
    row.addView(Ui.icon(a, R.drawable.ic_droplets, 20f, Pal.amber400))
    row.addView(Ui.spacer(a, 7, 0))
    row.addView(Ui.text(a, a.getString(R.string.brand).uppercase(), 20f, Pal.gold, Fonts.display(a), bold = true).apply {
        letterSpacing = 0.12f
    })
    return row
}

// ---------------------------------------------------------------------------- header

fun buildHeader(a: MainActivity): View {
    val wrap = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Pal.bgDeep)
    }
    val row = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(d(a, 10f), d(a, 6f), d(a, 10f), d(a, 6f))
        minimumHeight = d(a, 58f)
    }
    val wide = isWideLayout(a)

    when (a.screen) {
        GameScreen.TITLE_MENU -> {
            row.addView(brandMark(a), LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(
                Ui.circleButton(
                    a,
                    if (a.save.muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2,
                    48f, Pal.glass,
                    if (a.save.muted) Pal.slate500 else Pal.slate200,
                    stroke = Color.argb(80, 148, 163, 184)
                ) { a.toggleMute() }.apply { contentDescription = a.getString(R.string.sound) }
            )
        }

        GameScreen.LEVEL_SELECT -> {
            row.addView(
                Ui.circleButton(a, R.drawable.ic_chevron_left, 48f, Pal.glass, Pal.slate100, stroke = Color.argb(80, 148, 163, 184)) {
                    a.goTitle()
                }.apply { contentDescription = a.getString(R.string.back_desc) }
            )
            row.addView(
                Ui.text(a, a.getString(R.string.levels_title).uppercase(), 17f, Pal.slate50, Fonts.display(a), bold = true).apply {
                    letterSpacing = 0.08f
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            row.addView(
                Ui.circleButton(a, R.drawable.ic_award, 48f, Pal.glass, Pal.amber300, stroke = Color.argb(110, 245, 158, 11)) {
                    a.showAwards = true
                    a.renderOverlays()
                }.apply { contentDescription = a.getString(R.string.medals_desc) }
            )
        }

        else -> {
            row.addView(
                Ui.circleButton(a, R.drawable.ic_book_open, 48f, Pal.glass, Pal.slate100, stroke = Color.argb(80, 148, 163, 184)) {
                    a.goLevelSelect()
                }.apply { contentDescription = a.getString(R.string.levels_desc) }
            )
            if (wide) {
                row.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
                row.addView(brandMark(a))
                row.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
            } else {
                row.addView(
                    levelBadge(a),
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(d(a, 8f), 0, d(a, 8f), 0) }
                )
            }
            row.addView(
                Ui.circleButton(a, R.drawable.ic_refresh_cw, 48f, Color.argb(52, 245, 158, 11), Pal.amber300, stroke = Pal.amber500) {
                    a.resetLevel()
                }.apply { contentDescription = a.getString(R.string.reset_desc) }
            )
        }
    }

    wrap.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    wrap.addView(
        View(a).apply { setBackgroundColor(Color.argb(130, 45, 61, 82)) },
        LinearLayout.LayoutParams(MATCH, d(a, 1f))
    )
    return wrap
}

/** Game-style header badge: chamber number tile + name + tier meta. */
private fun levelBadge(a: MainActivity): View {
    val pill = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Ui.roundedBg(a, Color.argb(228, 13, 28, 49), 24f, Color.argb(125, 245, 158, 11), 1.5f)
        setPadding(d(a, 5f), d(a, 5f), d(a, 12f), d(a, 5f))
        elevation = d(a, 3f).toFloat()
    }
    val numeric = !a.level.isDaily && !a.level.isProcedural
    val tile = FrameLayout(a).apply {
        background = if (numeric) {
            Ui.gradientBg(a, Ui.AMBER_GRADIENT, 14f, Color.argb(170, 254, 243, 199), 1.2f)
        } else {
            Ui.ovalBg(a, Pal.glass2, Color.argb(120, 125, 211, 252), 1.5f)
        }
    }
    if (numeric) {
        tile.addView(
            Ui.text(a, num(a.level.id), 15f, Pal.slate950, Fonts.mono(a), bold = true).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER)
        )
    } else {
        tile.addView(
            Ui.icon(a, if (a.level.isDaily) R.drawable.ic_calendar else R.drawable.ic_shuffle, 18f, Pal.sky200),
            FrameLayout.LayoutParams(d(a, 18f), d(a, 18f), Gravity.CENTER)
        )
    }
    pill.addView(tile, LinearLayout.LayoutParams(d(a, 38f), d(a, 38f)))

    val col = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(d(a, 9f), 0, 0, 0)
    }
    col.addView(Ui.text(a, levelTag(a), 8.5f, Pal.amber300, Fonts.mono(a), bold = true).apply {
        letterSpacing = 0.16f
        maxLines = 1
    })
    col.addView(Ui.text(a, a.level.name, 14f, Pal.slate50, Fonts.display(a), bold = true).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    })
    col.addView(
        Ui.text(
            a,
            a.getString(R.string.hud_meta_fmt, a.level.difficulty.uppercase(), a.level.cols, a.level.rows),
            8.5f, tierColor(a.level.difficulty), Fonts.mono(a), bold = true
        ).apply { letterSpacing = 0.1f; maxLines = 1 }
    )
    pill.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
    return pill
}

// ---------------------------------------------------------------------------- title menu

fun buildTitleScreen(a: MainActivity): View {
    val root = FrameLayout(a)

    val showcase = Levels.getCampaignLevel(16)
    val solved = Levels.buildSolvedTilesFromLevel(showcase)
    val sim = PipeLogic.simulate(showcase, solved, true)
    val board = BoardView(a)
    board.audio = a.audio
    board.bind(showcase, solved, sim, null, a.save.theme, ToolMode.ROTATE, false, "title-showcase-v2")
    root.addView(board, FrameLayout.LayoutParams(MATCH, MATCH))

    val narrow = Ui.widthDp(a) < 700
    val landscape = a.resources.configuration.screenHeightDp < 520 && Ui.widthDp(a) >= 640
    root.addView(GradientScrim(a, narrow && !landscape), FrameLayout.LayoutParams(MATCH, MATCH))

    val titleBlock = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = if (narrow) Gravity.CENTER_HORIZONTAL else Gravity.START
    }
    titleBlock.addView(
        Ui.text(a, a.getString(R.string.title_tagline), 10f, Pal.amber300, Fonts.mono(a), bold = true).apply {
            letterSpacing = 0.28f
            gravity = if (narrow) Gravity.CENTER else Gravity.START
        }
    )
    titleBlock.addView(
        Ui.text(a, a.getString(R.string.brand).uppercase(), if (landscape) 34f else 46f, Pal.gold, Fonts.display(a), bold = true).apply {
            letterSpacing = 0.04f
            setPadding(0, d(a, 2f), 0, 0)
            gravity = if (narrow) Gravity.CENTER else Gravity.START
            setShadowLayer(18f, 0f, 4f, Color.argb(150, 245, 158, 11))
        }
    )
    titleBlock.addView(
        Ui.text(a, a.getString(R.string.title_headline), 17f, Pal.slate100, Fonts.display(a), bold = true).apply {
            setPadding(0, d(a, 10f), 0, 0)
            maxWidth = d(a, 420f)
            gravity = if (narrow) Gravity.CENTER else Gravity.START
        }
    )
    titleBlock.addView(
        Ui.text(a, a.getString(R.string.title_body), 12f, Pal.slate300, Fonts.sans(a)).apply {
            setLineSpacing(d(a, 3f).toFloat(), 1.1f)
            setPadding(0, d(a, 7f), 0, 0)
            maxWidth = d(a, 420f)
            gravity = if (narrow) Gravity.CENTER else Gravity.START
        }
    )

    val menuW = if (landscape) {
        d(a, min(Ui.widthDp(a) * 0.44f - 18f, 300f))
    } else {
        d(a, min(Ui.widthDp(a) - 44f, 360f))
    }
    val menu = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }

    val stats = infoChip(
        a,
        a.getString(
            R.string.title_rank_stars_fmt,
            a.rank().title,
            a.totalCampaignStars(),
            a.save.completed.size
        ),
        R.drawable.ic_award,
        Pal.amber300
    )
    menu.addView(stats)

    val nextId = maxOf(1, a.save.highestUnlocked)
    val fresh = a.save.completed.isEmpty() && nextId == 1
    val ctaLabel = a.getString(
        if (fresh) R.string.title_start_fmt else R.string.title_continue_fmt,
        num(nextId)
    )
    menu.addView(
        Ui.primaryButton(a, ctaLabel, R.drawable.ic_play_filled) { a.startCampaign(nextId) },
        LinearLayout.LayoutParams(menuW, WRAP).apply { topMargin = d(a, 14f) }
    )
    menu.addView(
        Ui.secondaryButton(a, a.getString(R.string.btn_chamber_index), R.drawable.ic_book_open) { a.goLevelSelect() },
        LinearLayout.LayoutParams(menuW, WRAP).apply { topMargin = d(a, 10f) }
    )

    val shortcuts = Ui.hRow(a)
    shortcuts.gravity = Gravity.CENTER

    fun shortcut(iconRes: Int, label: String, tint: Int, locked: Boolean = false, onClick: () -> Unit) {
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(d(a, 8f), d(a, 6f), d(a, 8f), d(a, 4f))
        }
        col.addView(
            Ui.circleButton(
                a, iconRes, 50f,
                if (locked) Pal.glass else Pal.glass2,
                if (locked) Pal.slate600 else tint,
                stroke = Color.argb(80, 148, 163, 184)
            ) {
                if (locked) {
                    a.audio.playLocked()
                    Ui.shake(col)
                } else {
                    onClick()
                }
            }
        )
        col.addView(Ui.text(a, label, 9f, if (locked) Pal.slate500 else Pal.slate300, Fonts.sans(a), bold = true).apply {
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setPadding(0, d(a, 4f), 0, 0)
        })
        shortcuts.addView(col)
    }

    shortcut(R.drawable.ic_calendar, a.getString(R.string.menu_daily), Pal.sky300) { a.startDaily() }
    shortcut(R.drawable.ic_award, a.getString(R.string.menu_tribute), Pal.amber300, locked = 6 > a.save.highestUnlocked) { a.startCampaign(6) }
    shortcut(R.drawable.ic_flame, a.getString(R.string.menu_acid), Pal.lime300, locked = 10 > a.save.highestUnlocked) { a.startCampaign(10) }
    menu.addView(shortcuts, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(a, 6f) })

    if (landscape) {
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(a, 24f), d(a, 8f), d(a, 24f), d(a, 8f))
        }
        row.addView(titleBlock, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(menu, LinearLayout.LayoutParams(menuW, WRAP).apply { marginStart = d(a, 20f) })
        root.addView(row, FrameLayout.LayoutParams(MATCH, MATCH))
    } else {
        val content = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(a, 22f), d(a, 12f), d(a, 22f), d(a, 22f))
        }
        content.addView(View(a), LinearLayout.LayoutParams(MATCH, 0, 1f))
        content.addView(titleBlock, LinearLayout.LayoutParams(MATCH, WRAP))
        content.addView(View(a), LinearLayout.LayoutParams(MATCH, 0, 1f))
        content.addView(menu, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
    }
    Ui.animatePanelIn(menu)
    return root
}

// ---------------------------------------------------------------------------- level select

fun buildLevelSelect(a: MainActivity): View {
    val scroll = ScrollView(a)
    scroll.setBackgroundColor(Pal.bgDeep)
    scroll.isFillViewport = true

    val content = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(d(a, 14f), d(a, 8f), d(a, 14f), d(a, 36f))
    }

    val totalStars = a.totalCampaignStars()
    val campaignStars = (1..Levels.CAMPAIGN_LEVELS.size).sumOf { a.save.completed[it]?.stars ?: 0 }
    val maxStars = Levels.CAMPAIGN_LEVELS.size * 3

    val progress = card(a, Pal.glass, 20f)
    val progTop = Ui.hRow(a)
    progTop.addView(
        Ui.text(a, a.getString(R.string.section_campaign) + " PROGRESS", 10f, Pal.amber300, Fonts.mono(a), bold = true).apply {
            letterSpacing = 0.18f
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    progTop.addView(Ui.text(a, "★ $campaignStars / $maxStars", 12f, Pal.amber300, Fonts.mono(a), bold = true))
    progress.addView(progTop)
    val progressBar = BarView(a)
    progressBar.progress = (campaignStars.toFloat() / maxStars * 100f).coerceIn(0f, 100f)
    progressBar.fillColor = Pal.amber400
    progress.addView(progressBar, LinearLayout.LayoutParams(MATCH, d(a, 8f)).apply { topMargin = d(a, 9f) })

    val progBottom = Ui.hRow(a)
    progBottom.setPadding(0, d(a, 10f), 0, 0)
    progBottom.addView(infoChip(a, a.getString(R.string.level_xp_fmt, Ui.fmtXp(a.save.totalScore)), null, Pal.slate200))
    progBottom.addView(Ui.spacer(a, 8, 0))
    progBottom.addView(infoChip(a, a.getString(R.string.level_cleared_fmt, a.save.completed.size), R.drawable.ic_check_circle_2, Pal.emerald400))
    progBottom.addView(Ui.spacer(a, 8, 0))
    progBottom.addView(
        infoChip(
            a, "${a.save.achievements.size}/${Storage.ACHIEVEMENTS.size}",
            R.drawable.ic_award, Pal.amber300
        )
    )
    progress.addView(progBottom)
    content.addView(progress, LinearLayout.LayoutParams(MATCH, WRAP))

    val actions = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val actionRow1 = Ui.hRow(a)
    actionRow1.setPadding(0, d(a, 10f), 0, 0)
    actionRow1.addView(
        Ui.chip(
            a,
            a.getString(R.string.btn_medals_fmt, a.save.achievements.size, Storage.ACHIEVEMENTS.size),
            Color.argb(110, 245, 158, 11), Color.argb(56, 245, 158, 11), Pal.amber200, R.drawable.ic_award
        ) {
            a.showAwards = true
            a.renderOverlays()
        }
    )
    actionRow1.addView(Ui.spacer(a, 8, 0))
    actionRow1.addView(
        Ui.chip(
            a,
            a.getString(if (a.save.dailyCompletedKey == a.todayKey) R.string.btn_daily_done else R.string.btn_daily_chamber),
            Color.argb(90, 148, 163, 184), Pal.glass2, Pal.slate200, R.drawable.ic_calendar
        ) { a.startDaily() }
    )
    actions.addView(actionRow1)

    val actionRow2 = Ui.hRow(a)
    actionRow2.setPadding(0, d(a, 8f), 0, 0)
    for (diff in listOf("Medium", "Hard", "Master")) {
        if (diff != "Medium") actionRow2.addView(Ui.spacer(a, 8, 0))
        actionRow2.addView(
            Ui.chip(a, diff, Color.argb(90, 148, 163, 184), Pal.glass2, Pal.slate200, R.drawable.ic_shuffle) {
                a.startEndless(diff)
            }
        )
    }
    actions.addView(actionRow2)
    content.addView(actions)

    val columns = when {
        Ui.widthDp(a) >= 900 -> 6
        Ui.widthDp(a) >= 600 -> 4
        else -> 3
    }

    content.addView(sectionLabel(a, a.getString(R.string.section_campaign)).apply {
        setPadding(0, d(a, 16f), 0, 0)
    })
    content.addView(tileGrid(a, (1..Levels.CAMPAIGN_LEVELS.size).toList(), columns))

    val highest = a.save.highestUnlocked
    val ladderIds = if (highest <= Levels.CAMPAIGN_LEVELS.size) {
        listOf(Levels.CAMPAIGN_LEVELS.size + 1)
    } else {
        (Levels.CAMPAIGN_LEVELS.size + 1..highest).toList()
    }
    content.addView(sectionLabel(a, a.getString(R.string.section_endless)).apply {
        setPadding(0, d(a, 18f), 0, 0)
    })
    content.addView(tileGrid(a, ladderIds, columns))

    content.addView(
        Ui.text(a, a.getString(R.string.unlock_hint), 10f, Pal.slate400, Fonts.sans(a)).apply {
            setPadding(0, d(a, 16f), 0, 0)
            setLineSpacing(d(a, 2f).toFloat(), 1.15f)
        }
    )

    scroll.addView(content)
    Ui.animatePanelIn(content)
    return scroll
}

private fun tileGrid(a: MainActivity, ids: List<Int>, columns: Int): View {
    val wrap = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val rows = (ids.size + columns - 1) / columns
    for (r in 0 until rows) {
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        for (c in 0 until columns) {
            val lp = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                val m = d(a, 4f)
                setMargins(m, m, m, m)
            }
            val idx = r * columns + c
            if (idx < ids.size) row.addView(buildLevelTile(a, ids[idx]), lp)
            else row.addView(View(a), lp)
        }
        wrap.addView(row)
    }
    return wrap
}

private fun buildLevelTile(a: MainActivity, id: Int): View {
    val lvl = Levels.getLevel(id)
    val unlocked = id <= a.save.highestUnlocked
    val rec = a.save.completed[id]
    val completed = rec != null
    val isNext = id == a.save.highestUnlocked
    val tier = tierColor(lvl.difficulty)

    val tile = FrameLayout(a).apply {
        background = Ui.roundedBg(
            a,
            when {
                !unlocked -> Color.argb(220, 9, 20, 35)
                isNext -> Color.parseColor("#12263F")
                else -> Pal.glass
            },
            18f,
            when {
                isNext -> Pal.amber400
                completed -> Color.argb(90, 52, 211, 153)
                else -> Color.argb(52, 148, 163, 184)
            },
            if (isNext) 2f else 1f
        )
        setPadding(d(a, 9f), d(a, 8f), d(a, 9f), d(a, 8f))
        elevation = if (isNext) d(a, 4f).toFloat() else 0f
    }

    val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val top = Ui.hRow(a)
    top.addView(
        Ui.text(a, num(id), 23f, if (!unlocked) Pal.slate600 else if (isNext) Pal.amber300 else Pal.slate50, Fonts.display(a), bold = true)
    )
    top.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
    if (!unlocked) {
        top.addView(Ui.icon(a, R.drawable.ic_lock, 15f, Pal.slate600))
    } else if (completed) {
        top.addView(Ui.icon(a, R.drawable.ic_check_circle_2, 15f, Pal.emerald400))
    } else {
        top.addView(Ui.icon(a, R.drawable.ic_play_filled, 13f, Pal.amber400))
    }
    col.addView(top)

    col.addView(
        Ui.text(a, lvl.difficulty.uppercase(), 8.5f, if (unlocked) tier else Pal.slate600, Fonts.mono(a), bold = true).apply {
            letterSpacing = 0.14f
            setPadding(0, d(a, 1f), 0, 0)
            maxLines = 1
        }
    )

    val stars = Ui.starRow(a, rec?.stars ?: 0, 11f)
    stars.setPadding(0, d(a, 6f), 0, d(a, 3f))
    if (!unlocked) {
        for (i in 0 until stars.childCount) {
            (stars.getChildAt(i) as? ImageView)?.imageTintList = ColorStateList.valueOf(Pal.slate800)
        }
    }
    col.addView(stars)

    col.addView(
        Ui.text(a, lvl.name, 10f, if (unlocked) Pal.slate200 else Pal.slate600, Fonts.sans(a)).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    )
    col.addView(
        Ui.text(
            a,
            when {
                !unlocked -> a.getString(R.string.tile_locked)
                rec != null -> a.getString(R.string.tile_best_fmt, rec.bestMoves, lvl.parMoves)
                else -> a.getString(R.string.tile_par_fmt, lvl.parMoves)
            },
            9f,
            if (!unlocked) Pal.slate700 else Pal.slate400,
            Fonts.mono(a)
        ).apply { setPadding(0, d(a, 3f), 0, 0) }
    )

    tile.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))

    Ui.attachClick(tile) {
        if (!unlocked) {
            a.audio.playLocked()
            Ui.shake(tile)
        } else {
            a.loadLevel(lvl)
        }
    }
    return tile
}

// ---------------------------------------------------------------------------- play screen

private class DockItem(
    val view: LinearLayout,
    val circle: FrameLayout,
    val icon: ImageView,
    val label: TextView
)

class PlayScreen(val game: MainActivity) : LinearLayout(game) {

    val board = BoardView(game)
    private val wide = isWideLayout(game)
    private val refreshers = mutableListOf<() -> Unit>()
    private var panelRefreshers: MutableList<() -> Unit> = mutableListOf()

    private lateinit var hudStarsRow: LinearLayout
    private lateinit var hudComboChip: LinearLayout
    private lateinit var hudComboText: TextView
    private lateinit var hudMovesValue: TextView
    private lateinit var hudMovesBar: BarView
    private lateinit var hudSealsValue: TextView
    private lateinit var hudSealsBar: BarView
    private lateinit var hudPressureCard: LinearLayout
    private lateinit var hudPressureBar: BarView
    private lateinit var hudPressureValue: TextView
    private lateinit var hudPressureIcon: ImageView
    private lateinit var hudAlert: TextView

    private lateinit var toolItem: DockItem
    private lateinit var undoItem: DockItem
    private lateinit var valveItem: DockItem

    init {
        orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        background = Ui.gradientBg(
            game,
            intArrayOf(0xFF12294A.toInt(), 0xFF0A1A2E.toInt(), 0xFF050D18.toInt()),
            0f, horizontal = false
        )

        board.audio = game.audio
        board.onTileAction = { r, c, gesture -> game.handleTileAction(r, c, gesture) }
        board.contentDescription = game.getString(
            R.string.board_desc_fmt, game.level.name, game.level.cols, game.level.rows
        )

        if (wide) {
            addView(
                buildBoardBay(),
                LinearLayout.LayoutParams(0, MATCH, 1f).apply { setMargins(d(game, 10f), d(game, 10f), d(game, 10f), d(game, 10f)) }
            )
            val railW = if (Ui.widthDp(game) < 900) 320f else 372f
            addView(makeRail(embedded = false), LinearLayout.LayoutParams(d(game, railW), MATCH))
        } else {
            addView(
                buildHudDeck(),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(d(game, 10f), d(game, 8f), d(game, 10f), 0) }
            )
            addView(
                buildBoardBay(),
                LinearLayout.LayoutParams(MATCH, 0, 1f).apply { setMargins(d(game, 10f), d(game, 8f), d(game, 10f), 0) }
            )
            addView(
                buildDock(),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(d(game, 10f), d(game, 8f), d(game, 10f), d(game, 12f)) }
            )
        }
        refresh()
    }

    // ------------------------------------------------------------------ mission console (portrait)

    private fun deckCard(stroke: Int): LinearLayout = LinearLayout(game).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = Ui.roundedBg(game, Color.argb(238, 12, 27, 48), 20f, stroke, 1.4f)
        setPadding(d(game, 5f), d(game, 9f), d(game, 5f), d(game, 8f))
        elevation = d(game, 4f).toFloat()
        minimumHeight = d(game, 66f)
    }

    private fun deckLabel(text: String): TextView =
        Ui.text(game, text, 8f, Pal.slate400, Fonts.mono(game), bold = true).apply {
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
            setPadding(0, d(game, 5f), 0, 0)
        }

    private fun buildHudDeck(): View {
        val deck = LinearLayout(game).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // stars + chain
        val starsCard = deckCard(Color.argb(120, 251, 191, 36))
        hudStarsRow = Ui.starRow(game, 0, 15f)
        hudStarsRow.gravity = Gravity.CENTER
        starsCard.addView(hudStarsRow)
        hudComboChip = Ui.hRow(game).apply {
            background = Ui.roundedBg(game, Color.argb(70, 52, 211, 153), 9f)
            setPadding(d(game, 6f), d(game, 2f), d(game, 6f), d(game, 2f))
        }
        hudComboText = Ui.text(game, "", 9f, Pal.emerald300, Fonts.mono(game), bold = true)
        hudComboChip.addView(hudComboText)
        starsCard.addView(hudComboChip, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(game, 4f) })
        starsCard.addView(deckLabel(game.getString(R.string.hud_stars_short)))
        deck.addView(starsCard, LinearLayout.LayoutParams(0, WRAP, 1f))

        // moves vs par
        val movesCard = deckCard(Color.argb(120, 56, 189, 248))
        hudMovesValue = Ui.text(game, "0/0", 16f, Pal.slate50, Fonts.mono(game), bold = true).apply { gravity = Gravity.CENTER }
        movesCard.addView(hudMovesValue)
        hudMovesBar = BarView(game)
        movesCard.addView(hudMovesBar, LinearLayout.LayoutParams(MATCH, d(game, 5f)).apply { topMargin = d(game, 6f) })
        movesCard.addView(deckLabel(game.getString(R.string.hud_moves_short)))
        deck.addView(movesCard, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = d(game, 6f) })

        // sealed drains
        val sealsCard = deckCard(Color.argb(120, 52, 211, 153))
        val sealsRow = Ui.hRow(game).apply { gravity = Gravity.CENTER }
        sealsRow.addView(Ui.icon(game, R.drawable.ic_droplets, 13f, Pal.emerald400))
        sealsRow.addView(Ui.spacer(game, 3, 0))
        hudSealsValue = Ui.text(game, "0/0", 15f, Pal.sky200, Fonts.mono(game), bold = true)
        sealsRow.addView(hudSealsValue)
        sealsCard.addView(sealsRow)
        hudSealsBar = BarView(game)
        sealsCard.addView(hudSealsBar, LinearLayout.LayoutParams(MATCH, d(game, 5f)).apply { topMargin = d(game, 6f) })
        sealsCard.addView(deckLabel(game.getString(R.string.hud_seals_short)))
        deck.addView(sealsCard, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = d(game, 6f) })

        // system pressure (always)
        hudPressureCard = deckCard(Color.argb(120, 163, 230, 53))
        val pressureRow = Ui.hRow(game).apply { gravity = Gravity.CENTER }
        hudPressureIcon = Ui.icon(game, R.drawable.ic_shield, 13f, Pal.lime300)
        pressureRow.addView(hudPressureIcon)
        pressureRow.addView(Ui.spacer(game, 3, 0))
        hudPressureValue = Ui.text(game, "100%", 15f, Pal.lime300, Fonts.mono(game), bold = true)
        pressureRow.addView(hudPressureValue)
        hudPressureCard.addView(pressureRow)
        hudPressureBar = BarView(game)
        hudPressureCard.addView(hudPressureBar, LinearLayout.LayoutParams(MATCH, d(game, 5f)).apply { topMargin = d(game, 6f) })
        hudPressureCard.addView(deckLabel(game.getString(R.string.hud_pressure_short)))
        deck.addView(hudPressureCard, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = d(game, 6f) })

        refreshers.add {
            Ui.setStars(hudStarsRow, game.projectedStars(), 15f)
            val showCombo = game.combo >= 2
            hudComboChip.visibility = if (showCombo) View.VISIBLE else View.GONE
            if (showCombo) hudComboText.text = game.getString(R.string.combo_short_fmt, game.combo)

            val par = game.level.parMoves
            val star2 = game.level.star2Moves
            val limit = game.level.moveLimit
            val movesLeft = game.movesLeft
            hudMovesValue.text = "${game.moves}/$limit"
            hudMovesBar.progress = if (limit > 0) (game.moves * 100f / limit).coerceIn(0f, 100f) else 0f
            val overPar = game.moves > par
            val overStar2 = game.moves > star2
            val lowMoves = movesLeft <= 5
            hudMovesBar.fillColor = when {
                lowMoves || overStar2 -> Pal.rose500
                overPar -> Pal.amber400
                else -> Pal.emerald400
            }
            hudMovesValue.setTextColor(
                when {
                    lowMoves || overStar2 -> Pal.rose400
                    overPar -> Pal.amber300
                    else -> Pal.slate50
                }
            )

            val active = game.activeDrains()
            val sealedCount = game.sealedDrains()
            hudSealsValue.text = "$sealedCount/$active"
            hudSealsBar.progress = if (active > 0) sealedCount * 100f / active else 0f
            val allSealed = active > 0 && sealedCount == active
            hudSealsBar.fillColor = if (allSealed) Pal.emerald400 else Pal.sky400
            hudSealsValue.setTextColor(if (allSealed) Pal.emerald400 else Pal.sky200)

            val p = game.pressure
            hudPressureBar.progress = p
            val lowP = p < 35f
            val midP = p < 65f
            hudPressureBar.fillColor = when {
                lowP -> Pal.rose500
                midP -> Pal.amber400
                game.sim.corrodedCells.isNotEmpty() || game.sim.acidSpills.isNotEmpty() -> Pal.lime400
                else -> Pal.emerald400
            }
            hudPressureValue.text = game.getString(R.string.hull_short_fmt, p.toInt())
            val pColor = when {
                lowP -> Pal.rose400
                midP -> Pal.amber300
                else -> Pal.lime300
            }
            hudPressureValue.setTextColor(pColor)
            hudPressureIcon.imageTintList = ColorStateList.valueOf(pColor)

            val totalPipes = game.sim.totalPipeTiles
            val livePipes = game.sim.pressurizedTileCount
            val flowOn = game.flowEnabled
            val allLive = totalPipes == 0 || livePipes == totalPipes
            val corroded = game.sim.corrodedCells.size
            val leakRate = PipeLogic.pressureDrainPerSecond(game.sim)
            val coach = coachRes(game.level)?.let { game.getString(it) }
            when {
                !flowOn && !game.sim.isWon -> setAlert(
                    game.getString(R.string.alert_valve_held), Pal.sky300,
                    Color.argb(56, 56, 189, 248), Color.argb(120, 125, 211, 252)
                )
                lowMoves && !game.sim.isWon -> setAlert(
                    game.getString(R.string.alert_moves_left_fmt, movesLeft), Pal.rose400,
                    Color.argb(56, 244, 63, 94), Color.argb(120, 251, 113, 133)
                )
                corroded > 0 -> setAlert(
                    game.getString(R.string.alert_corrosion_fmt, corroded), Pal.lime300,
                    Color.argb(70, 132, 204, 22), Color.argb(125, 163, 230, 53)
                )
                coach != null -> setAlert(
                    coach, Pal.slate200,
                    Color.argb(52, 148, 163, 184), Color.argb(80, 148, 163, 184)
                )
                !allLive -> setAlert(
                    game.getString(R.string.alert_dead_fmt, totalPipes - livePipes), Pal.amber300,
                    Color.argb(60, 245, 158, 11), Color.argb(110, 251, 191, 36)
                )
                leakRate > 0.3f && !game.sim.isWon -> setAlert(
                    game.getString(R.string.alert_bleeding_fmt), Pal.amber300,
                    Color.argb(56, 245, 158, 11), Color.argb(100, 251, 191, 36)
                )
                else -> hudAlert.visibility = View.GONE
            }
        }

        hudAlert = Ui.text(game, "", 10f, Pal.amber300, Fonts.mono(game), bold = true).apply {
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
            setPadding(d(game, 12f), d(game, 6f), d(game, 12f), d(game, 6f))
            visibility = View.GONE
        }
        val wrap = LinearLayout(game).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(deck, LinearLayout.LayoutParams(MATCH, WRAP))
        wrap.addView(hudAlert, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(game, 6f) })
        return wrap
    }

    /** Bezel that frames the board like a built-in machine bay. */
    private fun buildBoardBay(): View {
        val bay = FrameLayout(game).apply {
            background = Ui.gradientBg(
                game,
                intArrayOf(0xFF22496F.toInt(), 0xFF122A47.toInt(), 0xFF07111F.toInt()),
                30f, Color.argb(135, 251, 191, 36), 1.8f, horizontal = false
            )
            setPadding(d(game, 5f), d(game, 5f), d(game, 5f), d(game, 5f))
            elevation = d(game, 9f).toFloat()
        }
        board.background = Ui.roundedBg(game, Pal.bgDeep, 25f)
        board.clipToOutline = true
        (board.parent as? ViewGroup)?.removeView(board)
        bay.addView(board, FrameLayout.LayoutParams(MATCH, MATCH))
        return bay
    }

    // ------------------------------------------------------------------ control deck (portrait)

    private fun dockItem(iconRes: Int, label: String, big: Boolean, onClick: () -> Unit): DockItem {
        val col = LinearLayout(game).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(d(game, 2f), d(game, 1f), d(game, 2f), d(game, 1f))
        }
        val size = d(game, if (big) 68f else 46f)
        val circle = FrameLayout(game).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = Ui.ovalBg(game, Pal.glass2, Color.argb(96, 148, 163, 184), 1.5f)
            elevation = d(game, if (big) 9f else 4f).toFloat()
        }
        val icon = ImageView(game).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(if (big) Pal.slate950 else Pal.slate100)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconSize = (size * if (big) 0.46f else 0.48f).toInt()
        circle.addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        col.addView(circle)
        val labelView = Ui.text(
            game, label, if (big) 10.5f else 9.5f,
            if (big) Pal.amber300 else Pal.slate400, Fonts.sans(game), bold = true
        ).apply {
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setPadding(0, d(game, 5f), 0, 0)
        }
        col.addView(labelView)
        Ui.attachClick(col, onClick)
        return DockItem(col, circle, icon, labelView)
    }

    private fun buildDock(): View {
        val dock = LinearLayout(game).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(d(game, 7f), d(game, 10f), d(game, 7f), d(game, 10f))
            background = Ui.gradientBg(
                game,
                intArrayOf(0xFF1B3D63.toInt(), 0xFF0E233C.toInt(), 0xFF071322.toInt()),
                32f, Color.argb(150, 125, 211, 252), 1.6f, horizontal = false
            )
            elevation = d(game, 14f).toFloat()
        }

        undoItem = dockItem(R.drawable.ic_undo_2, game.getString(R.string.undo_short), false) { game.undo() }
        dock.addView(undoItem.view, LinearLayout.LayoutParams(0, WRAP, 1f))

        dock.addView(
            dockItem(R.drawable.ic_help_circle, game.getString(R.string.hint_short), false) { game.hint() }.view,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        toolItem = dockItem(R.drawable.ic_rotate_cw, game.getString(R.string.rotate_short), true) {
            game.toolMode = if (game.toolMode == ToolMode.ROTATE) ToolMode.INVERT else ToolMode.ROTATE
            refresh()
        }
        dock.addView(toolItem.view, LinearLayout.LayoutParams(0, WRAP, 1.34f))

        valveItem = dockItem(R.drawable.ic_shield, game.getString(R.string.hold_short), false) { game.toggleFlow() }
        dock.addView(valveItem.view, LinearLayout.LayoutParams(0, WRAP, 1f))

        dock.addView(
            dockItem(R.drawable.ic_gauge, game.getString(R.string.panel_short), false) { openHudPanel() }.view,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        refreshers.add {
            val invert = game.toolMode == ToolMode.INVERT
            toolItem.circle.background = if (invert) {
                Ui.gradientBg(game, Ui.CYAN_GRADIENT, 34f, Color.argb(190, 224, 242, 254), 2.2f)
            } else {
                Ui.gradientBg(game, Ui.AMBER_GRADIENT, 34f, Color.argb(200, 254, 243, 199), 2.2f)
            }
            toolItem.icon.setImageResource(if (invert) R.drawable.ic_arrow_left_right else R.drawable.ic_rotate_cw)
            toolItem.icon.imageTintList = ColorStateList.valueOf(Pal.slate950)
            toolItem.label.text = game.getString(if (invert) R.string.invert_short else R.string.rotate_short)
            toolItem.label.setTextColor(if (invert) Pal.sky300 else Pal.amber300)

            val canUndo = game.history.isNotEmpty()
            undoItem.view.alpha = if (canUndo) 1f else 0.35f
            undoItem.view.isEnabled = canUndo

            val flowing = game.flowEnabled
            valveItem.circle.background = if (flowing) {
                Ui.ovalBg(game, Pal.glass2, Color.argb(96, 148, 163, 184), 1.5f)
            } else {
                Ui.gradientBg(game, Ui.CYAN_GRADIENT, 23f, Color.argb(190, 224, 242, 254), 2f)
            }
            valveItem.icon.setImageResource(if (flowing) R.drawable.ic_shield else R.drawable.ic_play_filled)
            valveItem.icon.imageTintList = ColorStateList.valueOf(if (flowing) Pal.slate100 else Pal.slate950)
            valveItem.label.text = game.getString(if (flowing) R.string.hold_short else R.string.flow_short)
            valveItem.label.setTextColor(if (flowing) Pal.slate400 else Pal.sky300)
        }
        return dock
    }

    private fun setAlert(text: String, textColor: Int, fill: Int, stroke: Int) {
        hudAlert.visibility = View.VISIBLE
        hudAlert.text = text
        hudAlert.setTextColor(textColor)
        hudAlert.background = Ui.roundedBg(game, fill, 14f, stroke, 1f)
    }

    // ------------------------------------------------------------------ rail / hardware panel

    private fun makeRail(embedded: Boolean): LinearLayout {
        val a = game
        val rail = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.bgDeep)
            setPadding(d(a, 12f), d(a, 10f), d(a, 12f), d(a, 18f))
        }

        val titleCard = card(a)
        val meta = Ui.text(a, "", 10f, Pal.amber300, Fonts.mono(a), bold = true).apply { letterSpacing = 0.12f }
        val name = Ui.text(a, "", 21f, Pal.slate50, Fonts.display(a), bold = true)
        val sub = Ui.text(a, "", 11f, Pal.slate400, Fonts.sans(a)).apply { maxLines = 3 }
        titleCard.addView(meta)
        titleCard.addView(name, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(a, 3f) })
        titleCard.addView(sub, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = d(a, 4f) })
        rail.addView(titleCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        val gaugeCard = card(a)
        val gauge = PressureGaugeView(a)
        gaugeCard.addView(gauge, LinearLayout.LayoutParams(MATCH, d(a, 72f)))
        val starsRow = Ui.starRow(a, 0, 15f)
        val movesText = Ui.text(a, "", 12f, Pal.slate100, Fonts.mono(a), bold = true)
        val parText = Ui.text(a, "", 11f, Pal.slate500, Fonts.mono(a))
        val timeText = Ui.text(a, "", 11f, Pal.slate300, Fonts.mono(a))
        val statRow = Ui.hRow(a)
        statRow.setPadding(0, d(a, 6f), 0, 0)
        statRow.addView(starsRow)
        statRow.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        statRow.addView(movesText)
        statRow.addView(parText)
        statRow.addView(Ui.text(a, "·", 11f, Pal.slate700, Fonts.mono(a)).apply {
            setPadding(d(a, 6f), 0, d(a, 6f), 0)
        })
        statRow.addView(timeText)
        gaugeCard.addView(statRow)

        val scoreText = Ui.text(a, "", 11f, Pal.slate400, Fonts.sans(a))
        val chainText = Ui.text(a, "", 11f, Pal.slate500, Fonts.sans(a))
        val scoreRow = Ui.hRow(a)
        scoreRow.setPadding(0, d(a, 8f), 0, 0)
        scoreRow.addView(scoreText, LinearLayout.LayoutParams(0, WRAP, 1f))
        scoreRow.addView(chainText)
        gaugeCard.addView(scoreRow)
        rail.addView(gaugeCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        val hullCard = card(a)
        val hullTop = Ui.hRow(a)
        val hullIcon = Ui.icon(a, R.drawable.ic_shield, 13f, Pal.slate300)
        val hullLabel = Ui.text(a, a.getString(R.string.pressure_system), 11f, Pal.slate300, Fonts.sans(a), bold = true)
        val hullPct = Ui.text(a, "", 12f, Pal.lime300, Fonts.mono(a), bold = true)
        val hullLeft = Ui.hRow(a)
        hullLeft.addView(hullIcon)
        hullLeft.addView(Ui.spacer(a, 5, 0))
        hullLeft.addView(hullLabel)
        hullTop.addView(hullLeft, LinearLayout.LayoutParams(0, WRAP, 1f))
        hullTop.addView(hullPct)
        hullCard.addView(hullTop)
        val hullBar = BarView(a)
        hullCard.addView(hullBar, LinearLayout.LayoutParams(MATCH, d(a, 8f)).apply { topMargin = d(a, 6f) })
        rail.addView(hullCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        val objCard = card(a)
        objCard.addView(sectionLabel(a, a.getString(R.string.objectives_title)))
        val objectives = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        objCard.addView(objectives, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 2f) })
        rail.addView(objCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        // Tool segmented selector
        val toolCard = card(a)
        toolCard.addView(sectionLabel(a, a.getString(R.string.btn_rotate) + " / " + a.getString(R.string.btn_invert)))
        val toolWrap = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundedBg(a, Pal.slate900, 22f)
            setPadding(d(a, 4f), d(a, 4f), d(a, 4f), d(a, 4f))
        }
        val rotateSel = Ui.hRow(a)
        val invertSel = Ui.hRow(a)

        fun fillSegment(target: LinearLayout, iconRes: Int, label: String) {
            target.removeAllViews()
            target.gravity = Gravity.CENTER
            target.setPadding(d(a, 6f), d(a, 9f), d(a, 6f), d(a, 9f))
            target.addView(Ui.icon(a, iconRes, 15f, Pal.slate200))
            target.addView(Ui.spacer(a, 6, 0))
            target.addView(Ui.text(a, label, 11f, Pal.slate200, Fonts.sans(a), bold = true))
        }

        Ui.attachClick(rotateSel) { a.toolMode = ToolMode.ROTATE; refresh() }
        Ui.attachClick(invertSel) { a.toolMode = ToolMode.INVERT; refresh() }
        toolWrap.addView(rotateSel, LinearLayout.LayoutParams(0, WRAP, 1f))
        toolWrap.addView(invertSel, LinearLayout.LayoutParams(0, WRAP, 1f))
        toolCard.addView(toolWrap, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 8f) })
        rail.addView(toolCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        // Undo / hint
        val actionRow = Ui.hRow(a)
        val undo = Ui.button(a, a.getString(R.string.btn_undo), Pal.glass2, Pal.slate100, R.drawable.ic_undo_2,
            stroke = Color.argb(80, 148, 163, 184), cornerDp = 22f, sizeSp = 12f, padH = 12f, padV = 12f) { a.undo() }
        val hint = Ui.button(a, a.getString(R.string.btn_hint), Pal.glass2, Pal.amber300, R.drawable.ic_help_circle,
            stroke = Color.argb(80, 245, 158, 11), cornerDp = 22f, sizeSp = 12f, padH = 12f, padV = 12f) { a.hint() }
        actionRow.addView(undo, LinearLayout.LayoutParams(0, WRAP, 1f))
        actionRow.addView(Ui.spacer(a, 8, 0))
        actionRow.addView(hint, LinearLayout.LayoutParams(0, WRAP, 1f))
        rail.addView(actionRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        val valve = Ui.button(a, "", Pal.glass2, Pal.slate200, R.drawable.ic_gauge,
            stroke = Color.argb(90, 148, 163, 184), cornerDp = 24f, sizeSp = 12f, padH = 14f, padV = 14f) {
            a.toggleFlow()
        }
        rail.addView(valve, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        // Settings card with circular toggles
        val settings = card(a)
        settings.addView(sectionLabel(a, a.getString(R.string.settings_title)))
        val settingsRow = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        settingsRow.setPadding(0, d(a, 8f), 0, 0)

        val themeIcon = Ui.icon(a, R.drawable.ic_droplets, 16f, Pal.amber300)
        val soundIcon = Ui.icon(a, R.drawable.ic_volume_2, 16f, Pal.slate200)
        val hapticsIcon = Ui.icon(a, R.drawable.ic_vibrate, 16f, Pal.slate200)
        val indexIcon = Ui.icon(a, R.drawable.ic_book_open, 16f, Pal.slate200)

        fun settingButton(icon: ImageView, label: String, onClick: () -> Unit): LinearLayout {
            val col = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(d(a, 4f), d(a, 4f), d(a, 4f), d(a, 2f))
            }
            val circle = FrameLayout(a).apply {
                layoutParams = LinearLayout.LayoutParams(d(a, 44f), d(a, 44f))
                background = Ui.ovalBg(a, Pal.glass2, Color.argb(76, 148, 163, 184), 1f)
            }
            (icon.parent as? ViewGroup)?.removeView(icon)
            circle.addView(icon, FrameLayout.LayoutParams(d(a, 19f), d(a, 19f), Gravity.CENTER))
            col.addView(circle)
            col.addView(Ui.text(a, label, 8f, Pal.slate400, Fonts.sans(a), bold = true).apply {
                letterSpacing = 0.1f
                gravity = Gravity.CENTER
                setPadding(0, d(a, 4f), 0, 0)
            })
            Ui.attachClick(col, onClick)
            return col
        }

        settingsRow.addView(settingButton(themeIcon, a.getString(R.string.theme_short)) { a.cycleTheme() }, LinearLayout.LayoutParams(0, WRAP, 1f))
        settingsRow.addView(settingButton(soundIcon, a.getString(R.string.sound_short)) { a.toggleMute() }, LinearLayout.LayoutParams(0, WRAP, 1f))
        settingsRow.addView(settingButton(hapticsIcon, a.getString(R.string.haptics_short)) { a.toggleHaptics() }, LinearLayout.LayoutParams(0, WRAP, 1f))
        settingsRow.addView(settingButton(indexIcon, a.getString(R.string.index_short)) { a.goLevelSelect() }, LinearLayout.LayoutParams(0, WRAP, 1f))
        settings.addView(settingsRow)

        val themeLine = Ui.text(a, "", 10f, Pal.slate400, Fonts.mono(a)).apply {
            setPadding(0, d(a, 8f), 0, 0)
            letterSpacing = 0.08f
        }
        settings.addView(themeLine)
        rail.addView(settings, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = d(a, 9f) })

        rail.addView(
            Ui.text(a, a.getString(R.string.controls_hint), 9.5f, Pal.slate400, Fonts.sans(a)).apply {
                setPadding(0, d(a, 2f), 0, 0)
            }
        )

        val register: (() -> Unit) -> Unit = { block ->
            if (embedded) panelRefreshers.add(block) else refreshers.add(block)
        }
        register {
            val lvl = a.level
            val kind = when {
                lvl.isDaily -> a.getString(R.string.play_daily_challenge)
                lvl.isProcedural -> a.getString(R.string.play_endless)
                else -> a.getString(R.string.play_chamber_fmt, lvl.code)
            }
            meta.text = a.getString(R.string.play_meta_fmt, kind, lvl.cols, lvl.rows, lvl.difficulty)
            name.text = lvl.name
            sub.text = lvl.subtitle

            gauge.set(
                a.sim.pressurePercent,
                a.sim.leaks.isNotEmpty() || a.sim.mixingCells.isNotEmpty(),
                a.sim.isWon
            )
            Ui.setStars(starsRow, a.projectedStars(), 15f)
            movesText.text = "${a.moves}/${lvl.moveLimit}"
            parText.text = a.getString(R.string.stars_par_fmt, lvl.parMoves)
            timeText.text = Ui.fmtTime(a.elapsedSec)
            scoreText.text = a.getString(R.string.score_fmt, Ui.fmtXp(a.runScore))
            chainText.text = if (a.combo >= 2) a.getString(R.string.chain_fmt, a.combo) else a.getString(R.string.chain_ready)
            chainText.setTextColor(if (a.combo >= 2) Pal.emerald400 else Pal.slate500)

            val p = a.pressure
            hullPct.text = a.getString(R.string.hull_short_fmt, p.toInt())
            val lowP = p < 35f
            hullPct.setTextColor(if (lowP) Pal.rose400 else if (p < 65f) Pal.amber300 else Pal.lime300)
            hullLabel.setTextColor(
                if (a.sim.corrodedCells.isNotEmpty() || a.sim.acidSpills.isNotEmpty()) Pal.lime300 else Pal.slate300
            )
            hullIcon.imageTintList = ColorStateList.valueOf(
                if (lowP) Pal.rose400 else if (p < 65f) Pal.amber300 else Pal.slate300
            )
            hullBar.progress = p
            hullBar.fillColor = when {
                lowP -> Pal.rose500
                p < 65f -> Pal.amber400
                a.sim.acidSpills.isNotEmpty() || a.sim.corrodedCells.isNotEmpty() -> Pal.lime400
                else -> Pal.emerald400
            }

            fillObjectives(a, objectives)

            rotateSel.background = Ui.roundedBg(
                a,
                if (a.toolMode == ToolMode.ROTATE) Pal.amber500 else Color.TRANSPARENT,
                18f
            )
            invertSel.background = Ui.roundedBg(
                a,
                if (a.toolMode == ToolMode.INVERT) Pal.sky500 else Color.TRANSPARENT,
                18f
            )
            fillSegment(rotateSel, R.drawable.ic_rotate_cw, a.getString(R.string.btn_rotate))
            fillSegment(invertSel, R.drawable.ic_arrow_left_right, a.getString(R.string.btn_invert))
            (rotateSel.getChildAt(2) as? TextView)?.setTextColor(
                if (a.toolMode == ToolMode.ROTATE) Pal.slate950 else Pal.slate400
            )
            (invertSel.getChildAt(2) as? TextView)?.setTextColor(
                if (a.toolMode == ToolMode.INVERT) Pal.slate950 else Pal.slate400
            )
            (rotateSel.getChildAt(0) as? ImageView)?.imageTintList = ColorStateList.valueOf(
                if (a.toolMode == ToolMode.ROTATE) Pal.slate950 else Pal.slate400
            )
            (invertSel.getChildAt(0) as? ImageView)?.imageTintList = ColorStateList.valueOf(
                if (a.toolMode == ToolMode.INVERT) Pal.slate950 else Pal.slate400
            )

            undo.alpha = if (a.history.isEmpty()) 0.4f else 1f
            undo.isEnabled = a.history.isNotEmpty()

            valve.setBackground(
                Ui.roundedBg(
                    a,
                    if (a.flowEnabled) Color.argb(120, 8, 47, 73) else Pal.glass2,
                    24f,
                    if (a.flowEnabled) Color.argb(140, 14, 165, 233) else Color.argb(90, 148, 163, 184),
                    1.5f
                )
            )
            (valve.getChildAt(2) as? TextView)?.text =
                a.getString(if (a.flowEnabled) R.string.valve_open else R.string.valve_closed)
            (valve.getChildAt(2) as? TextView)?.setTextColor(if (a.flowEnabled) Pal.sky200 else Pal.slate200)

            soundIcon.setImageResource(if (a.save.muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2)
            soundIcon.imageTintList = ColorStateList.valueOf(if (a.save.muted) Pal.slate500 else Pal.slate200)
            hapticsIcon.imageTintList = ColorStateList.valueOf(if (a.save.haptics) Pal.lime300 else Pal.slate500)
            themeLine.text = a.getString(
                R.string.surface_short_fmt,
                a.getString(
                    when (a.save.theme) {
                        SurfaceTheme.VAULT -> R.string.theme_vault
                        SurfaceTheme.BLUEPRINT -> R.string.theme_blueprint
                        SurfaceTheme.TITANIUM -> R.string.theme_titanium
                    }
                ).uppercase()
            )
        }

        refresh()
        return rail
    }

    private fun fillObjectives(a: MainActivity, container: LinearLayout) {
        container.removeAllViews()
        val sim = a.sim

        fun row(iconRes: Int, iconTint: Int, label: String, value: String, valueColor: Int) {
            val r = Ui.hRow(a)
            r.setPadding(0, d(a, 7f), 0, 0)
            val left = Ui.hRow(a)
            left.addView(Ui.icon(a, iconRes, 15f, iconTint))
            left.addView(Ui.spacer(a, 7, 0))
            left.addView(Ui.text(a, label, 12f, Pal.slate300, Fonts.sans(a)))
            r.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
            r.addView(Ui.text(a, value, 11f, valueColor, Fonts.mono(a), bold = true))
            container.addView(r)
        }

        val sealed = a.sealedDrains()
        val active = a.activeDrains()
        row(
            R.drawable.ic_droplets,
            if (sim.allDrainsSatisfied) Pal.emerald400 else Pal.sky400,
            a.getString(R.string.objective_drains),
            "$sealed/$active " + a.getString(if (sim.allDrainsSatisfied) R.string.state_sealed else R.string.state_open),
            if (sim.allDrainsSatisfied) Pal.emerald400 else Pal.slate200
        )

        val allLive = sim.totalPipeTiles == 0 || sim.pressurizedTileCount == sim.totalPipeTiles
        row(
            R.drawable.ic_gauge,
            if (allLive) Pal.emerald400 else Pal.amber300,
            a.getString(R.string.objective_conduits),
            if (allLive) a.getString(R.string.state_all_live)
            else a.getString(R.string.state_dead_fmt, sim.totalPipeTiles - sim.pressurizedTileCount),
            if (allLive) Pal.emerald400 else Pal.amber300
        )

        if (sim.turbinesTotal > 0) {
            row(
                R.drawable.ic_wind,
                if (sim.allTurbinesSatisfied) Pal.emerald400 else Pal.amber400,
                a.getString(R.string.objective_turbines),
                "${sim.turbinesPowered}/${sim.turbinesTotal} " + a.getString(if (sim.allTurbinesSatisfied) R.string.state_active else R.string.state_idle),
                if (sim.allTurbinesSatisfied) Pal.emerald400 else Pal.slate200
            )
        }

        if (sim.corrodedCells.isNotEmpty()) {
            row(
                R.drawable.ic_flame, Pal.lime400,
                a.getString(R.string.objective_corrosion),
                a.getString(R.string.state_corroded_fmt, sim.corrodedCells.size), Pal.lime400
            )
        } else if (sim.acidSpills.isNotEmpty()) {
            row(
                R.drawable.ic_flame, Pal.lime400,
                a.getString(R.string.objective_acid),
                a.getString(R.string.state_corroding_fmt, sim.acidSpills.size), Pal.lime400
            )
        } else if (sim.leaks.isEmpty()) {
            row(
                R.drawable.ic_check_circle_2, Pal.emerald400,
                a.getString(R.string.objective_leaks),
                a.getString(R.string.state_clear), Pal.emerald400
            )
        } else {
            row(
                R.drawable.ic_alert_triangle, Pal.rose400,
                a.getString(R.string.objective_leaks),
                a.getString(R.string.state_spraying_fmt, sim.leaks.size), Pal.rose400
            )
        }

        if (a.level.sources.any { it.fluid == FluidType.AMBER } && sim.mixingCells.isNotEmpty()) {
            row(
                R.drawable.ic_alert_triangle, Pal.fuchsia400,
                a.getString(R.string.objective_mixing),
                a.getString(R.string.state_fault_fmt, sim.mixingCells.size), Pal.fuchsia400
            )
        }
    }

    fun refresh() {
        board.bind(
            game.level,
            game.tiles,
            game.sim,
            game.hintCell,
            game.save.theme,
            game.toolMode,
            game.screen == GameScreen.PLAYING && !game.sim.isWon,
            game.resetKey
        )
        refreshers.forEach { it() }
        panelRefreshers.forEach { it() }
    }

    fun openHudPanel() {
        val a = game
        val overlay = FrameLayout(a).apply {
            setBackgroundColor(Color.argb(200, 3, 8, 16))
            isClickable = true
            setOnClickListener { closeHudPanel() }
        }
        val cardView = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundedBg(a, Pal.bgDeep, 26f, Color.argb(90, 148, 163, 184), 1f)
            isClickable = true
        }

        val handleWrap = FrameLayout(a).apply { setPadding(0, d(a, 10f), 0, d(a, 2f)) }
        handleWrap.addView(
            View(a).apply { setBackgroundColor(Color.argb(130, 148, 163, 184)) },
            FrameLayout.LayoutParams(d(a, 44f), d(a, 4f), Gravity.CENTER)
        )
        cardView.addView(handleWrap, LinearLayout.LayoutParams(MATCH, WRAP))

        val headerRow = Ui.hRow(a)
        headerRow.setPadding(d(a, 18f), d(a, 4f), d(a, 12f), d(a, 4f))
        headerRow.addView(
            Ui.text(a, a.getString(R.string.hud_hardware), 11f, Pal.amber300, Fonts.mono(a), bold = true).apply {
                letterSpacing = 0.24f
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        headerRow.addView(
            Ui.circleButton(a, R.drawable.ic_x, 48f, Pal.glass, Pal.slate200, stroke = Color.argb(80, 148, 163, 184)) {
                closeHudPanel()
            }.apply { contentDescription = a.getString(R.string.guide_close) }
        )
        cardView.addView(headerRow)

        panelRefreshers = mutableListOf()
        val rail = makeRail(embedded = true)
        val scroller = ScrollView(a).apply {
            isClickable = true
            addView(rail)
        }
        cardView.addView(scroller, LinearLayout.LayoutParams(MATCH, 0, 1f))

        overlay.addView(
            cardView,
            FrameLayout.LayoutParams(MATCH, (a.resources.displayMetrics.heightPixels * 0.84f).toInt()).apply {
                gravity = Gravity.BOTTOM
            }
        )
        a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        a.hudPanel = overlay

        cardView.translationY = d(a, 48f).toFloat()
        cardView.alpha = 0f
        cardView.animate().translationY(0f).alpha(1f).setDuration(230)
            .setInterpolator(DecelerateInterpolator()).start()
        refresh()
    }

    fun closeHudPanel() {
        val panel = game.hudPanel ?: return
        game.overlayHost.removeView(panel)
        game.hudPanel = null
        panelRefreshers = mutableListOf()
    }
}

// ---------------------------------------------------------------------------- overlays

private fun statTile(a: MainActivity, value: String, label: String, valueColor: Int = Pal.slate100): LinearLayout {
    val col = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = Ui.roundedBg(a, Color.argb(170, 18, 38, 63), 14f, Color.argb(60, 148, 163, 184), 1f)
        setPadding(d(a, 8f), d(a, 10f), d(a, 8f), d(a, 10f))
    }
    col.addView(Ui.text(a, value, 18f, valueColor, Fonts.mono(a), bold = true).apply { gravity = Gravity.CENTER })
    col.addView(Ui.text(a, label.uppercase(), 9f, Pal.slate400, Fonts.sans(a), bold = true).apply {
        letterSpacing = 0.12f
        gravity = Gravity.CENTER
        setPadding(0, d(a, 3f), 0, 0)
    })
    return col
}

private fun overlayCard(a: MainActivity, fill: Int = Pal.dialog, stroke: Int = Color.argb(110, 245, 158, 11)): LinearLayout =
    LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Ui.roundedBg(a, fill, 26f, stroke, 1.5f)
        setPadding(d(a, 22f), d(a, 22f), d(a, 22f), d(a, 22f))
        elevation = d(a, 12f).toFloat()
    }

private fun addModal(a: MainActivity, overlay: FrameLayout, cardView: LinearLayout, maxWidth: Float = 420f) {
    val screenWidthDp = Ui.widthDp(a)
    val widthPx = d(a, min(screenWidthDp - 32f, maxWidth))
    overlay.addView(cardView, FrameLayout.LayoutParams(widthPx, WRAP).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(cardView)
}

private fun overlayScrim(a: MainActivity, alpha: Int): FrameLayout =
    FrameLayout(a).apply {
        setBackgroundColor(Color.argb(alpha, 3, 8, 16))
        isClickable = true
    }

fun buildSummaryOverlay(a: MainActivity): View {
    val summary = a.summary ?: return View(a)
    val overlay = overlayScrim(a, 214)
    val cardView = overlayCard(a)

    cardView.addView(
        Ui.text(
            a, a.getString(R.string.summary_sealed_tag), 10f, Pal.emerald300,
            Fonts.mono(a), bold = true
        ).apply { letterSpacing = 0.24f }
    )
    cardView.addView(
        Ui.text(
            a, a.getString(R.string.summary_sealed_fmt, Ui.fmtXp(summary.scoreEarned)),
            11f, Pal.emerald400, Fonts.mono(a)
        ).apply { setPadding(0, d(a, 4f), 0, 0) }
    )
    cardView.addView(
        Ui.text(a, a.level.name, 26f, Pal.slate50, Fonts.display(a), bold = true).apply {
            setPadding(0, d(a, 8f), 0, 0)
            gravity = Gravity.CENTER
        }
    )

    val stars = Ui.hRow(a)
    stars.gravity = Gravity.CENTER
    stars.setPadding(0, d(a, 16f), 0, 0)
    for (s in 1..3) {
        val star = Ui.starIcon(a, summary.stars >= s, 44f)
        if (s > 1) star.layoutParams = (star.layoutParams as LinearLayout.LayoutParams).apply { marginStart = d(a, 12f) }
        stars.addView(star)
        if (summary.stars >= s) Ui.popIn(star, s * 90L)
    }
    cardView.addView(stars)

    val stats = Ui.hRow(a)
    stats.setPadding(0, d(a, 16f), 0, 0)
    stats.addView(statTile(a, "${summary.moves}/${summary.moveLimit}", a.getString(R.string.label_moves)), LinearLayout.LayoutParams(0, WRAP, 1f))
    stats.addView(Ui.spacer(a, 8, 0))
    stats.addView(
        statTile(a, a.getString(R.string.hull_short_fmt, summary.pressureLeft), a.getString(R.string.label_pressure), Pal.lime300),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    stats.addView(Ui.spacer(a, 8, 0))
    stats.addView(statTile(a, Ui.fmtTime(summary.timeSec), a.getString(R.string.label_time)), LinearLayout.LayoutParams(0, WRAP, 1f))
    cardView.addView(stats)

    if (summary.unlockedAwards.isNotEmpty()) {
        cardView.addView(
            Ui.text(
                a,
                a.getString(R.string.medal_unlocked_fmt, summary.unlockedAwards.joinToString(" · ") { it.title }),
                11f, Pal.amber300, Fonts.sans(a)
            ).apply { setPadding(0, d(a, 12f), 0, 0); gravity = Gravity.CENTER }
        )
    }

    val nextLabel: Int
    val nextAction: () -> Unit
    when {
        a.level.isProcedural && !a.level.isDaily -> {
            nextLabel = R.string.btn_next_chamber_caps
            nextAction = { a.startEndless(a.level.difficulty) }
        }
        a.nextCampaignExists() -> {
            nextLabel = R.string.btn_next_level_caps
            nextAction = { a.startCampaign(a.level.id + 1) }
        }
        else -> {
            nextLabel = R.string.btn_all_levels_caps
            nextAction = { a.goLevelSelect() }
        }
    }
    cardView.addView(
        Ui.primaryButton(a, a.getString(nextLabel), R.drawable.ic_arrow_right) { nextAction() },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 18f) }
    )
    cardView.addView(
        Ui.secondaryButton(a, a.getString(R.string.btn_replay_caps), R.drawable.ic_refresh_cw) { a.resetLevel() },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 9f) }
    )

    addModal(a, overlay, cardView)
    return overlay
}

fun buildBreachOverlay(a: MainActivity): View {
    val outOfMoves = a.gameOverReason == FailReason.OUT_OF_MOVES
    val overlay = overlayScrim(a, 224)
    val cardView = overlayCard(
        a,
        if (outOfMoves) Pal.dialog else Pal.dialogBreach,
        if (outOfMoves) Color.argb(130, 251, 191, 36) else Color.argb(130, 163, 230, 53)
    )
    cardView.addView(
        Ui.text(
            a,
            a.getString(if (outOfMoves) R.string.breach_tag_moves else R.string.breach_tag),
            10f,
            if (outOfMoves) Pal.amber300 else Pal.lime400,
            Fonts.mono(a), bold = true
        ).apply { letterSpacing = 0.2f }
    )
    cardView.addView(
        Ui.text(
            a,
            a.getString(if (outOfMoves) R.string.breach_title_moves else R.string.breach_title),
            26f, Pal.slate50, Fonts.display(a), bold = true
        ).apply {
            setPadding(0, d(a, 8f), 0, 0)
            gravity = Gravity.CENTER
        }
    )
    cardView.addView(
        Ui.text(
            a,
            a.getString(if (outOfMoves) R.string.breach_body_moves else R.string.breach_body),
            12f, Pal.slate300, Fonts.sans(a)
        ).apply {
            setLineSpacing(d(a, 3f).toFloat(), 1.1f)
            setPadding(0, d(a, 10f), 0, 0)
        }
    )
    cardView.addView(
        Ui.primaryButton(
            a, a.getString(R.string.btn_retry_caps), R.drawable.ic_refresh_cw,
            if (outOfMoves) Ui.AMBER_GRADIENT else Ui.LIME_GRADIENT
        ) {
            a.resetLevel()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 18f) }
    )
    cardView.addView(
        Ui.secondaryButton(a, a.getString(R.string.btn_levels_caps), R.drawable.ic_book_open) { a.goLevelSelect() },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 9f) }
    )

    addModal(a, overlay, cardView, 440f)
    return overlay
}

fun buildGuideOverlay(a: MainActivity): View {
    val overlay = overlayScrim(a, 214)
    overlay.setOnClickListener { a.showGuide = false; a.renderOverlays() }
    val cardView = overlayCard(a, Pal.dialogAlt, Color.argb(80, 148, 163, 184))

    val headerRow = Ui.hRow(a)
    headerRow.addView(
        Ui.text(a, a.getString(R.string.guide_title), 20f, Pal.slate50, Fonts.display(a), bold = true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    headerRow.addView(
        Ui.circleButton(a, R.drawable.ic_x, 48f, Pal.glass, Pal.slate200, stroke = Color.argb(80, 148, 163, 184)) {
            a.showGuide = false
            a.renderOverlays()
        }.apply { contentDescription = a.getString(R.string.close_guide) }
    )
    cardView.addView(headerRow)
    cardView.addView(Ui.divider(a).apply { setPadding(0, d(a, 10f), 0, 0) })

    fun guideBlock(iconRes: Int, iconTint: Int, title: String, body: String, titleColor: Int) {
        val block = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, d(a, 12f), 0, 0)
        }
        val row = Ui.hRow(a)
        row.addView(Ui.icon(a, iconRes, 15f, iconTint))
        row.addView(Ui.spacer(a, 7, 0))
        row.addView(Ui.text(a, title, 12f, titleColor, Fonts.sans(a), bold = true))
        block.addView(row)
        block.addView(Ui.text(a, body, 11f, Pal.slate400, Fonts.sans(a)).apply {
            setLineSpacing(d(a, 3f).toFloat(), 1.1f)
            setPadding(0, d(a, 4f), 0, 0)
        })
        cardView.addView(block)
    }

    guideBlock(R.drawable.ic_arrow_left_right, Pal.sky300, a.getString(R.string.guide_invert_title), a.getString(R.string.guide_invert_body), Pal.sky300)
    guideBlock(R.drawable.ic_flame, Pal.lime300, a.getString(R.string.guide_acid_title), a.getString(R.string.guide_acid_body), Pal.lime300)
    guideBlock(R.drawable.ic_shield, Pal.slate300, a.getString(R.string.guide_titanium_title), a.getString(R.string.guide_titanium_body), Pal.slate200)
    guideBlock(R.drawable.ic_wind, Pal.amber300, a.getString(R.string.guide_turbine_title), a.getString(R.string.guide_turbine_body), Pal.amber300)
    guideBlock(R.drawable.ic_lock, Pal.slate400, a.getString(R.string.guide_anchor_title), a.getString(R.string.guide_anchor_body), Pal.slate100)
    guideBlock(R.drawable.ic_droplets, Pal.emerald400, a.getString(R.string.guide_flow_title), a.getString(R.string.guide_flow_body), Pal.emerald300)

    cardView.addView(
        Ui.primaryButton(a, a.getString(R.string.guide_close)) {
            a.showGuide = false
            a.renderOverlays()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 16f) }
    )

    val scroll = ScrollView(a).apply {
        isClickable = true
        addView(cardView)
    }
    val widthPx = d(a, min(Ui.widthDp(a) - 32f, 620f))
    val heightPx = (a.resources.displayMetrics.heightPixels * 0.84f).toInt()
    overlay.addView(scroll, FrameLayout.LayoutParams(widthPx, heightPx).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(scroll)
    return overlay
}

fun buildAwardsOverlay(a: MainActivity): View {
    val overlay = overlayScrim(a, 214)
    overlay.setOnClickListener { a.showAwards = false; a.renderOverlays() }
    val cardView = overlayCard(a, Pal.dialogAlt, Color.argb(80, 148, 163, 184))

    val headerRow = Ui.hRow(a)
    val headCol = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    headCol.addView(Ui.text(a, a.getString(R.string.medals_title), 20f, Pal.slate50, Fonts.display(a), bold = true))
    headCol.addView(
        Ui.text(
            a,
            a.getString(R.string.medals_stats_fmt, a.rank().title, Ui.fmtXp(a.save.totalScore), Ui.fmtXp(a.rank().nextAt)),
            11f, Pal.slate400, Fonts.sans(a)
        )
    )
    headerRow.addView(headCol, LinearLayout.LayoutParams(0, WRAP, 1f))
    headerRow.addView(
        Ui.circleButton(a, R.drawable.ic_x, 48f, Pal.glass, Pal.slate200, stroke = Color.argb(80, 148, 163, 184)) {
            a.showAwards = false
            a.renderOverlays()
        }.apply { contentDescription = a.getString(R.string.close_medals) }
    )
    cardView.addView(headerRow)
    cardView.addView(Ui.divider(a).apply { setPadding(0, d(a, 10f), 0, 0) })

    for (achievement in Storage.ACHIEVEMENTS) {
        val unlocked = a.save.achievements.contains(achievement.id)
        val row = Ui.hRow(a)
        row.setPadding(0, d(a, 10f), 0, d(a, 10f))
        row.addView(Ui.icon(a, R.drawable.ic_award, 16f, if (unlocked) Pal.amber300 else Pal.slate700))
        row.addView(Ui.spacer(a, 8, 0))
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(a, achievement.title, 12f, if (unlocked) Pal.amber300 else Pal.slate500, Fonts.sans(a), bold = true))
        col.addView(Ui.text(a, achievement.description, 11f, Pal.slate400, Fonts.sans(a)))
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            infoChip(
                a,
                a.getString(if (unlocked) R.string.earned else R.string.locked),
                if (unlocked) R.drawable.ic_check_circle_2 else R.drawable.ic_lock,
                if (unlocked) Pal.emerald400 else Pal.slate600
            )
        )
        cardView.addView(row)
    }

    val scroll = ScrollView(a).apply {
        isClickable = true
        addView(cardView)
    }
    val widthPx = d(a, min(Ui.widthDp(a) - 32f, 540f))
    val heightPx = (a.resources.displayMetrics.heightPixels * 0.84f).toInt()
    overlay.addView(scroll, FrameLayout.LayoutParams(widthPx, heightPx).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(scroll)
    return overlay
}
