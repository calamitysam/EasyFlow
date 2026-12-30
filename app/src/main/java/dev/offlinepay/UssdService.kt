package dev.offlinepay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class UssdService : AccessibilityService() {
    companion object {
        var instance: UssdService? = null
        var result: String? = null
    }

    private var steps: ArrayDeque<Step>? = null   // null means idle: ignore everything
    private var atPin = false
    private var last = ""
    private var cover: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { finish("Timed out. Check your payment history before retrying.") }

    override fun onServiceConnected() { instance = this }
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; super.onDestroy() }

    fun start(flow: List<Step>) {
        steps = ArrayDeque(flow); atPin = false; last = ""
        showCover()
        arm(30_000)
    }

    private fun arm(ms: Long) { handler.removeCallbacks(timeout); handler.postDelayed(timeout, ms) }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val queue = steps ?: return
        val root = rootInActiveWindow ?: return
        if (root.packageName != "com.android.phone") return
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo) { nodes += n; for (i in 0 until n.childCount) n.getChild(i)?.let(::walk) }
        walk(root)
        val input = nodes.find { it.isEditable }
        // Editable fields are skipped, so typed input is never read.
        val text = nodes.filter { !it.isEditable && it.className?.contains("Button") != true }
            .mapNotNull { it.text }.joinToString("\n")
        if (text.isBlank() || text == last) return

        if (atPin) {
            // A popup with no input box after the PIN screen is the bank's answer.
            if (input == null && click(nodes, "ok|cancel|dismiss|close")) finish(text)
            return
        }
        if (input == null) {
            if (click(nodes, "ok|dismiss|close")) finish(text)
            return                                  // otherwise it is the loading spinner
        }
        if (Flow.isPinPrompt(text)) {
            atPin = true; last = text
            hideCover()                             // you type the PIN yourself
            arm(90_000)
            return
        }
        // Menus that are not shown by some banks (such as remark) may be skipped.
        val index = queue.indexOfFirst { Flow.fits(it, text) }
        val reply = if (index >= 0) queue[index].reply(text) else null
        if (reply == null) { click(nodes, "cancel"); finish("Stopped at an unexpected menu:\n$text"); return }
        repeat(index + 1) { queue.removeFirst() }
        last = text
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, reply) }
        if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) || !click(nodes, "send|reply|ok"))
            finish("Couldn't fill the popup on this phone.")
        else arm(30_000)
    }

    private fun click(nodes: List<AccessibilityNodeInfo>, labels: String): Boolean {
        val button = nodes.find { it.isClickable && it.text?.toString()?.matches(Regex(labels, RegexOption.IGNORE_CASE)) == true }
        return button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun finish(message: String) {
        steps = null; result = message
        handler.removeCallbacks(timeout)
        hideCover()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun showCover() {
        hideCover()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(12, 74, 62))
            addView(TextView(context).apply { text = "Talking to your bank…"; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
            addView(Button(context).apply { text = "Cancel"; setOnClickListener {
                rootInActiveWindow?.findAccessibilityNodeInfosByText("Cancel")?.firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                finish("Cancelled.")
            } })
        }
        val params = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE)
        getSystemService(WindowManager::class.java).addView(box, params)
        cover = box
    }

    private fun hideCover() { cover?.let { getSystemService(WindowManager::class.java).removeView(it) }; cover = null }
}
