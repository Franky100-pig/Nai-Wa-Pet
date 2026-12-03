package site.franky.naiwapet

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * 奶蛙的行为状态机。
 *
 * 这个类不碰任何 Android API，全是纯计算 —— 方便照着它做单测，也方便以后换成别的前端。
 * 坐标单位是屏幕像素，原点在屏幕左上角，(cx, cy) 是【正方形窗口的中心】。
 *
 * 状态流转：
 *   IDLE ──(1.6~4s)──> WALK
 *   WALK ──(走到角落 62%)──> 上墙 WALK（rot = ∓90）
 *   WALK ──(走到角落 38%)──> 掉头
 *   WALK ──(这一段走完 45%)──> IDLE（没碰墙也站住，别每次走满全程）
 *   WALK ──(这一段走完 55%)──> 掉头继续走
 *   上墙 WALK ──(到顶)──> PEEK（0.45s，探头）
 *   PEEK ──> FALL（重力 + 横向初速 + 自旋）
 *   FALL ──(落地，速度快且没弹够)──> 弹起
 *   FALL ──(落地)──> DIZZY（回正 + 摆头 0.7s）
 *   DIZZY ──> IDLE
 */
class PetWorld(
    var screenW: Int = 1080,
    var screenH: Int = 2400,
    var size: Int = 400
) {
    enum class Edge { FLOOR, LEFT, RIGHT }
    enum class State { IDLE, WALK, PEEK, FALL, DIZZY }

    var edge = Edge.FLOOR
        private set
    var state = State.IDLE
        private set

    /** 窗口中心坐标 */
    var cx = 0f
        private set
    var cy = 0f
        private set

    /** 整个窗口的旋转角度（度），贴墙时 ±90 */
    var rot = 0f
        private set

    private var dir = 1
    private var vx = 0f
    private var vy = 0f
    private var spin = 0f
    private var bounces = 0
    private var timer = 1500f
    private var peek = 0f
    private var dizzy = 0f
    private var tAcc = 0f
    private var walkLeft = 0f

    /** 需要立刻通知渲染层的动作，格式 "land:0.8"，取走后置空 */
    var pendingAction: String? = null

    val half: Float get() = size / 2f
    private val topLimit get() = 54f + half
    private val bottomLimit get() = screenH - 34f - half
    private val leftLimit get() = 4f + half
    private val rightLimit get() = screenW - 4f - half

    fun start() {
        edge = Edge.FLOOR
        state = State.IDLE
        rot = 0f
        cy = bottomLimit
        cx = rightLimit - 12f
        timer = 1500f
        walkLeft = 0f
    }

    /** 屏幕旋转、尺寸档位变化时调用，把宠物拉回边界内 */
    fun resize(w: Int, h: Int, s: Int) {
        screenW = w
        screenH = h
        size = s
        cx = cx.coerceIn(leftLimit, rightLimit)
        when (edge) {
            Edge.FLOOR -> { cy = bottomLimit; rot = 0f }
            Edge.RIGHT -> { cx = rightLimit; cy = cy.coerceIn(topLimit, bottomLimit); rot = -90f }
            Edge.LEFT -> { cx = leftLimit; cy = cy.coerceIn(topLimit, bottomLimit); rot = 90f }
        }
    }

    /** 拖拽时按手指位移移动；松手后由 [endDrag] 决定是否开始下落 */
    fun dragBy(dx: Float, dy: Float) {
        cx = (cx + dx).coerceIn(leftLimit, rightLimit)
        cy = (cy + dy).coerceIn(topLimit, bottomLimit)
        if (state != State.IDLE) {
            state = State.IDLE
            rot = 0f
            edge = Edge.FLOOR
        }
    }

    /** 松手：还在半空就掉下去，已经在底部就站着 */
    fun endDrag() {
        if (cy < bottomLimit - 8f) {
            state = State.FALL
            edge = Edge.FLOOR
            vy = 0f
            vx = 0f
            spin = 0f
            bounces = 0
        } else {
            cy = bottomLimit
            state = State.IDLE
            edge = Edge.FLOOR
            rot = 0f
            timer = 1200f
        }
    }

    fun update(dt: Float) {
        when (state) {
            State.PEEK -> {
                peek -= dt
                if (peek <= 0f) startFall()
            }
            State.FALL -> stepFall(dt)
            State.DIZZY -> {
                dizzy -= dt * 1.45f
                tAcc += dt
                rot = rot * (1f - dt * 6f) + sin(tAcc * 22f) * 5.5f * dizzy.coerceAtLeast(0f)
                if (dizzy <= 0f) {
                    rot = 0f
                    state = State.IDLE
                    edge = Edge.FLOOR
                    cy = bottomLimit
                    timer = 1600f + Random.nextFloat() * 2400f
                    dir = if (Random.nextBoolean()) 1 else -1
                }
            }
            State.IDLE -> {
                timer -= dt * 1000f
                if (timer <= 0f) beginWalk()
            }
            State.WALK -> stepWalk(dt)
        }
    }

    private fun beginWalk() {
        state = State.WALK
        if (edge == Edge.FLOOR && Random.nextFloat() < 0.5f) dir = -dir
        walkLeft = 1500f + Random.nextFloat() * 3000f
    }

    private fun stepWalk(dt: Float) {
        // 正方形窗口比角色宽，按视觉宽度折算一下，不然看着走得偏快
        val speed = size * 0.62f * 0.78f

        if (edge == Edge.FLOOR) {
            cx += dir * speed * dt
            walkLeft -= dt * 1000f

            if (walkLeft <= 0f) {
                if (Random.nextFloat() < 0.45f) {
                    // 没碰到墙也可以停下歇会儿
                    state = State.IDLE
                    timer = 800f + Random.nextFloat() * 1800f
                    return
                }
                dir = -dir
                walkLeft = 1500f + Random.nextFloat() * 3000f
            }

            if (cx <= leftLimit) { cx = leftLimit; corner(Edge.LEFT) }
            else if (cx >= rightLimit) { cx = rightLimit; corner(Edge.RIGHT) }
        } else {
            cy -= speed * dt
            if (cy <= topLimit) {
                cy = topLimit
                state = State.PEEK
                peek = 0.45f
            }
        }
    }

    private fun corner(side: Edge) {
        if (Random.nextFloat() < 0.62f) toWall(side)
        else {
            dir = -dir
            state = State.WALK
            walkLeft = 1500f + Random.nextFloat() * 3000f
        }
    }

    private fun toWall(side: Edge) {
        edge = side
        state = State.WALK
        dir = 1
        rot = if (side == Edge.RIGHT) -90f else 90f
        cx = if (side == Edge.RIGHT) rightLimit else leftLimit
        cy = bottomLimit
        walkLeft = 4000f
    }

    private fun startFall() {
        state = State.FALL
        vy = 40f
        // 往屏幕内侧倒，别贴着墙直直掉下来
        val inward = if (cx < screenW / 2f) 1 else -1
        vx = inward * (40f + Random.nextFloat() * 70f)
        spin = (if (Random.nextBoolean()) -1 else 1) * (220f + Random.nextFloat() * 180f)
        bounces = 0
    }

    private fun stepFall(dt: Float) {
        vy += 2600f * dt
        cy += vy * dt
        cx += vx * dt
        rot += spin * dt

        if (cx < leftLimit) {
            cx = leftLimit
            vx = abs(vx) * 0.55f
            spin *= -0.6f
        }
        if (cx > rightLimit) {
            cx = rightLimit
            vx = -abs(vx) * 0.55f
            spin *= -0.6f
        }

        if (cy >= bottomLimit) {
            cy = bottomLimit
            val hit = abs(vy)
            if (hit > 300f && bounces < 3) {
                vy = -hit * 0.44f
                vx *= 0.6f
                spin *= 0.5f
                bounces++
                pendingAction = "land:${(hit / 1500f).coerceAtMost(1f)}"
            } else {
                vy = 0f
                vx = 0f
                rot = normRot(rot)
                state = State.DIZZY
                dizzy = 1f
                tAcc = 0f
                pendingAction = "land:0.95"
            }
        }
    }

    private fun normRot(r: Float): Float {
        var x = (r + 180f) % 360f
        if (x < 0) x += 360f
        return x - 180f
    }

    /** 渲染层用的模式名 */
    fun modeName(): String = when (state) {
        State.FALL -> "fall"
        State.WALK -> "walk"
        else -> "idle"
    }

    fun facing(): Int = dir
}
