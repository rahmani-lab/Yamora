package com.rahmanilab.yamora.testsupport

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * B2.4e: the device conditions under which a timing was measured, so that a slow or failed measurement on a physical
 * phone can be attributed: to the device (screen off or locked, thermal throttling, battery saver, a blocking garbage
 * collection) or to the app. Test support only; it changes no target and no gate.
 */
object DeviceConditions {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** One line: screen, lock, battery saver, thermal status, battery level, temperature and charging. */
    fun describe(): String {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.let { b ->
            val l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (l >= 0 && s > 0) "${l * 100 / s} %" else "unknown"
        } ?: "unknown"
        val temperature = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }?.let { "%.1f °C".format(it / 10.0) } ?: "unknown"
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val thermal = if (Build.VERSION.SDK_INT >= 29) thermalName(power.currentThermalStatus) else "n/a (API ${Build.VERSION.SDK_INT})"
        return "screen ${if (power.isInteractive) "on" else "OFF"}, ${if (keyguard.isKeyguardLocked) "LOCKED" else "unlocked"}, " +
            "battery saver ${if (power.isPowerSaveMode) "ON" else "off"}, thermal $thermal, battery $level, $temperature, " +
            if (plugged) "charging" else "not charging"
    }

    private fun thermalName(status: Int) = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "none"
        PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
        PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
        PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
        PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
        else -> "status $status"
    }

    /** The runtime's garbage-collection totals: (collections, of which blocking; blocking time in ms). */
    data class Gc(val count: Long, val blockingCount: Long, val blockingMillis: Long) {
        operator fun minus(o: Gc) = Gc(count - o.count, blockingCount - o.blockingCount, blockingMillis - o.blockingMillis)
        override fun toString() = "$count GC, $blockingCount blocking ($blockingMillis ms)"
    }

    fun gc(): Gc {
        fun stat(name: String) = Debug.getRuntimeStat(name)?.toLongOrNull() ?: 0L
        return Gc(stat("art.gc.gc-count"), stat("art.gc.blocking-gc-count"), stat("art.gc.blocking-gc-time"))
    }

    private fun shell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    /** Wakes the screen and dismisses a non-secure lock screen; returns null when the screen is on and unlocked. */
    fun wakeAndUnlock(timeoutMillis: Long = 5_000): String? {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (true) {
            if (!power.isInteractive) shell("input keyevent KEYCODE_WAKEUP")
            if (keyguard.isKeyguardLocked) shell("wm dismiss-keyguard")
            if (power.isInteractive && !keyguard.isKeyguardLocked) return null
            if (SystemClock.uptimeMillis() > deadline) return describe()
            SystemClock.sleep(250)
        }
    }

    /** Keeps the screen on, and the activity shown over a lock screen, while [activity] is in front. */
    @Suppress("DEPRECATION")
    fun keepScreenOn(activity: Activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) {
            activity.setShowWhenLocked(true)
            activity.setTurnScreenOn(true)
        } else {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }
}

/**
 * Before a test that draws (a Compose timing), the screen must be on and unlocked: an activity under a lock screen or a
 * dark screen is not shown, so its frames are not produced ("No compose hierarchies found", or a frame that waits for
 * the screen). If the phone cannot be woken and unlocked (a secure lock screen), the test fails with that **device
 * condition** as its message, so the failure is attributed and kept, never mistaken for an app timing.
 */
class AwakeDeviceRule(private val tag: String = "YamoraTestMetrics") : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val problem = DeviceConditions.wakeAndUnlock()
            Log.i(tag, "device conditions before ${description.methodName}: ${DeviceConditions.describe()}")
            if (problem != null) {
                throw AssertionError(
                    "Device condition, not an app timing: the screen could not be woken and unlocked before " +
                        "${description.methodName} ($problem). Keep the phone unlocked and awake (checklist §4)."
                )
            }
            base.evaluate()
        }
    }
}

/**
 * B2.4e: where a frame's time goes, from Android's own per-frame timings ([android.view.FrameMetrics]) and the CPU time
 * of the main thread and the RenderThread (`/proc/self/task/<tid>/schedstat`). For Compose: composition runs in the
 * frame's animation phase; the lazy list composes its items while it is measured (the layout phase); drawing records the
 * display list; sync, issue and swap are the GPU side. Test support only.
 */
class FrameRecorder(private val activity: Activity) : android.view.Window.OnFrameMetricsAvailableListener {

    private val thread = android.os.HandlerThread("yamora-frame-metrics").apply { start() }
    private val frames = java.util.Collections.synchronizedList(ArrayList<LongArray>())
    private val mainTid: Int
    private val renderTid: Int?

    init {
        var tid = 0
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            tid = android.os.Process.myTid()
            activity.window.addOnFrameMetricsAvailableListener(this, android.os.Handler(thread.looper))
        }
        mainTid = tid
        renderTid = java.io.File("/proc/self/task").listFiles()?.firstOrNull { t ->
            runCatching { java.io.File(t, "comm").readText().trim() == "RenderThread" }.getOrDefault(false)
        }?.name?.toIntOrNull()
    }

    override fun onFrameMetricsAvailable(window: android.view.Window, metrics: android.view.FrameMetrics, dropCount: Int) {
        frames += longArrayOf(
            metrics.getMetric(android.view.FrameMetrics.ANIMATION_DURATION),
            metrics.getMetric(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION),
            metrics.getMetric(android.view.FrameMetrics.DRAW_DURATION),
            metrics.getMetric(android.view.FrameMetrics.SYNC_DURATION) +
                metrics.getMetric(android.view.FrameMetrics.COMMAND_ISSUE_DURATION) +
                metrics.getMetric(android.view.FrameMetrics.SWAP_BUFFERS_DURATION),
            metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
        )
    }

    /** (CPU ns, waiting-for-a-CPU ns) of a thread of this process; null when unreadable. */
    private fun schedstat(tid: Int?): Pair<Long, Long>? = tid?.let {
        runCatching {
            val f = java.io.File("/proc/self/task/$it/schedstat").readText().trim().split(' ')
            f[0].toLong() to f[1].toLong()
        }.getOrNull()
    }

    private var mainStart: Pair<Long, Long>? = null
    private var renderStart: Pair<Long, Long>? = null

    /** Starts a measurement: forgets earlier frames and notes the threads' CPU time. */
    fun start() {
        SystemClock.sleep(50) // let earlier frames' metrics arrive before they are dropped
        frames.clear()
        mainStart = schedstat(mainTid)
        renderStart = schedstat(renderTid)
    }

    /** The frames since [start], summed by phase, with the threads' CPU time; one line for the log. */
    fun summary(): String {
        val mainEnd = schedstat(mainTid)
        val renderEnd = schedstat(renderTid)
        SystemClock.sleep(150) // frame metrics are delivered asynchronously, after the frame
        val f = frames.toList()
        fun ms(ns: Long) = "%.1f".format(ns / 1e6)
        fun sum(i: Int) = f.sumOf { it[i] }
        fun cpu(a: Pair<Long, Long>?, b: Pair<Long, Long>?) =
            if (a == null || b == null) "unknown" else "${ms(b.first - a.first)} ms CPU, ${ms(b.second - a.second)} ms waiting for a CPU"
        return "${f.size} frames: composition (animation) ${ms(sum(0))} ms, measure and layout ${ms(sum(1))} ms, " +
            "draw ${ms(sum(2))} ms, GPU sync/issue/swap ${ms(sum(3))} ms, frame totals ${ms(sum(4))} ms; " +
            "main thread ${cpu(mainStart, mainEnd)}; RenderThread ${cpu(renderStart, renderEnd)}"
    }

    fun close() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(this) }
        thread.quitSafely()
    }
}
