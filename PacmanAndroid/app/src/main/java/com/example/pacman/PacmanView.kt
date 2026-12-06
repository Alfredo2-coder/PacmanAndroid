package com.example.pacman

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

class PacmanView(context: Context) : View(context) {
    private enum class Screen { MENU, PLAYING, PAUSED, GAME_OVER, LEVEL_CLEAR, WIN }
    private enum class Direction(val dx: Int, val dy: Int) {
        LEFT(-1, 0), RIGHT(1, 0), UP(0, -1), DOWN(0, 1), NONE(0, 0)
    }
    private data class Ghost(var x: Int, var y: Int, val color: Int, var frightened: Boolean = false)

    private val rows = 15
    private val cols = 13
    private val layouts = listOf(
        listOf(
            "1111111111111","1000001000001","1011101011101","1000000000001",
            "1011011101101","1001000000101","1101010101011","1000000000001",
            "1011011101101","1000000000001","1011101011101","1000001000001",
            "1010000000101","1000000000001","1111111111111"
        ),
        listOf(
            "1111111111111","1000000000001","1011101110101","1000100010001",
            "1110101010111","1000000000001","1010111011101","1000001000001",
            "1011101010101","1000000000001","1110101110101","1000100000001",
            "1011101011101","1000000000001","1111111111111"
        ),
        listOf(
            "1111111111111","1000000000001","1010111010101","1000100010001",
            "1110101010111","1000000000001","1011101011101","1000000000001",
            "1010111010111","1000001000001","1011101011101","1000000000001",
            "1010111010101","1000000000001","1111111111111"
        )
    )
    private var walls = Array(rows) { BooleanArray(cols) }
    private var pellets = Array(rows) { BooleanArray(cols) }
    private var power = Array(rows) { BooleanArray(cols) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 35)
    private var screen = Screen.MENU
    private var level = 1
    private var score = 0
    private var best = context.getSharedPreferences("pacman", Context.MODE_PRIVATE).getInt("best", 0)
    private var lives = 3
    private var pacX = 1
    private var pacY = 1
    private var direction = Direction.NONE
    private var wanted = Direction.NONE
    private var ghosts = mutableListOf<Ghost>()
    private var poweredUntil = 0L
    private var lastStep = 0L
    private var frame = 0
    private var cell = 0f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var muted = false
    private val random = Random(System.currentTimeMillis())

    private fun loadLevel() {
        val layout = layouts[(level - 1).coerceAtMost(layouts.lastIndex)]
        walls = Array(rows) { r -> BooleanArray(cols) { c -> layout[r][c] == '1' } }
        pellets = Array(rows) { r -> BooleanArray(cols) { c -> layout[r][c] == '0' } }
        power = Array(rows) { BooleanArray(cols) }
        // Quattro super-palline, in posizioni sempre accessibili del labirinto.
        listOf(1 to 3, 11 to 3, 1 to 11, 11 to 11).forEach { (x, y) ->
            if (!walls[y][x]) { power[y][x] = true; pellets[y][x] = false }
        }
        pacX = 1; pacY = 1
        direction = Direction.NONE; wanted = Direction.NONE
        ghosts = mutableListOf(
            Ghost(11, 1, Color.rgb(255, 75, 90)),
            Ghost(11, 13, Color.rgb(60, 220, 255)),
            Ghost(1, 13, Color.rgb(255, 145, 220)),
            Ghost(6, 7, Color.rgb(255, 170, 45))
        )
        poweredUntil = 0L
        lastStep = 0L
    }

    private fun startGame() {
        score = 0; lives = 3; level = 1
        loadLevel()
        screen = Screen.PLAYING
        sound( ToneGenerator.TONE_PROP_ACK )
        invalidate()
    }

    private fun sound(t: Int) {
        if (!muted) try { tone.startTone(t, 65) } catch (_: Exception) {}
    }

    private fun canMove(x: Int, y: Int) =
        x in 0 until cols && y in 0 until rows && !walls[y][x]

    private fun remaining(): Int =
        pellets.sumOf { row -> row.count { it } } + power.sumOf { row -> row.count { it } }

    private fun moveGhost(g: Ghost) {
        val options = Direction.values().filter { it != Direction.NONE && canMove(g.x + it.dx, g.y + it.dy) }
        if (options.isEmpty()) return
        val chase = options.minByOrNull {
            kotlin.math.abs(pacX - (g.x + it.dx)) + kotlin.math.abs(pacY - (g.y + it.dy))
        } ?: options.random(random)
        val chosen = if (isPowered() || random.nextFloat() < 0.22f) options.random(random) else chase
        g.x += chosen.dx; g.y += chosen.dy
    }

    private fun isPowered() = System.currentTimeMillis() < poweredUntil

    private fun loseLife() {
        lives--
        sound(ToneGenerator.TONE_PROP_NACK)
        if (lives <= 0) {
            screen = Screen.GAME_OVER
            if (score > best) {
                best = score
                context.getSharedPreferences("pacman", Context.MODE_PRIVATE).edit().putInt("best", best).apply()
            }
        } else {
            pacX = 1; pacY = 1; direction = Direction.NONE; wanted = Direction.NONE
            ghosts.forEachIndexed { i, g ->
                val starts = arrayOf(11 to 1, 11 to 13, 1 to 13, 6 to 7)
                g.x = starts[i].first; g.y = starts[i].second
            }
        }
    }

    private fun updateGame(now: Long) {
        if (screen != Screen.PLAYING) return
        val interval = (190L - (level - 1) * 18L).coerceAtLeast(105L)
        if (now - lastStep < interval) return
        lastStep = now
        frame++

        if (canMove(pacX + wanted.dx, pacY + wanted.dy)) direction = wanted
        if (canMove(pacX + direction.dx, pacY + direction.dy)) {
            pacX += direction.dx; pacY += direction.dy
        }

        if (pellets[pacY][pacX]) {
            pellets[pacY][pacX] = false; score += 10
            sound(ToneGenerator.TONE_PROP_BEEP)
        }
        if (power[pacY][pacX]) {
            power[pacY][pacX] = false; score += 50
            poweredUntil = now + 6500L
            sound(ToneGenerator.TONE_SUP_CONFIRM)
        }

        val ghostInterval = if (isPowered()) 3 else 2
        if (frame % ghostInterval == 0) ghosts.forEach { moveGhost(it) }

        val hit = ghosts.firstOrNull { it.x == pacX && it.y == pacY }
        if (hit != null) {
            if (isPowered()) {
                score += 200
                hit.x = 6; hit.y = 7
                sound(ToneGenerator.TONE_PROP_ACK)
            } else loseLife()
        }

        if (remaining() == 0 && screen == Screen.PLAYING) {
            if (level >= 3) screen = Screen.WIN
            else screen = Screen.LEVEL_CLEAR
            if (score > best) {
                best = score
                context.getSharedPreferences("pacman", Context.MODE_PRIVATE).edit().putInt("best", best).apply()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(5, 7, 24))
        val header = height * 0.15f
        cell = min(width / cols.toFloat(), (height - header - height * .16f) / rows.toFloat())
        boardLeft = (width - cell * cols) / 2f
        boardTop = header

        drawHeader(canvas)
        drawBoard(canvas)
        when (screen) {
            Screen.MENU -> drawOverlay(canvas, "PAC-MAN", "Pronto a giocare?", "TOCCA PER INIZIARE", "Record: $best")
            Screen.PAUSED -> drawOverlay(canvas, "PAUSA", "La partita è in pausa", "TOCCA PER CONTINUARE", "Punteggio: $score")
            Screen.GAME_OVER -> drawOverlay(canvas, "GAME OVER", "Punteggio: $score", "TOCCA PER RIPROVARE", "Record: $best")
            Screen.LEVEL_CLEAR -> drawOverlay(canvas, "LIVELLO COMPLETATO!", "Ottimo lavoro!", "TOCCA PER IL LIVELLO ${level + 1}", "Punteggio: $score")
            Screen.WIN -> drawOverlay(canvas, "HAI VINTO!", "Hai completato tutti i livelli", "TOCCA PER RIGIOCARE", "Record: $best")
            Screen.PLAYING -> drawControls(canvas)
        }

        if (screen == Screen.PLAYING) {
            updateGame(System.currentTimeMillis())
            postInvalidateDelayed(35)
        }
    }

    private fun drawHeader(c: Canvas) {
        paint.color = Color.YELLOW; paint.textAlign = Paint.Align.CENTER
        paint.textSize = height * .043f; paint.typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
        c.drawText("PAC-MAN", width / 2f, height * .055f, paint)
        paint.textSize = height * .023f; paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        paint.color = Color.WHITE
        c.drawText("PUNTI  $score       VITE  ${"♥ ".repeat(lives)}", width / 2f, height * .105f, paint)
        paint.color = Color.rgb(160, 180, 255); paint.textSize = height * .018f
        c.drawText("LIVELLO $level     RECORD $best", width / 2f, height * .135f, paint)
    }

    private fun drawBoard(c: Canvas) {
        for (y in 0 until rows) for (x in 0 until cols) {
            val l = boardLeft + x * cell; val t = boardTop + y * cell
            if (walls[y][x]) {
                paint.color = Color.rgb(20, 54, 190)
                paint.style = Paint.Style.FILL
                c.drawRoundRect(l + 1, t + 1, l + cell - 1, t + cell - 1, cell * .17f, cell * .17f, paint)
                paint.color = Color.rgb(50, 105, 255); paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.4f
                c.drawRoundRect(l + 2, t + 2, l + cell - 2, t + cell - 2, cell * .15f, cell * .15f, paint)
                paint.style = Paint.Style.FILL
            } else if (pellets[y][x]) {
                paint.color = Color.WHITE
                c.drawCircle(l + cell/2, t + cell/2, cell * .075f, paint)
            } else if (power[y][x]) {
                paint.color = Color.rgb(255, 220, 130)
                c.drawCircle(l + cell/2, t + cell/2, cell * (if (frame % 2 == 0) .22f else .17f), paint)
            }
        }
        ghosts.forEach { drawGhost(c, it) }
        drawPacman(c)
    }

    private fun drawPacman(c: Canvas) {
        val cx = boardLeft + (pacX + .5f) * cell
        val cy = boardTop + (pacY + .5f) * cell
        paint.color = Color.YELLOW
        val angle = when (direction) {
            Direction.RIGHT, Direction.NONE -> 0f
            Direction.DOWN -> 90f
            Direction.LEFT -> 180f
            Direction.UP -> 270f
        }
        val mouth = if (frame % 2 == 0) 28f else 8f
        val path = Path()
        path.moveTo(cx, cy)
        path.arcTo(RectF(cx-cell*.44f, cy-cell*.44f, cx+cell*.44f, cy+cell*.44f), angle + mouth, 360f - 2f*mouth, false)
        path.close()
        c.drawPath(path, paint)
    }

    private fun drawGhost(c: Canvas, g: Ghost) {
        val cx = boardLeft + (g.x + .5f) * cell
        val cy = boardTop + (g.y + .5f) * cell
        paint.color = if (isPowered()) Color.rgb(40, 80, 235) else g.color
        val r = cell * .36f
        c.drawCircle(cx, cy - cell*.04f, r, paint)
        c.drawRect(cx-r, cy-cell*.04f, cx+r, cy+cell*.32f, paint)
        // Piccole onde sul bordo inferiore.
        val wave = Path().apply {
            moveTo(cx-r, cy+cell*.22f)
            for (i in 0..4) {
                val xx = cx-r + i * (2*r/4)
                quadTo(xx + r/4, cy+cell*.42f, xx + r/2, cy+cell*.22f)
            }
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = cell*.07f
        c.drawPath(wave, paint); paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawCircle(cx-cell*.13f, cy-cell*.06f, cell*.10f, paint)
        c.drawCircle(cx+cell*.13f, cy-cell*.06f, cell*.10f, paint)
        paint.color = Color.rgb(20, 30, 90)
        c.drawCircle(cx-cell*.13f, cy-cell*.06f, cell*.045f, paint)
        c.drawCircle(cx+cell*.13f, cy-cell*.06f, cell*.045f, paint)
    }

    private fun drawControls(c: Canvas) {
        val y = height * .91f
        paint.color = Color.rgb(25, 34, 72)
        c.drawRoundRect(width*.12f, y-height*.035f, width*.88f, y+height*.035f, 24f, 24f, paint)
        paint.color = Color.WHITE; paint.textSize = height*.021f; paint.textAlign = Paint.Align.CENTER
        c.drawText("SCORRI PER MUOVERTI     •     ⏸ TOCCA IN ALTO PER PAUSA", width/2f, y+height*.008f, paint)
        if (isPowered()) {
            paint.color = Color.rgb(110, 180, 255); paint.textSize = height*.018f
            c.drawText("SUPER-POTERE ATTIVO!", width/2f, boardTop + rows*cell + height*.035f, paint)
        }
    }

    private fun drawOverlay(c: Canvas, title: String, subtitle: String, action: String, extra: String) {
        paint.color = 0xD9000014.toInt()
        c.drawRect(0f, height*.32f, width.toFloat(), height*.68f, paint)
        paint.color = Color.YELLOW; paint.textAlign = Paint.Align.CENTER
        paint.typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
        paint.textSize = height * .052f
        c.drawText(title, width/2f, height*.405f, paint)
        paint.typeface = android.graphics.Typeface.DEFAULT
        paint.color = Color.WHITE; paint.textSize = height*.027f
        c.drawText(subtitle, width/2f, height*.465f, paint)
        paint.color = Color.rgb(115, 190, 255); paint.textSize = height*.024f
        c.drawText(action, width/2f, height*.535f, paint)
        paint.color = Color.LTGRAY; paint.textSize = height*.021f
        c.drawText(extra, width/2f, height*.59f, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y; downAt = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val swipe = abs(dx) > 24f || abs(dy) > 24f
                if (screen == Screen.MENU || screen == Screen.GAME_OVER || screen == Screen.WIN) {
                    startGame()
                } else if (screen == Screen.LEVEL_CLEAR) {
                    level++; loadLevel(); screen = Screen.PLAYING; invalidate()
                } else if (screen == Screen.PAUSED) {
                    screen = Screen.PLAYING; lastStep = 0L; invalidate()
                } else if (screen == Screen.PLAYING) {
                    // Tocco nella fascia superiore: pausa. Swipe nel campo: direzione.
                    if (!swipe && downY < height*.16f) {
                        screen = Screen.PAUSED; invalidate()
                    } else if (swipe) {
                        wanted = if (abs(dx) > abs(dy)) {
                            if (dx > 0) Direction.RIGHT else Direction.LEFT
                        } else {
                            if (dy > 0) Direction.DOWN else Direction.UP
                        }
                    } else if (downX > width*.78f && downY < height*.16f) {
                        muted = !muted
                    }
                }
                return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        try { tone.release() } catch (_: Exception) {}
        super.onDetachedFromWindow()
    }
}
