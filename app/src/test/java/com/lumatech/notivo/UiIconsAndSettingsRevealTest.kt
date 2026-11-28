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
            R.drawable.folder_icon,
            R.drawable.folder_fill_icon,
            R.drawable.home_icon,
            R.drawable.ic_chevron_left,
            R.drawable.ic_chevron_right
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
    @Config(sdk = [34], qualifiers = "night")
    fun `dark mode resources resolve vivid amber accents, hero gradient, and error tones`() {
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
        val heroMid = ContextCompat.getColor(nightContext, R.color.notivo_hero_mid)
        val error = ContextCompat.getColor(nightContext, R.color.notivo_error)

        assertTrue("Primary amber should stay saturated in dark mode", chroma(primary) >= 200)
        assertTrue("Primary container should be warm amber rather than muddy gray", chroma(container) >= 75)
        assertTrue("Dashboard hero gradient should stay vibrant in dark mode", chroma(heroMid) >= 160)
        assertTrue("Error red should be vivid in dark mode", chroma(error) >= 140)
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
