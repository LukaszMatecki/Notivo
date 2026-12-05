package com.lumatech.notivo

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.common.styleColorSwatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiIconsAndSettingsRevealTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_Notivo)
    }

    @Test
    fun `updated icons and chevrons inflate at standard 24dp size`() {
        val expectedPx = (24 * context.resources.displayMetrics.density).toInt()
        val drawableIds = listOf(
            R.drawable.ic_settings,
            R.drawable.ic_search,
            R.drawable.ic_info,
            R.drawable.ic_pin,
            R.drawable.ic_calendar,
            R.drawable.ic_folder,
            R.drawable.ic_folder_fill,
            R.drawable.ic_home,
            R.drawable.ic_chevron_left,
            R.drawable.ic_chevron_right,
            R.drawable.ic_add,
            R.drawable.ic_folder_add,
            R.drawable.ic_delete,
            R.drawable.ic_notes,
            R.drawable.ic_tasks,
            R.drawable.ic_rules,
            R.drawable.ic_close,
            R.drawable.ic_note_add
        )

        drawableIds.forEach { resId ->
            val drawable = ContextCompat.getDrawable(context, resId)
            assertNotNull("Drawable $resId failed to inflate", drawable)
            assertEquals("Unexpected width for $resId", expectedPx, drawable!!.intrinsicWidth)
            assertEquals("Unexpected height for $resId", expectedPx, drawable.intrinsicHeight)
        }
    }

    @Test
    fun `updated layouts inflate cleanly with chevron and icon resources`() {
        val inflater = LayoutInflater.from(context)
        val layoutIds = listOf(
            R.layout.fragment_settings,
            R.layout.fragment_note_editor,
            R.layout.fragment_folder_manager,
            R.layout.item_folder_card,
            R.layout.fragment_pin_input,
            R.layout.fragment_trash,
            R.layout.fragment_dashboard,
            R.layout.fragment_note_list,
            R.layout.fragment_task_list,
            R.layout.fragment_main_tabs,
            R.layout.bottom_sheet_task_editor
        )

        layoutIds.forEach { layoutId ->
            val root = inflater.inflate(layoutId, null, false)
            assertNotNull("Layout $layoutId failed to inflate", root)
        }
    }

    @Test
    fun `playSettingsReveal reveals settings root, toolbar, and grouped sections`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Notivo)

        val settingsView = LayoutInflater.from(activity)
            .inflate(R.layout.fragment_settings, null, false)
        activity.setContentView(settingsView)

        settingsView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        settingsView.layout(0, 0, 1080, 1920)

        val root = settingsView.findViewById<View>(R.id.settingsRoot)
        val toolbar = settingsView.findViewById<View>(R.id.settingsToolbar)
        val sections = settingsView.findViewById<ViewGroup>(R.id.settingsContentContainer)
        assertEquals(null, settingsView.findViewById<View?>(resourcesIdOrZero("switchHighPriority")))

        var animatorStarted = false
        NotivoAnimations.playSettingsReveal(
            rootView = root,
            toolbar = toolbar,
            sectionsContainer = sections,
            revealCenterX = 1000,
            revealCenterY = 80,
            startRadius = 44f
        ) {
            animatorStarted = true
        }

        // Trigger pre-draw traversal and advance animations
        root.viewTreeObserver.dispatchOnPreDraw()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertTrue("Expected settings circular reveal animator to start", animatorStarted)
        assertEquals(1f, root.scaleX, 0.01f)
        assertEquals(1f, toolbar.alpha, 0.01f)
        assertEquals(0f, toolbar.translationY, 0.01f)
        assertEquals(1f, sections.getChildAt(0).alpha, 0.01f)
        assertEquals(0f, sections.getChildAt(0).translationY, 0.01f)
    }

    @Test
    fun `playOriginCircularReveal opens note editor with slower smooth reveal duration and settle`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Notivo)

        val editorView = LayoutInflater.from(activity)
            .inflate(R.layout.fragment_note_editor, null, false)
        activity.setContentView(editorView)
        editorView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        editorView.layout(0, 0, 1080, 1920)

        val editorRoot = editorView.findViewById<View>(R.id.editorRoot)
        val topBar = editorView.findViewById<View>(R.id.editorTopBar)
        val scrollView = editorView.findViewById<View>(R.id.editorScrollView)
        var capturedReveal: android.animation.Animator? = null

        NotivoAnimations.playOriginCircularReveal(
            rootView = editorRoot,
            contentViews = listOf(topBar, scrollView),
            revealCenterX = 540,
            revealCenterY = 640,
            startRadius = 60f
        ) { animator ->
            capturedReveal = animator
        }

        editorRoot.viewTreeObserver.dispatchOnPreDraw()
        assertNotNull("Expected note reveal animator to start", capturedReveal)
        assertEquals(560L, capturedReveal!!.duration)
        assertEquals(0.955f, editorRoot.scaleX, 0.01f)
        assertEquals(0f, topBar.alpha, 0.01f)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertEquals(1f, editorRoot.scaleX, 0.01f)
        assertEquals(1f, topBar.alpha, 0.01f)
        assertEquals(1f, scrollView.alpha, 0.01f)
    }

    @Test
    fun `note editor places muted date under title without folder pill`() {
        val editorView = LayoutInflater.from(context)
            .inflate(R.layout.fragment_note_editor, null, false)
        val badge = editorView.findViewById<View>(resourcesIdOrZero("tvEditorFolderBadge"))
        val title = editorView.findViewById<android.widget.EditText>(R.id.etNoteTitle)
        val date = editorView.findViewById<android.widget.TextView>(R.id.tvEditorDate)

        title.setText("Przykładowy tytuł")
        date.text = "28 listopada 2026 · 01:30"

        editorView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        editorView.layout(0, 0, 1080, 1920)

        assertEquals(null, badge)
        assertTrue("Date should appear below title", date.top >= title.bottom)
        assertTrue("Date opacity should be lowered", date.alpha < 0.8f)
    }

    private fun resourcesIdOrZero(name: String): Int =
        context.resources.getIdentifier(name, "id", context.packageName)

    @Test
    fun `editor image item preserves full portrait and landscape aspect ratio without cropping`() {
        val card = LayoutInflater.from(context).inflate(R.layout.item_editor_image, null, false)
        val imageView = card.findViewById<android.widget.ImageView>(R.id.ivEditorAttachment)

        assertTrue(imageView.adjustViewBounds)
        assertEquals(android.widget.ImageView.ScaleType.FIT_CENTER, imageView.scaleType)

        val portrait = android.graphics.Bitmap.createBitmap(
            400,
            800,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        imageView.setImageBitmap(portrait)
        card.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        assertEquals(2000, imageView.height)

        val landscape = android.graphics.Bitmap.createBitmap(
            1200,
            600,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        imageView.setImageBitmap(landscape)
        card.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        assertEquals(500, imageView.height)
    }

    @Test
    fun `all bottom sheets inflate cleanly without opaque square background overriding sheet corners`() {
        val inflater = LayoutInflater.from(context)
        val sheetLayouts = listOf(
            R.layout.bottom_sheet_options,
            R.layout.bottom_sheet_color_picker,
            R.layout.bottom_sheet_folder_picker,
            R.layout.bottom_sheet_layout_mode,
            R.layout.bottom_sheet_task_editor,
            R.layout.dialog_folder_editor
        )

        sheetLayouts.forEach { layoutId ->
            val root = inflater.inflate(layoutId, null, false)
            assertNotNull("Sheet layout $layoutId failed to inflate", root)
            assertEquals(
                "Root of $layoutId should be transparent so 28dp BottomSheet corners are not squared off",
                null,
                root.background
            )
        }
    }

    @Test
    fun `tab swipe container switches adjacent main screens on horizontal swipe and ignores edges`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val container = com.lumatech.notivo.ui.common.TabSwipeContainerLayout(context)
        val child = View(context)
        container.addView(
            child,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        container.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, 1080, 1920)

        var currentIndex = 0
        val switched = mutableListOf<Int>()
        container.isSwipeEnabled = { true }
        container.currentTabIndexProvider = { currentIndex }
        container.tabCountProvider = { 3 }
        container.onSwipeToTab = { target ->
            currentIndex = target
            switched.add(target)
        }

        // Swipe right at index 0 (edge): should not switch
        dispatchHorizontalSwipe(container, startX = 200f, endX = 600f)
        assertTrue(switched.isEmpty())

        // Swipe left from 0 -> 1
        dispatchHorizontalSwipe(container, startX = 800f, endX = 350f)
        assertEquals(listOf(1), switched)

        // Swipe left from 1 -> 2
        dispatchHorizontalSwipe(container, startX = 800f, endX = 350f)
        assertEquals(listOf(1, 2), switched)

        // Swipe right from 2 -> 1
        dispatchHorizontalSwipe(container, startX = 200f, endX = 650f)
        assertEquals(listOf(1, 2, 1), switched)
    }

    @Test
    fun `tab swipe container joins three pages side by side and tracks drag scroll continuously`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val container = com.lumatech.notivo.ui.common.TabSwipeContainerLayout(context)
        val pages = List(3) { View(context) }
        pages.forEach { page ->
            container.addView(
                page,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        container.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, 1080, 1920)

        assertEquals(0, pages[0].left)
        assertEquals(1080, pages[1].left)
        assertEquals(2160, pages[2].left)

        var currentIndex = 0
        val settled = mutableListOf<Int>()
        container.isSwipeEnabled = { true }
        container.currentTabIndexProvider = { currentIndex }
        container.tabCountProvider = { 3 }
        container.onSwipeToTab = { target -> currentIndex = target }
        container.onTabSettled = { idx -> settled.add(idx) }

        val now = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 900f, 900f, 0)
        val midMove = android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_MOVE, 500f, 900f, 0)
        val up = android.view.MotionEvent.obtain(now, now + 80, android.view.MotionEvent.ACTION_UP, 500f, 900f, 0)

        container.dispatchTouchEvent(down)
        container.dispatchTouchEvent(midMove)
        assertTrue("Pages 0 and 1 should both be visible mid-drag", container.scrollX in 300..500)
        container.dispatchTouchEvent(up)
        down.recycle()
        midMove.recycle()
        up.recycle()

        assertEquals(1, currentIndex)
        assertEquals(1080, container.scrollX)
        assertEquals(listOf(1), settled)
    }

    @Test
    fun `tab swipe container handles unconsumed touch down, diagonal drag, and monotonic settle`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val container = com.lumatech.notivo.ui.common.TabSwipeContainerLayout(context)
        val pages = List(3) {
            View(context).apply { isClickable = false }
        }
        pages.forEach { page ->
            container.addView(
                page,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        container.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, 1080, 1920)

        var currentIndex = 0
        val settled = mutableListOf<Int>()
        container.isSwipeEnabled = { true }
        container.currentTabIndexProvider = { currentIndex }
        container.tabCountProvider = { 3 }
        container.onSwipeToTab = { target -> currentIndex = target }
        container.onTabSettled = { idx -> settled.add(idx) }

        val now = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 900f, 900f, 0)
        // Diagonal move with dx=-360, dy=280 (dx > dy, < 1.4*dy): must still drag horizontally
        val move1 = android.view.MotionEvent.obtain(now, now + 30, android.view.MotionEvent.ACTION_MOVE, 540f, 1180f, 0)
        val move2 = android.view.MotionEvent.obtain(now, now + 60, android.view.MotionEvent.ACTION_MOVE, 500f, 1185f, 0)
        val up = android.view.MotionEvent.obtain(now, now + 90, android.view.MotionEvent.ACTION_UP, 500f, 1185f, 0)

        assertTrue(container.dispatchTouchEvent(down))
        container.dispatchTouchEvent(move1)
        val scrollAtMove1 = container.scrollX
        assertTrue("Expected drag to start on non-clickable child", scrollAtMove1 > 200)
        container.dispatchTouchEvent(move2)
        val scrollBeforeUp = container.scrollX
        assertTrue("Expected continuous forward scroll", scrollBeforeUp >= scrollAtMove1)
        container.dispatchTouchEvent(up)
        down.recycle()
        move1.recycle()
        move2.recycle()
        up.recycle()

        // First animation frame must progress monotonically without launching backwards or overshooting
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        val midSettleScroll = container.scrollX
        assertTrue(
            "Settle should progress smoothly without reversing or overshooting: before=$scrollBeforeUp mid=$midSettleScroll",
            midSettleScroll in scrollBeforeUp..1080
        )

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals(1, currentIndex)
        assertEquals(1080, container.scrollX)
        assertEquals(0f, pages[0].translationX, 0.001f)
        assertEquals(listOf(1), settled)
    }

    @Test
    fun `tab swipe container cancels switch on reverse fling and prevents multi-pointer jump`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val container = com.lumatech.notivo.ui.common.TabSwipeContainerLayout(context)
        repeat(3) {
            container.addView(
                View(context),
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        container.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, 1080, 1920)

        var currentIndex = 0
        container.isSwipeEnabled = { true }
        container.currentTabIndexProvider = { currentIndex }
        container.tabCountProvider = { 3 }
        container.onSwipeToTab = { target -> currentIndex = target }

        // Drag 42% left, then add a second pointer and reverse-fling right to cancel
        val t0 = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(t0, t0, android.view.MotionEvent.ACTION_DOWN, 900f, 900f, 0)
        val dragLeft = android.view.MotionEvent.obtain(t0, t0 + 40, android.view.MotionEvent.ACTION_MOVE, 450f, 900f, 0)
        container.dispatchTouchEvent(down)
        container.dispatchTouchEvent(dragLeft)
        val scrollBeforeSecondFinger = container.scrollX

        val props = arrayOf(
            android.view.MotionEvent.PointerProperties().apply { id = 0 },
            android.view.MotionEvent.PointerProperties().apply { id = 1 }
        )
        val coordsKeep = arrayOf(
            android.view.MotionEvent.PointerCoords().apply { x = 450f; y = 900f },
            android.view.MotionEvent.PointerCoords().apply { x = 150f; y = 900f }
        )
        val pointerDown = android.view.MotionEvent.obtain(
            t0,
            t0 + 50,
            android.view.MotionEvent.ACTION_POINTER_DOWN or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            2,
            props,
            coordsKeep,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0
        )
        container.dispatchTouchEvent(pointerDown)
        assertEquals(
            "Adding second pointer must not jump scrollX",
            scrollBeforeSecondFinger,
            container.scrollX
        )

        val pointerUp = android.view.MotionEvent.obtain(
            t0,
            t0 + 60,
            android.view.MotionEvent.ACTION_POINTER_UP or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            2,
            props,
            coordsKeep,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0
        )
        val flingBack = android.view.MotionEvent.obtain(t0, t0 + 80, android.view.MotionEvent.ACTION_MOVE, 780f, 900f, 0)
        val up = android.view.MotionEvent.obtain(t0, t0 + 90, android.view.MotionEvent.ACTION_UP, 780f, 900f, 0)

        container.dispatchTouchEvent(pointerUp)
        container.dispatchTouchEvent(flingBack)
        container.dispatchTouchEvent(up)

        down.recycle()
        dragLeft.recycle()
        pointerDown.recycle()
        pointerUp.recycle()
        flingBack.recycle()
        up.recycle()

        assertEquals(0, currentIndex)
        assertEquals(0, container.scrollX)
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun `main activity with system theme uses dark surface when phone is in dark mode`() {
        val activity = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java)
            .setup()
            .get()
        val surface = com.google.android.material.color.MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorSurface,
            0
        )
        assertEquals(ContextCompat.getColor(activity, R.color.notivo_surface), surface)
        assertTrue(
            "Expected dark surface in night mode, was #${Integer.toHexString(surface)}",
            androidx.core.graphics.ColorUtils.calculateLuminance(surface) < 0.1
        )
        assertTrue(com.lumatech.notivo.util.NoteColorPalette.isDarkThemeActive(activity))
    }

    @Test
    @Config(sdk = [34], qualifiers = "notnight")
    fun `main activity with system theme uses light surface when phone is in light mode`() {
        val activity = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java)
            .setup()
            .get()
        val surface = com.google.android.material.color.MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorSurface,
            0
        )
        assertEquals(ContextCompat.getColor(activity, R.color.notivo_surface), surface)
        assertTrue(
            "Expected light surface in notnight mode, was #${Integer.toHexString(surface)}",
            androidx.core.graphics.ColorUtils.calculateLuminance(surface) > 0.7
        )
        assertTrue(!com.lumatech.notivo.util.NoteColorPalette.isDarkThemeActive(activity))
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun `dark mode resources resolve vivid amber accents, galaxy hero gradient, and error tones`() {
        val nightContext = ApplicationProvider.getApplicationContext<Context>()
        nightContext.setTheme(R.style.Theme_Notivo)

        fun chroma(color: Int): Int {
            val r = android.graphics.Color.red(color)
            val g = android.graphics.Color.green(color)
            val b = android.graphics.Color.blue(color)
            return maxOf(r, g, b) - minOf(r, g, b)
        }

        val primary = ContextCompat.getColor(nightContext, R.color.notivo_primary)
        val container = ContextCompat.getColor(nightContext, R.color.notivo_primary_container)
        val heroStart = ContextCompat.getColor(nightContext, R.color.notivo_hero_start)
        val heroMid = ContextCompat.getColor(nightContext, R.color.notivo_hero_mid)
        val heroEnd = ContextCompat.getColor(nightContext, R.color.notivo_hero_end)
        val heroSecondary = ContextCompat.getColor(nightContext, R.color.notivo_hero_on_secondary)
        val statNumber = ContextCompat.getColor(nightContext, R.color.notivo_stat_box_number)
        val statLabel = ContextCompat.getColor(nightContext, R.color.notivo_stat_box_label)
        val error = ContextCompat.getColor(nightContext, R.color.notivo_error)

        assertTrue("Primary amber should stay saturated in dark mode", chroma(primary) >= 200)
        assertTrue("Primary container should be warm amber rather than muddy gray", chroma(container) >= 75)
        assertTrue("Error red should be vivid in dark mode", chroma(error) >= 140)

        assertTrue("Dark hero start should be deep cosmic navy", android.graphics.Color.blue(heroStart) > android.graphics.Color.red(heroStart))
        assertTrue("Dark hero mid should be deep indigo", android.graphics.Color.blue(heroMid) > android.graphics.Color.green(heroMid))
        assertTrue("Dark hero end should be nebula violet rather than yellow", android.graphics.Color.blue(heroEnd) > android.graphics.Color.green(heroEnd))
        assertTrue(
            "Dark hero mid should have low luminance",
            androidx.core.graphics.ColorUtils.calculateLuminance(heroMid) < 0.08
        )
        assertTrue("Cool cosmic accents should lean silver/blue", android.graphics.Color.blue(heroSecondary) >= android.graphics.Color.red(heroSecondary))
        assertTrue("Stat numbers should be bright cool starlight", androidx.core.graphics.ColorUtils.calculateLuminance(statNumber) > 0.8)
        assertTrue("Stat labels should lean cool silver/lavender", android.graphics.Color.blue(statLabel) >= android.graphics.Color.red(statLabel))

        val nightHeroDrawable = ContextCompat.getDrawable(nightContext, R.drawable.bg_hero_gradient)
        assertTrue("Dark hero drawable should use galaxy LayerDrawable with stars overlay", nightHeroDrawable is android.graphics.drawable.LayerDrawable)
        assertEquals(4, (nightHeroDrawable as android.graphics.drawable.LayerDrawable).numberOfLayers)
    }

    @Test
    @Config(sdk = [34], qualifiers = "notnight")
    fun `light mode preserves amber hero and spacious dashboard section margins`() {
        val lightContext = ApplicationProvider.getApplicationContext<Context>()
        lightContext.setTheme(R.style.Theme_Notivo)

        val heroMid = ContextCompat.getColor(lightContext, R.color.notivo_hero_mid)
        assertTrue("Light hero mid should remain warm amber", android.graphics.Color.red(heroMid) > android.graphics.Color.blue(heroMid))
        assertEquals(
            ContextCompat.getColor(lightContext, R.color.notivo_primary),
            ContextCompat.getColor(lightContext, R.color.notivo_stat_box_number)
        )

        val dashboardRoot = LayoutInflater.from(lightContext).inflate(R.layout.fragment_dashboard, null, false)
        val density = lightContext.resources.displayMetrics.density
        val tasksHeaderLp = dashboardRoot.findViewById<View>(R.id.llUpcomingTasksHeader).layoutParams as android.view.ViewGroup.MarginLayoutParams
        val tasksListLp = dashboardRoot.findViewById<View>(R.id.dashboardUpcomingTasksList).layoutParams as android.view.ViewGroup.MarginLayoutParams
        val notesHeaderLp = dashboardRoot.findViewById<View>(R.id.llRecentNotesHeader).layoutParams as android.view.ViewGroup.MarginLayoutParams
        val notesRecyclerLp = dashboardRoot.findViewById<View>(R.id.rvRecentNotes).layoutParams as android.view.ViewGroup.MarginLayoutParams

        assertTrue(tasksHeaderLp.topMargin >= (32 * density).toInt())
        assertTrue(tasksListLp.topMargin >= (6 * density).toInt())
        assertTrue(notesHeaderLp.topMargin >= (36 * density).toInt())
        assertTrue(notesRecyclerLp.topMargin >= (8 * density).toInt())

        val dashboardGroup = dashboardRoot as ViewGroup
        assertTrue(
            (0 until dashboardGroup.childCount).none { i ->
                dashboardGroup.getChildAt(i) is com.lumatech.notivo.ui.common.ExpandableFabView
            }
        )
    }

    @Test
    fun `layout mode sheet shows two-column grid and stacked row wireframe previews`() {
        val sheetView = LayoutInflater.from(context)
            .inflate(R.layout.bottom_sheet_layout_mode, null, false)
        sheetView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.AT_MOST)
        )
        sheetView.layout(0, 0, sheetView.measuredWidth, sheetView.measuredHeight)

        val gridBlock1 = sheetView.findViewById<View>(R.id.previewGridBlock1)
        val gridBlock2 = sheetView.findViewById<View>(R.id.previewGridBlock2)
        val gridBlock3 = sheetView.findViewById<View>(R.id.previewGridBlock3)
        val gridBlock4 = sheetView.findViewById<View>(R.id.previewGridBlock4)
        val listRow1 = sheetView.findViewById<View>(R.id.previewListRow1)
        val listRow2 = sheetView.findViewById<View>(R.id.previewListRow2)
        val listRow3 = sheetView.findViewById<View>(R.id.previewListRow3)

        fun relX(view: View): Int {
            var x = 0
            var current: View? = view
            while (current != null && current !== sheetView) {
                x += current.left
                current = current.parent as? View
            }
            return x
        }

        fun relY(view: View): Int {
            var y = 0
            var current: View? = view
            while (current != null && current !== sheetView) {
                y += current.top
                current = current.parent as? View
            }
            return y
        }

        // Left column blocks align on X and sit to the left of right column blocks
        assertEquals(relX(gridBlock1), relX(gridBlock2))
        assertEquals(relX(gridBlock3), relX(gridBlock4))
        assertTrue(relX(gridBlock3) >= relX(gridBlock1) + gridBlock1.width)
        assertTrue(relY(gridBlock2) > relY(gridBlock1))

        // List rows share same X coordinate, stack vertically, and span full preview column width
        assertEquals(relX(listRow1), relX(listRow2))
        assertEquals(relX(listRow2), relX(listRow3))
        assertTrue(relY(listRow2) > relY(listRow1))
        assertTrue(relY(listRow3) > relY(listRow2))
        assertTrue(listRow1.width > gridBlock1.width)
    }

    @Test
    fun `bottom sheets and color swatches render without outline strokes`() {
        val inflater = LayoutInflater.from(context)

        val colorSheet = inflater.inflate(R.layout.bottom_sheet_color_picker, null, false)
        val colorCard = ((colorSheet as ViewGroup).getChildAt(2) as com.google.android.material.card.MaterialCardView)
        assertEquals(0, colorCard.strokeWidth)

        val folderSheet = inflater.inflate(R.layout.dialog_folder_editor, null, false)
        val folderContent = (folderSheet as ViewGroup).getChildAt(0) as ViewGroup
        for (i in 0 until folderContent.childCount) {
            val child = folderContent.getChildAt(i)
            if (child is com.google.android.material.card.MaterialCardView) {
                assertEquals(0, child.strokeWidth)
            }
        }

        val layoutSheet = inflater.inflate(R.layout.bottom_sheet_layout_mode, null, false)
        assertEquals(0, layoutSheet.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardLayoutGrid).strokeWidth)
        assertEquals(0, layoutSheet.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardLayoutList).strokeWidth)
        assertEquals(0, layoutSheet.findViewById<com.google.android.material.card.MaterialCardView>(R.id.previewGridFrame).strokeWidth)
        assertEquals(0, layoutSheet.findViewById<com.google.android.material.card.MaterialCardView>(R.id.previewListFrame).strokeWidth)

        val optionCard = inflater.inflate(R.layout.item_option_sheet, null, false) as com.google.android.material.card.MaterialCardView
        assertEquals(0, optionCard.strokeWidth)

        val swatchView = android.widget.ImageView(context)
        swatchView.styleColorSwatch(android.graphics.Color.RED)
        val bg = swatchView.background as android.graphics.drawable.GradientDrawable
        assertEquals(android.graphics.drawable.GradientDrawable.OVAL, bg.shape)

        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Notivo)
        com.lumatech.notivo.ui.common.NotivoOptionSheet.show(
            context = activity,
            title = "Test",
            options = listOf(
                com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(1, "Selected", isSelected = true),
                com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(2, "Normal", isSelected = false),
                com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(3, "Delete", isDestructive = true)
            ),
            onSelected = {}
        )
        val sheetDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val optionsContainer = sheetDialog.findViewById<ViewGroup>(R.id.llOptionsContainer)
        assertEquals(3, optionsContainer.childCount)
        for (i in 0 until optionsContainer.childCount) {
            val rowCard = optionsContainer.getChildAt(i) as com.google.android.material.card.MaterialCardView
            assertEquals(0, rowCard.strokeWidth)
        }
        sheetDialog.dismiss()
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun `switching from light theme back to system theme restores dark surface in night mode`() {
        verifyRuntimeSwitchBackToSystemTheme(
            phoneSystemQualifier = "+night",
            initialOverride = com.lumatech.notivo.domain.model.ThemeMode.LIGHT,
            expectedOverrideDark = false,
            expectedSystemDark = true
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "notnight")
    fun `switching from dark theme back to system theme restores light surface in notnight mode`() {
        verifyRuntimeSwitchBackToSystemTheme(
            phoneSystemQualifier = "+notnight",
            initialOverride = com.lumatech.notivo.domain.model.ThemeMode.DARK,
            expectedOverrideDark = true,
            expectedSystemDark = false
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "notnight")
    fun `theme transition controller prepares snapshot on light to dark switch and attaches reveal overlay on recreated activity`() {
        val controller = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java).setup()
        var recreatedController: org.robolectric.android.controller.ActivityController<com.lumatech.notivo.ui.MainActivity>? = null
        try {
            val activity = controller.get()
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, 1080, 1920)

            val prepared = com.lumatech.notivo.ui.common.ThemeTransitionController.prepareReveal(
                activity = activity,
                anchorView = activity.findViewById(R.id.mainRoot),
                targetMode = com.lumatech.notivo.domain.model.ThemeMode.DARK
            )
            assertTrue(prepared)
            assertTrue(com.lumatech.notivo.ui.common.ThemeTransitionController.hasFreshReveal())
            assertEquals(R.style.Notivo_WindowAnimation_ThemeReveal, activity.window.attributes.windowAnimations)

            recreatedController = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java).setup()
            val recreated = recreatedController.get()
            assertTrue(!com.lumatech.notivo.ui.common.ThemeTransitionController.hasFreshReveal())

            val recreatedDecor = recreated.window.decorView as ViewGroup
            // After setup/layout/draw or destroy cleanup, verify overlay never stays leaked after destroy
            recreatedController.pause().stop().destroy()
            recreatedController = null
            for (i in 0 until recreatedDecor.childCount) {
                assertTrue(recreatedDecor.getChildAt(i) !is android.widget.ImageView)
            }
        } finally {
            recreatedController?.pause()?.stop()?.destroy()
            controller.pause().stop().destroy()
            com.lumatech.notivo.ui.common.ThemeTransitionController.clear()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "notnight")
    fun `theme transition controller skips snapshot when target theme matches active mode or animations are disabled`() {
        val controller = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java).setup()
        val activity = controller.get()
        val originalScale = android.provider.Settings.Global.getFloat(
            activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        try {
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, 1080, 1920)

            assertTrue(
                !com.lumatech.notivo.ui.common.ThemeTransitionController.prepareReveal(
                    activity = activity,
                    anchorView = null,
                    targetMode = com.lumatech.notivo.domain.model.ThemeMode.LIGHT
                )
            )

            android.provider.Settings.Global.putFloat(
                activity.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                0f
            )
            assertTrue(
                !com.lumatech.notivo.ui.common.ThemeTransitionController.prepareReveal(
                    activity = activity,
                    anchorView = null,
                    targetMode = com.lumatech.notivo.domain.model.ThemeMode.DARK
                )
            )
        } finally {
            android.provider.Settings.Global.putFloat(
                activity.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                originalScale
            )
            controller.pause().stop().destroy()
            com.lumatech.notivo.ui.common.ThemeTransitionController.clear()
        }
    }

    @Test
    fun `option sheet awaits dismiss before notifying when requested and ignores cancel`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Notivo)
        var pickedId: Int? = null

        com.lumatech.notivo.ui.common.NotivoOptionSheet.show(
            context = activity,
            title = "Motyw",
            options = listOf(
                com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(0, "Jasny", isSelected = true),
                com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(1, "Ciemny", isSelected = false)
            ),
            awaitDismissBeforeNotify = true
        ) { pickedId = it.id }

        val firstDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val container = firstDialog.findViewById<ViewGroup>(R.id.llOptionsContainer)
        val darkCard = container.getChildAt(1).findViewById<View>(R.id.cardOptionItem)
        darkCard.performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, pickedId)

        var canceledPicked: Int? = null
        com.lumatech.notivo.ui.common.NotivoOptionSheet.show(
            context = activity,
            title = "Motyw",
            options = listOf(com.lumatech.notivo.ui.common.NotivoOptionSheet.OptionItem(0, "Jasny")),
            awaitDismissBeforeNotify = true
        ) { canceledPicked = it.id }
        val secondDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        secondDialog.dismiss()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(null, canceledPicked)
    }

    private fun verifyRuntimeSwitchBackToSystemTheme(
        phoneSystemQualifier: String,
        initialOverride: com.lumatech.notivo.domain.model.ThemeMode,
        expectedOverrideDark: Boolean,
        expectedSystemDark: Boolean
    ) {
        val app = ApplicationProvider.getApplicationContext<com.lumatech.notivo.NotivoApplication>()
        val prefsRepo = app.serviceLocator.preferencesRepository
        val uiModeManager = app.getSystemService(android.app.UiModeManager::class.java)
        val shadowUiMode = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowUIModeManager>(uiModeManager)
        var firstController: org.robolectric.android.controller.ActivityController<com.lumatech.notivo.ui.MainActivity>? = null
        var systemController: org.robolectric.android.controller.ActivityController<com.lumatech.notivo.ui.MainActivity>? = null

        try {
            prefsRepo.updatePreferences { it.copy(themeMode = initialOverride) }
            com.lumatech.notivo.NotivoApplication.applyThemeMode(app, initialOverride)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(android.app.UiModeManager.MODE_NIGHT_AUTO, shadowUiMode.applicationNightMode)

            firstController = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java).setup()
            val overrideActivity = firstController.get()
            assertEquals(
                expectedOverrideDark,
                com.lumatech.notivo.util.NoteColorPalette.isDarkThemeActive(overrideActivity)
            )
            val overrideLum = colorSurfaceLuminance(overrideActivity)
            if (expectedOverrideDark) {
                assertTrue("Expected dark surface for $initialOverride, lum=$overrideLum", overrideLum < 0.1)
            } else {
                assertTrue("Expected light surface for $initialOverride, lum=$overrideLum", overrideLum > 0.7)
            }

            firstController.pause().stop().destroy()
            firstController = null

            prefsRepo.updatePreferences { it.copy(themeMode = com.lumatech.notivo.domain.model.ThemeMode.SYSTEM) }
            com.lumatech.notivo.NotivoApplication.applyThemeMode(app, com.lumatech.notivo.domain.model.ThemeMode.SYSTEM)
            // Under Robolectric (sCanReturnDifferentContext = false), AppCompat's Resources.updateConfiguration
            // mutates shared Application resources, so re-apply the simulated OS qualifier as UiModeManager.MODE_NIGHT_AUTO does.
            org.robolectric.RuntimeEnvironment.setQualifiers(phoneSystemQualifier)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            assertEquals(
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                androidx.appcompat.app.AppCompatDelegate.getDefaultNightMode()
            )
            assertEquals(android.app.UiModeManager.MODE_NIGHT_AUTO, shadowUiMode.applicationNightMode)

            systemController = Robolectric.buildActivity(com.lumatech.notivo.ui.MainActivity::class.java).setup()
            val systemActivity = systemController.get()
            assertEquals(
                expectedSystemDark,
                com.lumatech.notivo.util.NoteColorPalette.isDarkThemeActive(systemActivity)
            )
            val systemLum = colorSurfaceLuminance(systemActivity)
            if (expectedSystemDark) {
                assertTrue("Expected dark surface after reverting to SYSTEM, lum=$systemLum", systemLum < 0.1)
            } else {
                assertTrue("Expected light surface after reverting to SYSTEM, lum=$systemLum", systemLum > 0.7)
            }
        } finally {
            systemController?.pause()?.stop()?.destroy()
            firstController?.pause()?.stop()?.destroy()
            prefsRepo.updatePreferences { it.copy(themeMode = com.lumatech.notivo.domain.model.ThemeMode.SYSTEM) }
            com.lumatech.notivo.NotivoApplication.applyThemeMode(app, com.lumatech.notivo.domain.model.ThemeMode.SYSTEM)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    private fun colorSurfaceLuminance(activity: Activity): Double {
        val surfaceColor = com.google.android.material.color.MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorSurface,
            0
        )
        return androidx.core.graphics.ColorUtils.calculateLuminance(surfaceColor)
    }

    private fun dispatchHorizontalSwipe(view: View, startX: Float, endX: Float) {
        val now = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, startX, 900f, 0)
        val move = android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_MOVE, endX, 900f, 0)
        val up = android.view.MotionEvent.obtain(now, now + 80, android.view.MotionEvent.ACTION_UP, endX, 900f, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(move)
        view.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()
    }
}
