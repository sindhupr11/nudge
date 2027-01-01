package dev.nudge.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlin.math.abs

/** Works out which swipes lead to a new reel. Going back to one I've just seen doesn't count again. */
class Reels {
    private var page = -1; private var furthest = -1
    /** [to] is the position in Instagram's list of reels. A jump means the list was opened afresh, so that reel is new too. */
    fun isNew(to: Int): Boolean {
        if (to < 0 || to == page) return false
        val afresh = page < 0 || abs(to - page) > 1; page = to
        if (!afresh && to <= furthest) return false
        furthest = to; return true
    }
}

/**
 * Counts reels. Android only tells it when something scrolls in Instagram. It doesn't ask to see what's on the screen: res/xml/reels.xml sets both.
 * Reels are the only full pages in Instagram that move up and down. The feed is an ordinary list, and the tabs and stories move sideways.
 */
class ReelService : AccessibilityService() {
    private val reels = Reels()
    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED || e.packageName != INSTAGRAM) return
        if (e.className?.endsWith("ViewPager") != true || e.scrollDeltaY == 0) return
        if (reels.isNew(e.fromIndex)) (application as NudgeApp).sawReel()
    }
    override fun onInterrupt() {}

    companion object {
        /** It has to be turned on by hand in Android's settings. */
        fun on(c: Context) = c.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { it.resolveInfo.serviceInfo.packageName == c.packageName }
    }
}
