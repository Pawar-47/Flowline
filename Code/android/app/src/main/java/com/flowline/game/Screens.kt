package com.flowline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private fun d(a: Context, v: Float): Int = Ui.dp(a, v)

/** Horizontal gradient scrim used behind the title copy (from-[#071221]/92 via/78 to/50). */
class GradientScrim(ctx: Context) : View(ctx) {
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), 0f,
            intArrayOf(
                Color.argb(235, 7, 18, 33),
                Color.argb(199, 7, 18, 33),
                Color.argb(128, 7, 18, 33)
            ),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

/** Small rounded meter used for hull integrity. */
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

// ---------------------------------------------------------------------------- header

fun buildHeader(a: MainActivity): View {
    val wrap = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val header = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(d(a, 16f), d(a, 8f), d(a, 16f), d(a, 8f))
        setBackgroundColor(Pal.topBar)
        minimumHeight = d(a, 52f)
    }
    val brand = Ui.text(a, a.getString(R.string.brand), 20f, Pal.slate100, Fonts.display(a), bold = true).apply {
        isClickable = true
        setOnClickListener { a.goTitle() }
    }
    header.addView(brand)

    if (Ui.widthDp(a) >= 768) {
        val nav = Ui.hRow(a)
        nav.setPadding(d(a, 28f), 0, 0, 0)
        fun navItem(label: String, active: Boolean = false, onClick: () -> Unit) {
            val v = Ui.text(a, label, 13f, if (active) Pal.slate100 else Pal.slate400, Fonts.sans(a)).apply {
                setPadding(d(a, 12f), d(a, 6f), d(a, 12f), d(a, 6f))
                if (active) paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                isClickable = true
                setOnClickListener { onClick() }
            }
            nav.addView(v)
        }
        navItem(
            a.getString(R.string.nav_campaign),
            active = a.screen == GameScreen.PLAYING && !a.level.isProcedural
        ) {
            a.startCampaign(if (a.screen == GameScreen.PLAYING && !a.level.isProcedural) a.level.id else 1)
        }
        navItem(a.getString(R.string.nav_levels), active = a.screen == GameScreen.LEVEL_SELECT) { a.goLevelSelect() }
        navItem(a.getString(R.string.nav_daily), active = a.screen == GameScreen.PLAYING && a.level.isDaily) { a.startDaily() }
        navItem(
            a.getString(R.string.nav_endless),
            active = a.screen == GameScreen.PLAYING && a.level.isProcedural && !a.level.isDaily
        ) { a.startEndless("Master") }
        navItem(a.getString(R.string.nav_mechanics)) { a.showGuide = true; a.renderOverlays() }
        header.addView(nav)
    }

    header.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))

    val showingPlay = a.screen == GameScreen.PLAYING || a.screen == GameScreen.GAME_OVER
    if (showingPlay) {
        header.addView(
            Ui.button(
                a, a.getString(R.string.btn_reset), Pal.amber500, Pal.slate950,
                R.drawable.ic_rotate_ccw, sizeSp = 12f, padH = 14f, padV = 9f
            ) { a.resetLevel() }
        )
    } else {
        header.addView(
            Ui.button(
                a, a.getString(R.string.btn_play), Pal.amber500, Pal.slate950,
                R.drawable.ic_play_filled, sizeSp = 12f, padH = 14f, padV = 9f
            ) { a.startCampaign(6) }
        )
    }
    wrap.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
    wrap.addView(View(a).apply { setBackgroundColor(Color.argb(230, 30, 41, 59)) }, LinearLayout.LayoutParams(MATCH, d(a, 1f)))
    return wrap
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
    root.addView(board, FrameLayout.LayoutParams(MATCH, MATCH).apply {
        setMargins(d(a, 12f), d(a, 12f), d(a, 12f), d(a, 12f))
    })

    root.addView(GradientScrim(a), FrameLayout.LayoutParams(MATCH, MATCH))

    val content = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(d(a, 24f), 0, d(a, 24f), 0)
    }

    val rankLine = Ui.text(
        a,
        a.getString(
            R.string.title_rank_line_fmt,
            a.rank().title,
            a.totalCampaignStars(),
            Levels.CAMPAIGN_LEVELS.size * 3
        ),
        12f, Pal.amber300, Fonts.sans(a)
    )
    content.addView(rankLine)

    val headline = Ui.text(a, a.getString(R.string.title_headline), 34f, Pal.slate50, Fonts.display(a), true).apply {
        setLineSpacing(0f, 1.02f)
        setPadding(0, d(a, 12f), 0, 0)
        maxWidth = d(a, 420f)
    }
    content.addView(headline)

    val body = Ui.text(a, a.getString(R.string.title_body), 14f, Pal.slate300, Fonts.sans(a)).apply {
        setLineSpacing(d(a, 4f).toFloat(), 1.1f)
        setPadding(0, d(a, 16f), 0, 0)
        maxWidth = d(a, 380f)
    }
    content.addView(body)

    val gap = View(a).apply { layoutParams = LinearLayout.LayoutParams(MATCH, d(a, 28f)) }
    content.addView(gap)

    val row1 = Ui.hRow(a)
    row1.addView(
        Ui.button(a, a.getString(R.string.btn_start_campaign), Pal.amber500, Pal.slate950, R.drawable.ic_play_filled, sizeSp = 14f, padH = 20f, padV = 12f) {
            a.startCampaign(1)
        }
    )
    row1.addView(Ui.spacer(a, 12, 0))
    row1.addView(
        Ui.button(a, a.getString(R.string.btn_level06_tribute), Color.argb(191, 15, 23, 42), Pal.slate100, stroke = Color.argb(178, 100, 116, 139), sizeSp = 13f, padH = 16f, padV = 11f) {
            a.startCampaign(6)
        }
    )
    content.addView(row1)

    val row2 = Ui.hRow(a)
    row2.setPadding(0, d(a, 10f), 0, 0)
    row2.addView(
        Ui.button(
            a, a.getString(R.string.btn_acid_trench), Color.argb(102, 26, 46, 5), Pal.lime300,
            R.drawable.ic_arrow_right, stroke = Color.argb(128, 163, 230, 53), sizeSp = 13f, padH = 16f, padV = 11f
        ) { a.startCampaign(10) }
    )
    row2.addView(Ui.spacer(a, 12, 0))
    row2.addView(
        Ui.button(a, a.getString(R.string.nav_daily), Color.TRANSPARENT, Pal.slate300, R.drawable.ic_calendar, sizeSp = 13f, padH = 12f, padV = 11f) {
            a.startDaily()
        }
    )
    content.addView(row2)

    root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(content)
    return root
}

// ---------------------------------------------------------------------------- level select

fun buildLevelSelect(a: MainActivity): View {
    val scroll = ScrollView(a)
    scroll.setBackgroundColor(Pal.bg)
    scroll.isFillViewport = true

    val content = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(d(a, 16f), d(a, 20f), d(a, 16f), d(a, 32f))
    }

    content.addView(Ui.text(a, a.getString(R.string.levels_title), 28f, Pal.slate50, Fonts.display(a), true))
    content.addView(
        Ui.text(
            a,
            a.getString(
                R.string.levels_stats_fmt,
                a.rank().title,
                Ui.fmtXp(a.save.totalScore),
                a.totalCampaignStars(),
                Levels.CAMPAIGN_LEVELS.size * 3,
                a.save.achievements.size,
                Storage.ACHIEVEMENTS.size
            ),
            12f, Pal.slate400, Fonts.sans(a)
        ).apply { setPadding(0, d(a, 4f), 0, d(a, 12f)) }
    )

    // action chips
    val chips = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val chipRow1 = Ui.hRow(a)
    chipRow1.addView(
        Ui.chip(
            a,
            a.getString(R.string.btn_medals_fmt, a.save.achievements.size, Storage.ACHIEVEMENTS.size),
            Color.argb(115, 245, 158, 11), Color.argb(77, 69, 26, 3), Pal.amber200, R.drawable.ic_award
        ) { a.showAwards = true; a.renderOverlays() }
    )
    chipRow1.addView(Ui.spacer(a, 8, 0))
    chipRow1.addView(
        Ui.chip(
            a,
            a.getString(if (a.save.dailyCompletedKey == a.todayKey) R.string.btn_daily_done else R.string.btn_daily_chamber),
            Pal.slate700, Pal.slate900, Pal.slate200, R.drawable.ic_calendar
        ) { a.startDaily() }
    )
    chips.addView(chipRow1)

    val chipRow2 = Ui.hRow(a)
    chipRow2.setPadding(0, d(a, 8f), 0, 0)
    for (diff in listOf("Medium", "Hard", "Master")) {
        if (diff != "Medium") chipRow2.addView(Ui.spacer(a, 8, 0))
        chipRow2.addView(
            Ui.chip(a, diff, Pal.slate700, Pal.slate900, Pal.slate200, R.drawable.ic_shuffle) { a.startEndless(diff) }
        )
    }
    chips.addView(chipRow2)
    content.addView(chips)
    content.addView(Ui.divider(a, Pal.slate800).apply { setPadding(0, d(a, 14f), 0, 0) })

    val columns = when {
        Ui.widthDp(a) >= 900 -> 4
        Ui.widthDp(a) >= 600 -> 3
        else -> 2
    }

    val cardsWrap = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, d(a, 16f), 0, 0)
    }

    val levels = Levels.CAMPAIGN_LEVELS
    var index = 0
    while (index < levels.size) {
        val row = Ui.hRow(a).apply { gravity = Gravity.TOP }
        for (col in 0 until columns) {
            if (index >= levels.size) break
            val lvl = levels[index]
            val card = buildLevelCard(a, lvl)
            val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
            val m = d(a, 5f)
            lp.setMargins(m, m, m, m)
            row.addView(card, lp)
            index++
        }
        cardsWrap.addView(row)
    }
    content.addView(cardsWrap)
    scroll.addView(content)
    Ui.animatePanelIn(content)
    return scroll
}

private fun buildLevelCard(a: MainActivity, lvl: LevelBlueprint): View {
    val rec = a.save.completed[lvl.id]
    val isTribute = lvl.id == 6
    val isAcid = lvl.hasAcidHazards
    val fill = when {
        isTribute -> Pal.cardTribute
        isAcid -> Pal.cardAcid
        else -> Pal.card
    }
    val stroke = when {
        isTribute -> Color.argb(128, 245, 158, 11)
        isAcid -> Color.argb(89, 163, 230, 53)
        else -> Pal.slate800
    }
    val card = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.roundedBg(a, fill, 12f, stroke)
        setPadding(d(a, 14f), d(a, 14f), d(a, 14f), d(a, 12f))
        isClickable = true
        setOnClickListener { a.loadLevel(lvl) }
    }

    val top = Ui.hRow(a)
    val code = Ui.text(
        a,
        "${lvl.code}. ${lvl.difficulty}",
        11f,
        if (isAcid) Pal.lime400 else Pal.amber400,
        Fonts.mono(a), bold = true
    )
    top.addView(code, LinearLayout.LayoutParams(0, WRAP, 1f))
    top.addView(Ui.starRow(a, rec?.stars ?: 0, 12f))
    card.addView(top)

    card.addView(
        Ui.text(a, lvl.name, 15f, Pal.slate100, Fonts.display(a), bold = true).apply {
            setPadding(0, d(a, 6f), 0, 0)
            maxLines = 2
        }
    )
    card.addView(
        Ui.text(a, lvl.subtitle, 11f, Pal.slate400, Fonts.sans(a)).apply {
            setPadding(0, d(a, 4f), 0, 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    )

    val bottom = Ui.hRow(a)
    bottom.setPadding(0, d(a, 10f), 0, 0)
    bottom.addView(
        Ui.text(a, lvl.mechanicTag ?: a.getString(R.string.level_classic), 10f, Pal.slate400, Fonts.sans(a)),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    bottom.addView(
        Ui.text(
            a,
            if (rec != null) a.getString(R.string.level_best_fmt, rec.bestMoves, lvl.parMoves)
            else a.getString(R.string.level_par_fmt, lvl.parMoves),
            10f, Pal.slate300, Fonts.mono(a)
        )
    )
    card.addView(bottom)
    return card
}

// ---------------------------------------------------------------------------- play screen

class PlayScreen(val game: MainActivity) : LinearLayout(game) {

    val board = BoardView(game)
    private val wide = Ui.widthDp(game) >= 1024
    private val refreshers = mutableListOf<() -> Unit>()
    private var panelRefreshers: MutableList<() -> Unit> = mutableListOf()

    private lateinit var stripTitle: TextView
    private lateinit var stripStats: TextView
    private lateinit var stripStars: LinearLayout
    private lateinit var stripMoves: TextView
    private lateinit var toolButton: LinearLayout
    private lateinit var toolIcon: ImageView
    private lateinit var toolLabel: TextView
    private lateinit var undoButton: LinearLayout
    private lateinit var undoIcon: ImageView
    private lateinit var undoLabel: TextView
    private lateinit var audioIcon: ImageView
    private lateinit var audioLabel: TextView

    init {
        orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        setBackgroundColor(Pal.bg)

        board.audio = game.audio
        board.onTileAction = { r, c, gesture -> game.handleTileAction(r, c, gesture) }
        board.contentDescription = game.getString(R.string.board_desc_fmt, game.level.name, game.level.cols, game.level.rows)

        if (wide) {
            addView(board, LinearLayout.LayoutParams(0, MATCH, 1f))
            addView(makeRail(embedded = false))
        } else {
            addView(buildStrip(), LinearLayout.LayoutParams(MATCH, WRAP))
            addView(board, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(buildThumbBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        refresh()
    }

    private fun buildStrip(): View {
        val strip = LinearLayout(game).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(game, 16f), d(game, 6f), d(game, 16f), d(game, 6f))
            setBackgroundColor(Pal.topBar)
            isClickable = true
            setOnClickListener { openHudPanel() }
        }
        val col = LinearLayout(game).apply { orientation = LinearLayout.VERTICAL }
        stripTitle = Ui.text(game, "", 13f, Pal.slate100, Fonts.display(game), bold = true)
        stripStats = Ui.text(game, "", 11f, Pal.slate400, Fonts.sans(game))
        col.addView(stripTitle)
        col.addView(stripStats)
        strip.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))

        val right = Ui.hRow(game)
        stripStars = Ui.starRow(game, 0, 13f)
        right.addView(stripStars)
        right.addView(Ui.spacer(game, 10, 0))
        stripMoves = Ui.text(game, "", 11f, Pal.slate200, Fonts.mono(game), bold = true)
        right.addView(stripMoves)
        strip.addView(right)

        refreshers.add {
            val lvl = game.level
            stripTitle.text = if (lvl.isProcedural) lvl.name else "${lvl.code}. ${lvl.name}"
            val sealed = game.sealedDrains()
            val active = game.activeDrains()
            var stats = game.getString(R.string.drains_fmt, sealed, active)
            if (lvl.hasAcidHazards) stats += " · " + game.getString(R.string.hull_bar_fmt, game.hullIntegrity.toInt())
            if (game.combo >= 2) stats += game.getString(R.string.combo_strip_fmt, game.combo)
            stripStats.text = stats
            Ui.setStars(stripStars, game.projectedStars(), 13f)
            stripMoves.text = game.getString(R.string.moves_fmt, game.moves, lvl.parMoves)
        }
        return strip
    }

    private fun buildThumbBar(): View {
        val bar = LinearLayout(game).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(d(game, 4f), d(game, 6f), d(game, 4f), d(game, 8f))
            setBackgroundColor(Pal.topBar)
        }

        fun thumb(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
            val item = LinearLayout(game).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = d(game, 44f)
                setPadding(d(game, 10f), d(game, 4f), d(game, 10f), d(game, 4f))
                isClickable = true
                setOnClickListener { onClick() }
            }
            item.addView(Ui.icon(game, iconRes, 17f, Pal.slate300))
            item.addView(Ui.text(game, label, 10f, Pal.slate300, Fonts.sans(game)).apply {
                setPadding(0, d(game, 2f), 0, 0)
            })
            return item
        }

        toolButton = thumb(R.drawable.ic_rotate_cw, game.getString(R.string.btn_rotate)) {
            game.toolMode = if (game.toolMode == ToolMode.ROTATE) ToolMode.INVERT else ToolMode.ROTATE
            refresh()
        }
        toolIcon = toolButton.getChildAt(0) as ImageView
        toolLabel = toolButton.getChildAt(1) as TextView
        addThumb(bar, toolButton)

        undoButton = thumb(R.drawable.ic_undo_2, game.getString(R.string.btn_undo)) { game.undo() }
        undoIcon = undoButton.getChildAt(0) as ImageView
        undoLabel = undoButton.getChildAt(1) as TextView
        addThumb(bar, undoButton)

        addThumb(bar, thumb(R.drawable.ic_help_circle, game.getString(R.string.btn_hint)) { game.hint() })
        addThumb(bar, thumb(R.drawable.ic_droplets, game.getString(R.string.btn_theme)) { game.cycleTheme() })

        val audioItem = thumb(if (game.save.muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2, game.getString(R.string.btn_audio)) {
            game.toggleMute()
        }
        audioIcon = audioItem.getChildAt(0) as ImageView
        audioLabel = audioItem.getChildAt(1) as TextView
        addThumb(bar, audioItem)

        addThumb(bar, thumb(R.drawable.ic_book_open, game.getString(R.string.btn_levels)) { game.goLevelSelect() })

        refreshers.add {
            val invert = game.toolMode == ToolMode.INVERT
            toolIcon.setImageResource(if (invert) R.drawable.ic_arrow_left_right else R.drawable.ic_rotate_cw)
            toolIcon.imageTintList = android.content.res.ColorStateList.valueOf(if (invert) Pal.sky400 else Pal.amber400)
            toolLabel.text = game.getString(if (invert) R.string.btn_invert else R.string.btn_rotate)
            toolLabel.setTextColor(if (invert) Pal.sky400 else Pal.amber400)

            val canUndo = game.history.isNotEmpty()
            undoButton.alpha = if (canUndo) 1f else 0.35f
            undoIcon.imageTintList = android.content.res.ColorStateList.valueOf(Pal.slate300)
            undoLabel.setTextColor(Pal.slate300)

            audioIcon.setImageResource(if (game.save.muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2)
        }
        return bar
    }

    private fun addThumb(bar: LinearLayout, item: LinearLayout) {
        bar.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
    }

    private fun makeRail(embedded: Boolean): LinearLayout {
        val a = game
        val rail = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (embedded) Pal.rail else Pal.rail)
            setPadding(d(a, 18f), d(a, 18f), d(a, 18f), d(a, 18f))
            if (!embedded) layoutParams = LinearLayout.LayoutParams(d(a, 336f), MATCH)
        }

        val meta = Ui.text(a, "", 11f, Pal.amber400, Fonts.mono(a))
        val name = Ui.text(a, "", 22f, Pal.slate50, Fonts.display(a), bold = true)
        val sub = Ui.text(a, "", 11f, Pal.slate400, Fonts.sans(a)).apply { maxLines = 3 }
        rail.addView(meta)
        rail.addView(name)
        rail.addView(sub)
        rail.addView(Ui.divider(a).apply { setPadding(0, d(a, 10f), 0, 0) })

        // pressure gauge
        val gauge = PressureGaugeView(a)
        rail.addView(gauge, LinearLayout.LayoutParams(MATCH, d(a, 72f)).apply { topMargin = d(a, 8f) })

        val starsRow = Ui.starRow(a, 0, 15f)
        val movesText = Ui.text(a, "", 11f, Pal.slate100, Fonts.mono(a), bold = true)
        val parText = Ui.text(a, "", 11f, Pal.slate500, Fonts.mono(a))
        val timeText = Ui.text(a, "", 11f, Pal.slate300, Fonts.mono(a))
        val statRow = Ui.hRow(a)
        statRow.addView(starsRow)
        statRow.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        statRow.addView(movesText)
        statRow.addView(parText)
        statRow.addView(Ui.text(a, "·", 11f, Pal.slate700, Fonts.mono(a)).apply {
            setPadding(d(a, 6f), 0, d(a, 6f), 0)
        })
        statRow.addView(timeText)
        rail.addView(statRow)

        val scoreText = Ui.text(a, "", 11f, Pal.slate400, Fonts.sans(a))
        val chainText = Ui.text(a, "", 11f, Pal.slate500, Fonts.sans(a))
        val scoreRow = Ui.hRow(a)
        scoreRow.setPadding(0, d(a, 8f), 0, 0)
        scoreRow.addView(scoreText, LinearLayout.LayoutParams(0, WRAP, 1f))
        scoreRow.addView(chainText)
        rail.addView(scoreRow)

        // hull
        val hullWrap = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val hullTop = Ui.hRow(a)
        val hullIcon = Ui.icon(a, R.drawable.ic_shield, 13f, Pal.slate300)
        val hullLabel = Ui.text(a, a.getString(R.string.hull_integrity), 11f, Pal.slate300, Fonts.sans(a), bold = true)
        val hullPct = Ui.text(a, "", 11f, Pal.lime300, Fonts.mono(a), bold = true)
        val hullLeft = Ui.hRow(a)
        hullLeft.addView(hullIcon)
        hullLeft.addView(Ui.spacer(a, 5, 0))
        hullLeft.addView(hullLabel)
        hullTop.addView(hullLeft, LinearLayout.LayoutParams(0, WRAP, 1f))
        hullTop.addView(hullPct)
        hullWrap.addView(hullTop)
        val hullBar = BarView(a)
        hullWrap.addView(hullBar, LinearLayout.LayoutParams(MATCH, d(a, 8f)).apply { topMargin = d(a, 5f) })
        rail.addView(hullWrap, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 12f) })

        // objectives
        val objectives = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        rail.addView(objectives, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 12f) })

        // tool selector
        val toolWrap = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundedBg(a, Pal.slate900, 8f)
            setPadding(d(a, 4f), d(a, 4f), d(a, 4f), d(a, 4f))
        }
        val rotateSel = Ui.hRow(a)
        val invertSel = Ui.hRow(a)
        fun fillSegment(target: LinearLayout, iconRes: Int, label: String) {
            target.removeAllViews()
            target.gravity = Gravity.CENTER
            target.addView(Ui.icon(a, iconRes, 13f, Pal.slate200))
            target.addView(Ui.spacer(a, 6, 0))
            target.addView(Ui.text(a, label, 11f, Pal.slate200, Fonts.sans(a), bold = true))
        }
        rotateSel.isClickable = true
        rotateSel.setOnClickListener { a.toolMode = ToolMode.ROTATE; refresh() }
        invertSel.isClickable = true
        invertSel.setOnClickListener { a.toolMode = ToolMode.INVERT; refresh() }
        toolWrap.addView(rotateSel, LinearLayout.LayoutParams(0, WRAP, 1f))
        toolWrap.addView(invertSel, LinearLayout.LayoutParams(0, WRAP, 1f))
        rail.addView(toolWrap, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 14f) })

        // undo / hint
        val actionRow = Ui.hRow(a)
        actionRow.setPadding(0, d(a, 8f), 0, 0)
        val undo = Ui.button(a, a.getString(R.string.btn_undo), Pal.slate900, Pal.slate200, R.drawable.ic_undo_2, stroke = Pal.slate700, sizeSp = 11f, padH = 10f, padV = 8f) { a.undo() }
        val hint = Ui.button(a, a.getString(R.string.btn_hint), Pal.slate900, Pal.amber300, R.drawable.ic_help_circle, stroke = Pal.slate700, sizeSp = 11f, padH = 10f, padV = 8f) { a.hint() }
        actionRow.addView(undo, LinearLayout.LayoutParams(0, WRAP, 1f))
        actionRow.addView(Ui.spacer(a, 8, 0))
        actionRow.addView(hint, LinearLayout.LayoutParams(0, WRAP, 1f))
        rail.addView(actionRow)

        // valve toggle
        val valve = Ui.button(a, "", Pal.slate900, Pal.slate200, R.drawable.ic_gauge, stroke = Pal.slate700, sizeSp = 11f, padH = 10f, padV = 9f) {
            a.toggleFlow()
        }
        rail.addView(valve, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = d(a, 8f) })

        // bottom settings
        val bottom = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        bottom.setPadding(0, d(a, 14f), 0, 0)

        val themeBtn = Ui.text(a, "", 11f, Pal.slate300, Fonts.sans(a)).apply {
            isClickable = true
            setOnClickListener { a.cycleTheme() }
        }
        val soundRow = Ui.hRow(a)
        val soundIcon = Ui.icon(a, R.drawable.ic_volume_2, 14f, Pal.slate300)
        val soundLabel = Ui.text(a, "", 11f, Pal.slate300, Fonts.sans(a))
        soundRow.isClickable = true
        soundRow.setOnClickListener { a.toggleMute() }
        soundRow.addView(soundIcon)
        soundRow.addView(Ui.spacer(a, 5, 0))
        soundRow.addView(soundLabel)

        val settingsRow = Ui.hRow(a)
        settingsRow.addView(themeBtn, LinearLayout.LayoutParams(0, WRAP, 1f))
        settingsRow.addView(soundRow)
        bottom.addView(settingsRow)

        val extrasRow = Ui.hRow(a)
        extrasRow.setPadding(0, d(a, 6f), 0, 0)
        val haptics = Ui.text(a, "", 11f, Pal.slate500, Fonts.sans(a)).apply {
            isClickable = true
            setOnClickListener { a.toggleHaptics() }
        }
        val index = Ui.text(a, a.getString(R.string.chamber_index), 11f, Pal.slate500, Fonts.sans(a)).apply {
            isClickable = true
            setOnClickListener { a.goLevelSelect() }
        }
        extrasRow.addView(haptics, LinearLayout.LayoutParams(0, WRAP, 1f))
        extrasRow.addView(index)
        bottom.addView(extrasRow)
        rail.addView(bottom)

        rail.addView(Ui.text(a, a.getString(R.string.controls_hint), 10f, Pal.slate500, Fonts.sans(a)).apply {
            setPadding(0, d(a, 8f), 0, 0)
        })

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

            gauge.set(a.sim.pressurePercent, a.sim.leaks.isNotEmpty() || a.sim.mixingCells.isNotEmpty(), a.sim.isWon)
            Ui.setStars(starsRow, a.projectedStars(), 15f)
            movesText.text = a.moves.toString()
            parText.text = a.getString(R.string.par_fmt, lvl.parMoves)
            timeText.text = Ui.fmtTime(a.elapsedSec)
            scoreText.text = a.getString(R.string.score_fmt, Ui.fmtXp(a.runScore))
            chainText.text = if (a.combo >= 2) a.getString(R.string.chain_fmt, a.combo) else a.getString(R.string.chain_ready)
            chainText.setTextColor(if (a.combo >= 2) Pal.emerald400 else Pal.slate500)

            hullWrap.visibility = if (lvl.hasAcidHazards) View.VISIBLE else View.GONE
            hullPct.text = "${a.hullIntegrity.toInt()}%"
            hullPct.setTextColor(if (a.hullIntegrity < 40f) Pal.rose400 else Pal.lime300)
            hullLabel.setTextColor(if (a.sim.acidSpills.isNotEmpty()) Pal.lime300 else Pal.slate300)
            hullIcon.imageTintList = android.content.res.ColorStateList.valueOf(
                if (a.sim.acidSpills.isNotEmpty()) Pal.lime300 else Pal.slate300
            )
            hullBar.progress = a.hullIntegrity
            hullBar.fillColor = when {
                a.hullIntegrity < 35f -> Pal.rose500
                a.sim.acidSpills.isNotEmpty() -> Pal.lime400
                else -> Pal.emerald400
            }

            fillObjectives(a, objectives)

            // tool selector look
            rotateSel.background = Ui.roundedBg(
                a,
                if (a.toolMode == ToolMode.ROTATE) Pal.amber500 else Color.TRANSPARENT,
                6f
            )
            invertSel.background = Ui.roundedBg(
                a,
                if (a.toolMode == ToolMode.INVERT) Pal.sky500 else Color.TRANSPARENT,
                6f
            )
            fillSegment(rotateSel, R.drawable.ic_rotate_cw, a.getString(R.string.btn_rotate))
            fillSegment(invertSel, R.drawable.ic_arrow_left_right, a.getString(R.string.btn_invert))
            val rotateText = rotateSel.getChildAt(2) as? TextView
            rotateText?.setTextColor(if (a.toolMode == ToolMode.ROTATE) Pal.slate950 else Pal.slate400)
            val invertText = invertSel.getChildAt(2) as? TextView
            invertText?.setTextColor(if (a.toolMode == ToolMode.INVERT) Pal.slate950 else Pal.slate400)
            (rotateSel.getChildAt(0) as? ImageView)?.imageTintList =
                android.content.res.ColorStateList.valueOf(if (a.toolMode == ToolMode.ROTATE) Pal.slate950 else Pal.slate400)
            (invertSel.getChildAt(0) as? ImageView)?.imageTintList =
                android.content.res.ColorStateList.valueOf(if (a.toolMode == ToolMode.INVERT) Pal.slate950 else Pal.slate400)

            undo.alpha = if (a.history.isEmpty()) 0.4f else 1f
            undo.isEnabled = a.history.isNotEmpty()

            valve.setBackground(
                Ui.roundedBg(
                    a,
                    if (a.flowEnabled) Color.argb(128, 8, 47, 73) else Pal.slate900,
                    8f,
                    if (a.flowEnabled) Color.argb(128, 14, 165, 233) else Pal.slate700
                )
            )
            (valve.getChildAt(2) as? TextView)?.text =
                a.getString(if (a.flowEnabled) R.string.valve_open else R.string.valve_closed)
            (valve.getChildAt(2) as? TextView)?.setTextColor(if (a.flowEnabled) Pal.sky200 else Pal.slate200)

            themeBtn.text = a.getString(
                R.string.surface_fmt,
                a.getString(
                    when (a.save.theme) {
                        SurfaceTheme.VAULT -> R.string.theme_vault
                        SurfaceTheme.BLUEPRINT -> R.string.theme_blueprint
                        SurfaceTheme.TITANIUM -> R.string.theme_titanium
                    }
                )
            )
            soundIcon.setImageResource(if (a.save.muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2)
            soundLabel.text = a.getString(if (a.save.muted) R.string.muted else R.string.sound)
            haptics.text = a.getString(R.string.haptics_fmt, a.getString(if (a.save.haptics) R.string.on else R.string.off))
        }

        refresh()
        return rail
    }

    private fun fillObjectives(a: MainActivity, container: LinearLayout) {
        container.removeAllViews()
        val lvl = a.level
        val sim = a.sim

        fun row(iconRes: Int, iconTint: Int, label: String, labelColor: Int, value: String, valueColor: Int) {
            val r = Ui.hRow(a)
            r.setPadding(0, d(a, 4f), 0, 0)
            val left = Ui.hRow(a)
            left.addView(Ui.icon(a, iconRes, 14f, iconTint))
            left.addView(Ui.spacer(a, 6, 0))
            left.addView(Ui.text(a, label, 12f, labelColor, Fonts.sans(a)))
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
            Pal.slate300,
            "$sealed/$active " + a.getString(if (sim.allDrainsSatisfied) R.string.state_sealed else R.string.state_open),
            if (sim.allDrainsSatisfied) Pal.emerald400 else Pal.slate200
        )

        if (sim.turbinesTotal > 0) {
            row(
                R.drawable.ic_wind,
                if (sim.allTurbinesSatisfied) Pal.emerald400 else Pal.amber400,
                a.getString(R.string.objective_turbines),
                Pal.slate300,
                "${sim.turbinesPowered}/${sim.turbinesTotal} " + a.getString(if (sim.allTurbinesSatisfied) R.string.state_active else R.string.state_idle),
                if (sim.allTurbinesSatisfied) Pal.emerald400 else Pal.slate200
            )
        }

        if (sim.acidSpills.isNotEmpty()) {
            row(
                R.drawable.ic_flame, Pal.lime400,
                a.getString(R.string.objective_acid), Pal.slate300,
                a.getString(R.string.state_corroding_fmt, sim.acidSpills.size), Pal.lime400
            )
        } else if (sim.leaks.isEmpty()) {
            row(
                R.drawable.ic_check_circle_2, Pal.emerald400,
                a.getString(R.string.objective_leaks), Pal.slate300,
                a.getString(R.string.state_clear), Pal.emerald400
            )
        } else {
            row(
                R.drawable.ic_alert_triangle, Pal.rose400,
                a.getString(R.string.objective_leaks), Pal.slate300,
                a.getString(R.string.state_spraying_fmt, sim.leaks.size), Pal.rose400
            )
        }

        if (lvl.sources.any { it.fluid == FluidType.AMBER } && sim.mixingCells.isNotEmpty()) {
            row(
                R.drawable.ic_alert_triangle, Pal.fuchsia400,
                a.getString(R.string.objective_mixing), Pal.fuchsia300,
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
            setBackgroundColor(Color.argb(209, 6, 15, 28))
            isClickable = true
            setOnClickListener { closeHudPanel() }
        }
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundedBg(a, Pal.rail, 16f, Pal.slate700)
            isClickable = true
        }
        val headerRow = Ui.hRow(a)
        headerRow.setPadding(d(a, 18f), d(a, 12f), d(a, 12f), d(a, 4f))
        headerRow.addView(
            Ui.text(a, a.getString(R.string.hud_panel_title), 16f, Pal.slate50, Fonts.display(a), bold = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        headerRow.addView(Ui.icon(a, R.drawable.ic_x, 20f, Pal.slate400).apply {
            isClickable = true
            setOnClickListener { closeHudPanel() }
        })
        card.addView(headerRow)
        card.addView(Ui.divider(a, Pal.slate800))

        panelRefreshers = mutableListOf()
        val rail = makeRail(embedded = true)
        val scroller = ScrollView(a).apply { addView(rail) }
        card.addView(scroller, LinearLayout.LayoutParams(MATCH, 0, 1f))

        overlay.addView(card, FrameLayout.LayoutParams(MATCH, (a.resources.displayMetrics.heightPixels * 0.78f).toInt()).apply {
            gravity = Gravity.BOTTOM
        })
        a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        a.hudPanel = overlay
        Ui.animatePanelIn(card)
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

private fun overlayScrim(a: MainActivity, alpha: Int): FrameLayout =
    FrameLayout(a).apply {
        setBackgroundColor(Color.argb(alpha, 6, 15, 28))
        isClickable = true
    }

private fun modalCard(a: MainActivity, maxWidthDp: Float = 420f): LinearLayout {
    return LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.roundedBg(a, Pal.dialog, 16f, Pal.slate700)
        setPadding(d(a, 22f), d(a, 22f), d(a, 22f), d(a, 22f))
    }
}

private fun addCenteredOverlay(a: MainActivity, overlay: FrameLayout, card: LinearLayout) {
    val screenWidthDp = Ui.widthDp(a)
    val widthPx = d(a, min(screenWidthDp - 32f, 420f))
    overlay.addView(card, FrameLayout.LayoutParams(widthPx, WRAP).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(card)
}

fun buildSummaryOverlay(a: MainActivity): View {
    val summary = a.summary ?: return View(a)
    val overlay = overlayScrim(a, 199)
    val card = modalCard(a)

    card.addView(
        Ui.text(
            a, a.getString(R.string.summary_sealed_fmt, Ui.fmtXp(summary.scoreEarned)),
            11f, Pal.emerald400, Fonts.mono(a)
        )
    )
    card.addView(
        Ui.text(a, a.level.name, 28f, Pal.slate50, Fonts.display(a), bold = true).apply {
            setPadding(0, d(a, 6f), 0, 0)
        }
    )

    val stars = Ui.hRow(a)
    stars.gravity = Gravity.CENTER
    stars.setPadding(0, d(a, 18f), 0, 0)
    for (s in 1..3) {
        val star = Ui.starIcon(a, summary.stars >= s, 40f)
        if (s > 1) star.layoutParams = (star.layoutParams as LinearLayout.LayoutParams).apply { marginStart = d(a, 10f) }
        if (summary.stars >= s) {
            star.alpha = 0f
            star.scaleX = 0.4f
            star.scaleY = 0.4f
            star.rotation = -18f
            star.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f)
                .setStartDelay(s * 95L).setDuration(420)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        stars.addView(star)
    }
    card.addView(stars)

    val stats = Ui.hRow(a)
    stats.setPadding(0, d(a, 16f), 0, d(a, 16f))
    fun stat(value: String, label: String, valueColor: Int) {
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        col.addView(Ui.text(a, value, 20f, valueColor, Fonts.mono(a), bold = true))
        col.addView(Ui.text(a, label, 11f, Pal.slate400, Fonts.sans(a)))
        stats.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
    stat(summary.moves.toString(), a.getString(R.string.label_moves), Pal.slate100)
    stat(summary.par.toString(), a.getString(R.string.label_par), Pal.amber300)
    stat(Ui.fmtTime(summary.timeSec), a.getString(R.string.label_time), Pal.slate100)
    card.addView(stats)

    if (summary.unlockedAwards.isNotEmpty()) {
        card.addView(
            Ui.text(
                a,
                a.getString(R.string.medal_unlocked_fmt, summary.unlockedAwards.joinToString(" · ") { it.title }),
                11f, Pal.amber300, Fonts.sans(a)
            ).apply { setPadding(0, d(a, 8f), 0, 0) }
        )
    }

    val actions = Ui.hRow(a)
    actions.gravity = Gravity.CENTER
    actions.setPadding(0, d(a, 18f), 0, 0)
    actions.addView(
        Ui.button(a, a.getString(R.string.btn_replay), Pal.slate900, Pal.slate200, R.drawable.ic_refresh_cw, stroke = Pal.slate700, sizeSp = 12f) {
            a.resetLevel()
        }
    )
    actions.addView(Ui.spacer(a, 10, 0))
    when {
        a.level.isProcedural && !a.level.isDaily -> actions.addView(
            Ui.button(a, a.getString(R.string.btn_next_chamber), Pal.amber500, Pal.slate950, R.drawable.ic_arrow_right, sizeSp = 12f) {
                a.startEndless(a.level.difficulty)
            }
        )

        a.nextCampaignExists() -> actions.addView(
            Ui.button(a, a.getString(R.string.btn_next_level), Pal.amber500, Pal.slate950, R.drawable.ic_arrow_right, sizeSp = 12f) {
                a.startCampaign(a.level.id + 1)
            }
        )

        else -> actions.addView(
            Ui.button(a, a.getString(R.string.btn_all_levels), Pal.amber500, Pal.slate950, R.drawable.ic_arrow_right, sizeSp = 12f) {
                a.goLevelSelect()
            }
        )
    }
    card.addView(actions)

    addCenteredOverlay(a, overlay, card)
    return overlay
}

fun buildBreachOverlay(a: MainActivity): View {
    val overlay = overlayScrim(a, 224)
    val card = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.roundedBg(a, Pal.dialogBreach, 16f, Color.argb(115, 163, 230, 53))
        setPadding(d(a, 22f), d(a, 22f), d(a, 22f), d(a, 22f))
    }
    card.addView(Ui.text(a, a.getString(R.string.breach_tag), 11f, Pal.lime400, Fonts.mono(a), bold = true))
    card.addView(
        Ui.text(a, a.getString(R.string.breach_title), 26f, Pal.slate50, Fonts.display(a), bold = true).apply {
            setPadding(0, d(a, 6f), 0, 0)
        }
    )
    card.addView(
        Ui.text(a, a.getString(R.string.breach_body), 12f, Pal.slate300, Fonts.sans(a)).apply {
            setLineSpacing(d(a, 3f).toFloat(), 1.1f)
            setPadding(0, d(a, 10f), 0, 0)
        }
    )
    val actions = Ui.hRow(a)
    actions.gravity = Gravity.CENTER
    actions.setPadding(0, d(a, 20f), 0, 0)
    actions.addView(
        Ui.button(a, a.getString(R.string.btn_levels), Pal.slate900, Pal.slate200, stroke = Pal.slate700, sizeSp = 12f) {
            a.goLevelSelect()
        }
    )
    actions.addView(Ui.spacer(a, 10, 0))
    actions.addView(
        Ui.button(a, a.getString(R.string.btn_retry_chamber), Pal.lime400, Pal.slate950, R.drawable.ic_refresh_cw, sizeSp = 12f) {
            a.resetLevel()
        }
    )
    card.addView(actions)

    addCenteredOverlay(a, overlay, card)
    return overlay
}

fun buildGuideOverlay(a: MainActivity): View {
    val overlay = overlayScrim(a, 209)
    overlay.setOnClickListener { a.showGuide = false; a.renderOverlays() }
    val card = modalCard(a)

    val headerRow = Ui.hRow(a)
    headerRow.addView(
        Ui.text(a, a.getString(R.string.guide_title), 20f, Pal.slate50, Fonts.display(a), bold = true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    headerRow.addView(Ui.icon(a, R.drawable.ic_x, 20f, Pal.slate400).apply {
        contentDescription = a.getString(R.string.close_guide)
        isClickable = true
        setOnClickListener { a.showGuide = false; a.renderOverlays() }
    })
    card.addView(headerRow)
    card.addView(Ui.divider(a).apply { setPadding(0, d(a, 10f), 0, 0) })

    fun guideBlock(iconRes: Int, iconTint: Int, title: String, body: String, titleColor: Int) {
        val block = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, d(a, 12f), 0, 0)
        }
        val row = Ui.hRow(a)
        row.addView(Ui.icon(a, iconRes, 14f, iconTint))
        row.addView(Ui.spacer(a, 6, 0))
        row.addView(Ui.text(a, title, 12f, titleColor, Fonts.sans(a), bold = true))
        block.addView(row)
        block.addView(Ui.text(a, body, 11f, Pal.slate400, Fonts.sans(a)).apply {
            setLineSpacing(d(a, 3f).toFloat(), 1.1f)
            setPadding(0, d(a, 4f), 0, 0)
        })
        card.addView(block)
    }

    guideBlock(R.drawable.ic_arrow_left_right, Pal.sky300, a.getString(R.string.guide_invert_title), a.getString(R.string.guide_invert_body), Pal.sky300)
    guideBlock(R.drawable.ic_flame, Pal.lime300, a.getString(R.string.guide_acid_title), a.getString(R.string.guide_acid_body), Pal.lime300)
    guideBlock(R.drawable.ic_shield, Pal.slate300, a.getString(R.string.guide_titanium_title), a.getString(R.string.guide_titanium_body), Pal.slate200)
    guideBlock(R.drawable.ic_wind, Pal.amber300, a.getString(R.string.guide_turbine_title), a.getString(R.string.guide_turbine_body), Pal.amber300)
    guideBlock(R.drawable.ic_lock, Pal.slate400, a.getString(R.string.guide_anchor_title), a.getString(R.string.guide_anchor_body), Pal.slate100)
    guideBlock(R.drawable.ic_droplets, Pal.emerald400, a.getString(R.string.guide_flow_title), a.getString(R.string.guide_flow_body), Pal.emerald300)

    val closeRow = Ui.hRow(a)
    closeRow.gravity = Gravity.END
    closeRow.setPadding(0, d(a, 16f), 0, 0)
    closeRow.addView(Ui.button(a, a.getString(R.string.guide_close), Pal.amber500, Pal.slate950, sizeSp = 11f, padH = 18f, padV = 8f) {
        a.showGuide = false; a.renderOverlays()
    })
    card.addView(closeRow)

    val scroll = ScrollView(a).apply {
        isClickable = true
        addView(card)
    }
    val screenWidthDp = Ui.widthDp(a)
    val widthPx = d(a, min(screenWidthDp - 32f, 620f))
    val heightPx = (a.resources.displayMetrics.heightPixels * 0.82f).toInt()
    overlay.addView(scroll, FrameLayout.LayoutParams(widthPx, heightPx).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(scroll)
    return overlay
}

fun buildAwardsOverlay(a: MainActivity): View {
    val overlay = overlayScrim(a, 209)
    overlay.setOnClickListener { a.showAwards = false; a.renderOverlays() }
    val card = modalCard(a)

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
    headerRow.addView(Ui.icon(a, R.drawable.ic_x, 20f, Pal.slate400).apply {
        contentDescription = a.getString(R.string.close_medals)
        isClickable = true
        setOnClickListener { a.showAwards = false; a.renderOverlays() }
    })
    card.addView(headerRow)
    card.addView(Ui.divider(a).apply { setPadding(0, d(a, 10f), 0, 0) })

    for (achievement in Storage.ACHIEVEMENTS) {
        val unlocked = a.save.achievements.contains(achievement.id)
        val row = Ui.hRow(a)
        row.setPadding(0, d(a, 10f), 0, d(a, 10f))
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(a, achievement.title, 12f, if (unlocked) Pal.amber300 else Pal.slate500, Fonts.sans(a), bold = true))
        col.addView(Ui.text(a, achievement.description, 11f, Pal.slate400, Fonts.sans(a)))
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            Ui.text(a, a.getString(if (unlocked) R.string.earned else R.string.locked), 11f,
                if (unlocked) Pal.emerald400 else Pal.slate600, Fonts.mono(a))
        )
        card.addView(row)
    }

    val scroll = ScrollView(a).apply {
        isClickable = true
        addView(card)
    }
    val screenWidthDp = Ui.widthDp(a)
    val widthPx = d(a, min(screenWidthDp - 32f, 520f))
    val heightPx = (a.resources.displayMetrics.heightPixels * 0.82f).toInt()
    overlay.addView(scroll, FrameLayout.LayoutParams(widthPx, heightPx).apply { gravity = Gravity.CENTER })
    a.overlayHost.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
    Ui.animatePanelIn(scroll)
    return overlay
}
