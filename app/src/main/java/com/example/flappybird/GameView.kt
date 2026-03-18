package com.example.flappybird

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.SurfaceView
import kotlin.random.Random

class GameView(context: Context) : SurfaceView(context), Runnable {

    private var thread: Thread? = null
    private var isPlaying = false

    // --- BITMAP ---
    private var backgroundBitmap: Bitmap? = null
    private lateinit var finalBackgroundBitmap: Bitmap
    private lateinit var birdBitmap: Bitmap
    private lateinit var pipeTexture: Bitmap
    private lateinit var safeBodyRect: Rect

    // --- AI QUẦN THỂ ---
    private val POPULATION_SIZE = 100
    private val ELITE_COUNT = 5
    private val TOURNAMENT_SIZE = 5
    private var birds = mutableListOf<Bird>()
    private var savedBirds = mutableListOf<Bird>()
    private var generation = 1
    private var aliveCount = POPULATION_SIZE

    // Hệ thống độ khó
    private var score = 0
    private var currentPipeSpeed = 7f
    private val maxPipeSpeed = 16f

    // --- CẤU HÌNH VẬT LÝ ---
    private val birdWidth = 150f
    private val birdHeight = 110f
    private val birdX = 200f
    private val gravity = 1.2f
    private val jumpStrength = -22f
    private val pipeWidth = 150f
    private val gapHeight = 500f
    private val pipes = mutableListOf<Pipe>()
    private val minTopPipeHeight = 200f

    // --- PRE-ALLOCATED OBJECTS (tránh GC trong game loop) ---
    // FIX 1: Tạo Paint một lần, tái dụng mỗi frame
    private val textPaint = Paint().apply {
        color = Color.WHITE
        textSize = 60f
        isAntiAlias = true
        setShadowLayer(5f, 5f, 5f, Color.BLACK)
    }
    private val birdPaint = Paint().apply { alpha = 150 }

    private val birdHitbox = RectF()
    private val tempRect = RectF()

    init {
        backgroundBitmap = BitmapFactory.decodeResource(resources, R.drawable.bg_game)
        finalBackgroundBitmap = Bitmap.createScaledBitmap(
            backgroundBitmap!!,
            context.resources.displayMetrics.widthPixels,
            context.resources.displayMetrics.heightPixels,
            false
        )
        backgroundBitmap?.recycle()
        backgroundBitmap = null

        val rawBirdBitmap = BitmapFactory.decodeResource(resources, R.drawable.bird_sprite)
        birdBitmap = Bitmap.createScaledBitmap(rawBirdBitmap, birdWidth.toInt(), birdHeight.toInt(), true)
        rawBirdBitmap.recycle()

        pipeTexture = BitmapFactory.decodeResource(resources, R.drawable.pipe_texture)
        safeBodyRect = Rect(0, 0, pipeTexture.width, pipeTexture.height / 2)

        repeat(POPULATION_SIZE) { birds.add(Bird()) }
    }

    override fun run() {
        while (isPlaying) {
            update()
            draw()
            sleep()
        }
    }

    private fun update() {
        if (width == 0 || height == 0) return

        if (pipes.isEmpty() || pipes.last().x < width - (width / 1.8f)) {
            spawnPipe()
        }

        val iterator = pipes.iterator()
        while (iterator.hasNext()) {
            val pipe = iterator.next()
            pipe.update()
            if (!pipe.passed && pipe.x + pipeWidth < birdX) {
                score++
                pipe.passed = true
                for (bird in birds) {
                    if (bird.isAlive) bird.pipesCleared++
                }
                if (score % 5 == 0 && currentPipeSpeed < maxPipeSpeed) {
                    currentPipeSpeed += 1.5f
                }
            }
            if (pipe.x < -pipeWidth) iterator.remove()
        }

        aliveCount = 0
        for (bird in birds) {
            if (!bird.isAlive) continue

            bird.think(pipes)
            bird.update()

            // FIX 2: Tái dụng birdHitbox thay vì tạo RectF mới mỗi lần
            birdHitbox.set(
                birdX + 30f,
                bird.y + 25f,
                birdX + birdWidth - 30f,
                bird.y + birdHeight - 25f
            )

            var collided = false
            for (pipe in pipes) {
                if (pipe.checkCollision(birdHitbox, tempRect)) {
                    collided = true
                    break
                }
            }

            if (collided) {
                bird.isAlive = false
                savedBirds.add(bird)
            } else {
                aliveCount++
            }
        }

        if (aliveCount == 0) nextGeneration()
    }

    private fun spawnPipe() {
        val groundY = height - (height * 0.13f)
        val minBottomSpace = 200f
        val maxTopPipeHeight = (groundY - gapHeight - minBottomSpace).coerceAtLeast(minTopPipeHeight + 50f)
        val topPipeHeight = if (maxTopPipeHeight > minTopPipeHeight) {
            Random.nextFloat() * (maxTopPipeHeight - minTopPipeHeight) + minTopPipeHeight
        } else {
            minTopPipeHeight
        }
        pipes.add(Pipe(width.toFloat(), topPipeHeight))
    }

    private fun nextGeneration() {
        savedBirds.sortByDescending { it.fitness }
        birds.clear()

        // FIX 3: Elitism — giữ nguyên top ELITE_COUNT, không mutate
        for (i in 0 until ELITE_COUNT) {
            if (i < savedBirds.size) {
                // FIX 4: Dùng brain.copy() để elite không share brain object với con cái
                birds.add(Bird(savedBirds[i].brain.copy()))
            }
        }

        // FIX 5: Tournament selection thay vì chỉ lấy top 5
        // Đa dạng gene pool, tránh converge sớm
        while (birds.size < POPULATION_SIZE) {
            val parent = tournamentSelect()
            val child = Bird(parent.brain.copy())
            child.brain.mutate(0.1f)
            birds.add(child)
        }

        savedBirds.clear()
        pipes.clear()
        generation++
        score = 0
        currentPipeSpeed = 7f
    }

    /**
     * Tournament selection: chọn ngẫu nhiên TOURNAMENT_SIZE con,
     * trả về con có fitness cao nhất trong nhóm đó.
     * Cân bằng giữa selection pressure và đa dạng gene pool.
     */
    private fun tournamentSelect(): Bird {
        var best = savedBirds[Random.nextInt(savedBirds.size)]
        repeat(TOURNAMENT_SIZE - 1) {
            val candidate = savedBirds[Random.nextInt(savedBirds.size)]
            if (candidate.fitness > best.fitness) best = candidate
        }
        return best
    }

    private fun draw() {
        if (!holder.surface.isValid) return
        val canvas: Canvas = holder.lockCanvas() ?: return

        if (width == 0 || height == 0) {
            holder.unlockCanvasAndPost(canvas)
            return
        }

        canvas.drawBitmap(finalBackgroundBitmap, 0f, 0f, null)

        for (pipe in pipes) pipe.draw(canvas)

        // FIX 1: Dùng birdPaint đã tạo sẵn, không new Paint() mỗi frame
        for (bird in birds) {
            if (bird.isAlive) {
                canvas.drawBitmap(birdBitmap, birdX, bird.y, birdPaint)
            }
        }

        canvas.drawText("Thế hệ (Gen): $generation", 50f, 100f, textPaint)
        canvas.drawText("Sống sót: $aliveCount / $POPULATION_SIZE", 50f, 180f, textPaint)
        canvas.drawText("Điểm: $score", 50f, 260f, textPaint)
        canvas.drawText("Tốc độ: ${currentPipeSpeed.toInt()}", 50f, 340f, textPaint)

        holder.unlockCanvasAndPost(canvas)
    }

    private fun sleep() {
        try {
            Thread.sleep(17)
        } catch (e: InterruptedException) {
            e.printStackTrace()
        }
    }

    fun resume() {
        isPlaying = true
        thread = Thread(this)
        thread?.start()
    }

    fun pause() {
        try {
            isPlaying = false
            thread?.join()
        } catch (e: InterruptedException) {
            e.printStackTrace()
        }
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = true

    // --- CLASS AI BIRD ---
    private inner class Bird(val brain: NeuralNetwork = NeuralNetwork()) {
        var y = 500f
        var velocity = 0f
        var fitness = 0f
        var isAlive = true
        // FIX 6: Đếm số pipe đã qua để thưởng fitness xứng đáng hơn
        var pipesCleared = 0

        fun update() {
            if (!isAlive) return

            // Fitness = thời gian sống + bonus lớn cho mỗi pipe qua được
            // Bonus 100x để AI ưu tiên vượt pipe hơn là chỉ tồn tại lâu
            fitness += 1f + pipesCleared * 100f

            velocity += gravity
            y += velocity

            val groundY = height - (height * 0.13f)
            if (y > groundY - birdHeight) {
                y = groundY - birdHeight
                velocity = 0f
            } else if (y < 0f) {
                y = 0f
                velocity = 0f
            }
        }

        fun think(pipes: List<Pipe>) {
            if (!isAlive || pipes.isEmpty()) return

            var closestPipe: Pipe? = null
            for (pipe in pipes) {
                if (pipe.x + pipeWidth > birdX) {
                    closestPipe = pipe
                    break
                }
            }

            closestPipe?.let { pipe ->
                val inputs = floatArrayOf(
                    (pipe.x + pipeWidth - birdX) / width.toFloat(),       // khoảng cách ngang tới pipe
                    (pipe.topPipeHeight - y) / height.toFloat(),            // khoảng cách tới đỉnh pipe trên
                    ((pipe.topPipeHeight + gapHeight) - y) / height.toFloat(), // khoảng cách tới đáy pipe trên
                    velocity / 20f                                           // vận tốc hiện tại
                )

                // predict() trả về internal buffer — đọc ngay, không lưu reference
                if (brain.predict(inputs)[0] > 0f) {
                    velocity = jumpStrength
                }
            }
        }
    }

    // --- CLASS ỐNG NƯỚC ---
    private inner class Pipe(var x: Float, var topPipeHeight: Float) {
        var passed = false

        // Pre-alloc RectF để tránh tạo object mới mỗi lần checkCollision
        private val topRect = RectF()
        private val bottomRect = RectF()

        fun update() {
            x -= currentPipeSpeed
        }

        fun draw(canvas: Canvas) {
            if (topPipeHeight > 0) {
                canvas.drawBitmap(pipeTexture, safeBodyRect, RectF(x, 0f, x + pipeWidth, topPipeHeight), null)
            }
            val bottomPipeY = topPipeHeight + gapHeight
            if (bottomPipeY < height) {
                canvas.drawBitmap(pipeTexture, safeBodyRect, RectF(x, bottomPipeY, x + pipeWidth, height.toFloat()), null)
            }
        }

        /**
         * FIX 3: Dùng RectF.intersects() (static) thay vì intersect() (instance).
         * intersect() biến đổi rect gốc nếu có giao nhau → bug khi dùng lại birdHitbox.
         * intersects() chỉ kiểm tra, không thay đổi gì cả.
         */
        fun checkCollision(birdHitbox: RectF, temp: RectF): Boolean {
            topRect.set(x, 0f, x + pipeWidth, topPipeHeight)
            if (RectF.intersects(birdHitbox, topRect)) return true

            bottomRect.set(x, topPipeHeight + gapHeight, x + pipeWidth, height.toFloat())
            if (RectF.intersects(birdHitbox, bottomRect)) return true

            return false
        }
    }
}