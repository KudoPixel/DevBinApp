package com.example.ui.modules.layoutdesigner

import java.util.UUID

/**
 * Represents a single node in an Android XML layout hierarchy.
 */
data class XmlViewNode(
    val id: String = UUID.randomUUID().toString(),
    val tag: String,
    val attributes: Map<String, String> = emptyMap(),
    val children: List<XmlViewNode> = emptyList()
) {
    val shortTagName: String
        get() = tag.substringAfterLast('.')

    val androidId: String
        get() = attributes["android:id"]?.substringAfter("/") ?: ""

    val rawAndroidId: String
        get() = attributes["android:id"] ?: ""

    val layoutWidth: String
        get() = attributes["android:layout_width"] ?: "wrap_content"

    val layoutHeight: String
        get() = attributes["android:layout_height"] ?: "wrap_content"

    val isContainer: Boolean
        get() = AndroidWidgetCatalog.isContainerTag(tag)
}

/**
 * Defines where a new component should be inserted relative to the currently tapped component.
 */
enum class InsertionPlacement(
    val label: String,
    val description: String
) {
    INSIDE_TOP(
        label = "Add Inside (Top)",
        description = "Insert as the first child at the top of this container"
    ),
    INSIDE_BOTTOM(
        label = "Add Inside (Bottom)",
        description = "Append as the last child at the bottom of this container"
    ),
    INSIDE_START(
        label = "Add Inside (Left / Start)",
        description = "Insert as the first child at the start of this horizontal row"
    ),
    INSIDE_END(
        label = "Add Inside (Right / End)",
        description = "Append as the last child at the end of this horizontal row"
    ),
    INSIDE_TOP_START(
        label = "Add Inside (Top-Start)",
        description = "Place inside container aligned to top-start"
    ),
    INSIDE_CENTER(
        label = "Add Inside (Center)",
        description = "Place inside container centered horizontally and vertically"
    ),
    INSIDE_BOTTOM_CENTER(
        label = "Add Inside (Bottom-Center)",
        description = "Place inside container aligned to bottom-center"
    ),
    INSIDE_BOTTOM_END(
        label = "Add Inside (Bottom-End)",
        description = "Place inside container aligned to bottom-end (e.g. FAB)"
    ),
    BEFORE_ABOVE(
        label = "Add Above (Before)",
        description = "Insert in parent container immediately above this view"
    ),
    AFTER_BELOW(
        label = "Add Below (After)",
        description = "Insert in parent container immediately below this view"
    ),
    BEFORE_LEFT(
        label = "Add Left (Before)",
        description = "Insert in parent row immediately to the left of this view"
    ),
    AFTER_RIGHT(
        label = "Add Right (After)",
        description = "Insert in parent row immediately to the right of this view"
    )
}

enum class AndroidWidgetCategory(val title: String) {
    ALL("All"),
    LAYOUTS("Layouts"),
    TEXT_AND_INPUT("Text & Input"),
    BUTTONS_AND_CONTROLS("Buttons & Controls"),
    WIDGETS_AND_MEDIA("Widgets & Media"),
    LISTS_AND_NAVIGATION("Lists & Nav"),
    HELPERS("Helpers")
}

data class AndroidWidgetSpec(
    val specId: String,
    val displayName: String,
    val subtitle: String,
    val tagName: String,
    val category: AndroidWidgetCategory,
    val isContainer: Boolean,
    val defaultIdPrefix: String,
    val defaultAttributes: Map<String, String>,
    val requiresAppNamespace: Boolean = false
)

object AndroidWidgetCatalog {

    private val containerTags = setOf(
        "LinearLayout",
        "RelativeLayout",
        "FrameLayout",
        "ScrollView",
        "HorizontalScrollView",
        "GridLayout",
        "TableLayout",
        "TableRow",
        "RadioGroup",
        "CardView",
        "androidx.cardview.widget.CardView",
        "com.google.android.material.card.MaterialCardView",
        "ConstraintLayout",
        "androidx.constraintlayout.widget.ConstraintLayout",
        "CoordinatorLayout",
        "androidx.coordinatorlayout.widget.CoordinatorLayout",
        "AppBarLayout",
        "com.google.android.material.appbar.AppBarLayout",
        "NestedScrollView",
        "androidx.core.widget.NestedScrollView",
        "SwipeRefreshLayout",
        "androidx.swiperefreshlayout.widget.SwipeRefreshLayout",
        "DrawerLayout",
        "androidx.drawerlayout.widget.DrawerLayout",
        "Toolbar",
        "android.widget.Toolbar",
        "androidx.appcompat.widget.Toolbar"
    )

    fun isContainerTag(tag: String): Boolean {
        val shortName = tag.substringAfterLast('.')
        return tag in containerTags || shortName in containerTags || shortName.endsWith("Layout") || shortName.endsWith("Group")
    }

    val allSpecs: List<AndroidWidgetSpec> = listOf(
        // ==================== 1. LAYOUTS & CONTAINERS ====================
        AndroidWidgetSpec(
            specId = "linear_layout_vertical",
            displayName = "LinearLayout (Vertical)",
            subtitle = "Vertical stacked container",
            tagName = "LinearLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "linear_vertical",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:orientation" to "vertical",
                "android:padding" to "12dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "linear_layout_horizontal",
            displayName = "LinearLayout (Horizontal)",
            subtitle = "Horizontal row container",
            tagName = "LinearLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "linear_horizontal",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:orientation" to "horizontal",
                "android:gravity" to "center_vertical",
                "android:padding" to "8dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "relative_layout",
            displayName = "RelativeLayout",
            subtitle = "Relative alignment container",
            tagName = "RelativeLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "relative_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:padding" to "12dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "frame_layout",
            displayName = "FrameLayout",
            subtitle = "Stacked overlay frame container",
            tagName = "FrameLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "frame_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:padding" to "8dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "constraint_layout",
            displayName = "ConstraintLayout",
            subtitle = "Flexible AndroidX constraint container",
            tagName = "androidx.constraintlayout.widget.ConstraintLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "constraint_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:padding" to "12dp"
            ),
            requiresAppNamespace = true
        ),
        AndroidWidgetSpec(
            specId = "scroll_view",
            displayName = "ScrollView",
            subtitle = "Vertical scrollable container",
            tagName = "ScrollView",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "scroll_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "match_parent"
            )
        ),
        AndroidWidgetSpec(
            specId = "horizontal_scroll_view",
            displayName = "HorizontalScrollView",
            subtitle = "Horizontal scrollable container",
            tagName = "HorizontalScrollView",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "h_scroll_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content"
            )
        ),
        AndroidWidgetSpec(
            specId = "card_view",
            displayName = "CardView",
            subtitle = "Elevated rounded card container",
            tagName = "androidx.cardview.widget.CardView",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "card_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:layout_margin" to "8dp",
                "app:cardCornerRadius" to "12dp",
                "app:cardElevation" to "4dp",
                "android:padding" to "12dp"
            ),
            requiresAppNamespace = true
        ),
        AndroidWidgetSpec(
            specId = "grid_layout",
            displayName = "GridLayout",
            subtitle = "Row & column grid container",
            tagName = "GridLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "grid_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:columnCount" to "2",
                "android:padding" to "8dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "table_layout",
            displayName = "TableLayout",
            subtitle = "Table rows container",
            tagName = "TableLayout",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "table_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:stretchColumns" to "*"
            )
        ),
        AndroidWidgetSpec(
            specId = "table_row",
            displayName = "TableRow",
            subtitle = "Single horizontal row inside TableLayout",
            tagName = "TableRow",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "table_row",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:padding" to "4dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "radio_group",
            displayName = "RadioGroup",
            subtitle = "Single-selection RadioButton group",
            tagName = "RadioGroup",
            category = AndroidWidgetCategory.LAYOUTS,
            isContainer = true,
            defaultIdPrefix = "radio_group",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:orientation" to "vertical"
            )
        ),

        // ==================== 2. TEXT & INPUTS ====================
        AndroidWidgetSpec(
            specId = "text_view",
            displayName = "TextView",
            subtitle = "Read-only text label",
            tagName = "TextView",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "text_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "Sample Text",
                "android:textSize" to "16sp",
                "android:textColor" to "#212121"
            )
        ),
        AndroidWidgetSpec(
            specId = "edit_text_plain",
            displayName = "EditText (Plain)",
            subtitle = "Single-line text input field",
            tagName = "EditText",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "edit_text",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:hint" to "Enter text...",
                "android:inputType" to "text",
                "android:textSize" to "15sp"
            )
        ),
        AndroidWidgetSpec(
            specId = "edit_text_password",
            displayName = "EditText (Password)",
            subtitle = "Masked password input field",
            tagName = "EditText",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "edit_password",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:hint" to "Password",
                "android:inputType" to "textPassword",
                "android:textSize" to "15sp"
            )
        ),
        AndroidWidgetSpec(
            specId = "edit_text_email",
            displayName = "EditText (Email)",
            subtitle = "Email address input field",
            tagName = "EditText",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "edit_email",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:hint" to "email@example.com",
                "android:inputType" to "textEmailAddress",
                "android:textSize" to "15sp"
            )
        ),
        AndroidWidgetSpec(
            specId = "edit_text_number",
            displayName = "EditText (Number)",
            subtitle = "Numeric input field",
            tagName = "EditText",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "edit_number",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:hint" to "0",
                "android:inputType" to "number",
                "android:textSize" to "15sp"
            )
        ),
        AndroidWidgetSpec(
            specId = "edit_text_multiline",
            displayName = "EditText (Multiline)",
            subtitle = "Multi-line paragraph text area",
            tagName = "EditText",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "edit_multiline",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "96dp",
                "android:hint" to "Write notes here...",
                "android:inputType" to "textMultiLine",
                "android:gravity" to "top|start"
            )
        ),
        AndroidWidgetSpec(
            specId = "auto_complete_text_view",
            displayName = "AutoCompleteTextView",
            subtitle = "Text input with completion suggestions",
            tagName = "AutoCompleteTextView",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "auto_complete",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:hint" to "Search or select..."
            )
        ),
        AndroidWidgetSpec(
            specId = "checked_text_view",
            displayName = "CheckedTextView",
            subtitle = "Checkable text label row",
            tagName = "CheckedTextView",
            category = AndroidWidgetCategory.TEXT_AND_INPUT,
            isContainer = false,
            defaultIdPrefix = "checked_text",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:text" to "Checked Option",
                "android:checked" to "true",
                "android:padding" to "8dp"
            )
        ),

        // ==================== 3. BUTTONS & SELECTION CONTROLS ====================
        AndroidWidgetSpec(
            specId = "button",
            displayName = "Button",
            subtitle = "Standard push button",
            tagName = "Button",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "button",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "Button",
                "android:background" to "#3B82F6",
                "android:textColor" to "#FFFFFF"
            )
        ),
        AndroidWidgetSpec(
            specId = "image_button",
            displayName = "ImageButton",
            subtitle = "Icon button with drawable source",
            tagName = "ImageButton",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "image_button",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "48dp",
                "android:layout_height" to "48dp",
                "android:src" to "@android:drawable/ic_menu_send",
                "android:contentDescription" to "Action Button"
            )
        ),
        AndroidWidgetSpec(
            specId = "check_box",
            displayName = "CheckBox",
            subtitle = "Multi-select checkbox control",
            tagName = "CheckBox",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "check_box",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "CheckBox Option",
                "android:checked" to "true"
            )
        ),
        AndroidWidgetSpec(
            specId = "radio_button",
            displayName = "RadioButton",
            subtitle = "Single-choice radio button",
            tagName = "RadioButton",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "radio_button",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "Radio Option",
                "android:checked" to "false"
            )
        ),
        AndroidWidgetSpec(
            specId = "switch_control",
            displayName = "Switch",
            subtitle = "Two-state toggle switch",
            tagName = "Switch",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "switch_ctrl",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "Enable Feature",
                "android:checked" to "true"
            )
        ),
        AndroidWidgetSpec(
            specId = "toggle_button",
            displayName = "ToggleButton",
            subtitle = "ON / OFF state button",
            tagName = "ToggleButton",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "toggle_button",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:textOn" to "ON",
                "android:textOff" to "OFF",
                "android:checked" to "true"
            )
        ),
        AndroidWidgetSpec(
            specId = "chip",
            displayName = "Chip",
            subtitle = "Compact Material action/filter chip",
            tagName = "com.google.android.material.chip.Chip",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "chip",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:text" to "Filter Chip"
            )
        ),
        AndroidWidgetSpec(
            specId = "fab",
            displayName = "FloatingActionButton",
            subtitle = "Circular primary action button",
            tagName = "com.google.android.material.floatingactionbutton.FloatingActionButton",
            category = AndroidWidgetCategory.BUTTONS_AND_CONTROLS,
            isContainer = false,
            defaultIdPrefix = "fab",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "56dp",
                "android:layout_height" to "56dp",
                "android:layout_margin" to "16dp",
                "android:src" to "@android:drawable/ic_input_add",
                "android:contentDescription" to "Floating Action Button"
            )
        ),

        // ==================== 4. WIDGETS & MEDIA ====================
        AndroidWidgetSpec(
            specId = "image_view",
            displayName = "ImageView",
            subtitle = "Drawable / bitmap image view",
            tagName = "ImageView",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "image_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "96dp",
                "android:layout_height" to "96dp",
                "android:src" to "@mipmap/ic_launcher",
                "android:scaleType" to "centerCrop",
                "android:contentDescription" to "Image"
            )
        ),
        AndroidWidgetSpec(
            specId = "progress_bar_circular",
            displayName = "ProgressBar (Circular)",
            subtitle = "Circular loading indicator",
            tagName = "ProgressBar",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "progress_circular",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "48dp",
                "android:layout_height" to "48dp",
                "android:indeterminate" to "true"
            )
        ),
        AndroidWidgetSpec(
            specId = "progress_bar_horizontal",
            displayName = "ProgressBar (Horizontal)",
            subtitle = "Horizontal progress bar",
            tagName = "ProgressBar",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "progress_horizontal",
            defaultAttributes = linkedMapOf(
                "style" to "?android:attr/progressBarStyleHorizontal",
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:max" to "100",
                "android:progress" to "65"
            )
        ),
        AndroidWidgetSpec(
            specId = "seek_bar",
            displayName = "SeekBar",
            subtitle = "Draggable value slider",
            tagName = "SeekBar",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "seek_bar",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:max" to "100",
                "android:progress" to "50"
            )
        ),
        AndroidWidgetSpec(
            specId = "rating_bar",
            displayName = "RatingBar",
            subtitle = "Star rating bar selector",
            tagName = "RatingBar",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "rating_bar",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:numStars" to "5",
                "android:rating" to "4.0",
                "android:stepSize" to "0.5"
            )
        ),
        AndroidWidgetSpec(
            specId = "spinner",
            displayName = "Spinner",
            subtitle = "Dropdown selection menu",
            tagName = "Spinner",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "spinner",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "44dp",
                "android:spinnerMode" to "dropdown"
            )
        ),
        AndroidWidgetSpec(
            specId = "search_view",
            displayName = "SearchView",
            subtitle = "Search query input bar",
            tagName = "SearchView",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "search_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "android:queryHint" to "Search..."
            )
        ),
        AndroidWidgetSpec(
            specId = "web_view",
            displayName = "WebView",
            subtitle = "Embedded web browser view",
            tagName = "WebView",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "web_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "180dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "video_view",
            displayName = "VideoView",
            subtitle = "Video playback surface view",
            tagName = "VideoView",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "video_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "180dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "calendar_view",
            displayName = "CalendarView",
            subtitle = "Interactive month calendar",
            tagName = "CalendarView",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "calendar_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "220dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "number_picker",
            displayName = "NumberPicker",
            subtitle = "Scrollable numeric wheel picker",
            tagName = "NumberPicker",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "number_picker",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "96dp",
                "android:layout_height" to "120dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "text_clock",
            displayName = "TextClock",
            subtitle = "Live digital clock display",
            tagName = "TextClock",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "text_clock",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:textSize" to "20sp",
                "android:textStyle" to "bold"
            )
        ),
        AndroidWidgetSpec(
            specId = "chronometer",
            displayName = "Chronometer",
            subtitle = "Elapsed time counter display",
            tagName = "Chronometer",
            category = AndroidWidgetCategory.WIDGETS_AND_MEDIA,
            isContainer = false,
            defaultIdPrefix = "chronometer",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "wrap_content",
                "android:layout_height" to "wrap_content",
                "android:textSize" to "18sp"
            )
        ),

        // ==================== 5. LISTS & NAVIGATION ====================
        AndroidWidgetSpec(
            specId = "toolbar",
            displayName = "Toolbar",
            subtitle = "Top app bar with title & actions",
            tagName = "Toolbar",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = true,
            defaultIdPrefix = "toolbar",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "56dp",
                "android:background" to "#1F2229",
                "android:title" to "App Title",
                "android:titleTextColor" to "#FFFFFF"
            )
        ),
        AndroidWidgetSpec(
            specId = "recycler_view",
            displayName = "RecyclerView",
            subtitle = "Virtualized scrolling list/grid",
            tagName = "androidx.recyclerview.widget.RecyclerView",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "recycler_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "200dp",
                "android:scrollbars" to "vertical"
            )
        ),
        AndroidWidgetSpec(
            specId = "list_view",
            displayName = "ListView",
            subtitle = "Classic vertical scrollable list",
            tagName = "ListView",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "list_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "180dp",
                "android:dividerHeight" to "1dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "grid_view",
            displayName = "GridView",
            subtitle = "Multi-column scrollable grid",
            tagName = "GridView",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "grid_view",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "180dp",
                "android:numColumns" to "3",
                "android:horizontalSpacing" to "8dp",
                "android:verticalSpacing" to "8dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "view_pager2",
            displayName = "ViewPager2",
            subtitle = "Swipeable horizontal pages",
            tagName = "androidx.viewpager2.widget.ViewPager2",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "view_pager",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "180dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "tab_layout",
            displayName = "TabLayout",
            subtitle = "Horizontal tab strip bar",
            tagName = "com.google.android.material.tabs.TabLayout",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "tab_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "48dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "bottom_navigation_view",
            displayName = "BottomNavigationView",
            subtitle = "Bottom navigation bar",
            tagName = "com.google.android.material.bottomnavigation.BottomNavigationView",
            category = AndroidWidgetCategory.LISTS_AND_NAVIGATION,
            isContainer = false,
            defaultIdPrefix = "bottom_nav",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "56dp"
            )
        ),

        // ==================== 6. HELPERS & DIVIDERS ====================
        AndroidWidgetSpec(
            specId = "space",
            displayName = "Space",
            subtitle = "Lightweight blank spacing view",
            tagName = "Space",
            category = AndroidWidgetCategory.HELPERS,
            isContainer = false,
            defaultIdPrefix = "space",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "16dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "view_horizontal_divider",
            displayName = "View (Divider)",
            subtitle = "Horizontal divider line / custom box",
            tagName = "View",
            category = AndroidWidgetCategory.HELPERS,
            isContainer = false,
            defaultIdPrefix = "divider",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "1dp",
                "android:background" to "#CBD5E1"
            )
        ),
        AndroidWidgetSpec(
            specId = "fragment_container_view",
            displayName = "FragmentContainerView",
            subtitle = "Host container for AndroidX Fragments",
            tagName = "androidx.fragment.app.FragmentContainerView",
            category = AndroidWidgetCategory.HELPERS,
            isContainer = false,
            defaultIdPrefix = "fragment_container",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "160dp"
            )
        ),
        AndroidWidgetSpec(
            specId = "include_layout",
            displayName = "<include>",
            subtitle = "Include another layout resource",
            tagName = "include",
            category = AndroidWidgetCategory.HELPERS,
            isContainer = false,
            defaultIdPrefix = "included_layout",
            defaultAttributes = linkedMapOf(
                "android:layout_width" to "match_parent",
                "android:layout_height" to "wrap_content",
                "layout" to "@layout/item_row"
            )
        )
    )

    fun createNodeFromSpec(spec: AndroidWidgetSpec, existingTree: XmlViewNode): XmlViewNode {
        val usedIds = HashSet<String>()
        collectIds(existingTree, usedIds)
        var counter = 1
        var candidateId = "${spec.defaultIdPrefix}_$counter"
        while (candidateId in usedIds) {
            counter++
            candidateId = "${spec.defaultIdPrefix}_$counter"
        }

        val attrs = LinkedHashMap<String, String>()
        attrs["android:id"] = "@+id/$candidateId"
        attrs.putAll(spec.defaultAttributes)

        return XmlViewNode(
            tag = spec.tagName,
            attributes = attrs,
            children = emptyList()
        )
    }

    private fun collectIds(node: XmlViewNode, out: MutableSet<String>) {
        if (node.androidId.isNotEmpty()) {
            out.add(node.androidId)
        }
        for (child in node.children) {
            collectIds(child, out)
        }
    }
}

/**
 * Pure Kotlin Android XML Layout Parser, Tree Manipulator, and Serializer.
 */
object XmlLayoutParserSerializer {

    fun isXmlLayoutFile(filePath: String, content: String): Boolean {
        val normalized = filePath.replace('\\', '/').trim()
        if (!normalized.endsWith(".xml", ignoreCase = true)) return false
        if (normalized.contains("/layout") || normalized.startsWith("layout/")) {
            return true
        }
        val fileName = normalized.substringAfterLast('/')
        if (fileName.equals("AndroidManifest.xml", ignoreCase = true) ||
            fileName.equals("strings.xml", ignoreCase = true) ||
            fileName.equals("colors.xml", ignoreCase = true) ||
            fileName.equals("styles.xml", ignoreCase = true) ||
            fileName.equals("themes.xml", ignoreCase = true) ||
            fileName.equals("dimens.xml", ignoreCase = true) ||
            fileName.equals("attrs.xml", ignoreCase = true) ||
            fileName.equals("arrays.xml", ignoreCase = true)
        ) {
            return false
        }
        val rootTag = extractFirstElementTag(content)
        if (rootTag.isEmpty()) return true
        val nonLayoutRootTags = setOf(
            "manifest",
            "resources",
            "vector",
            "animated-vector",
            "adaptive-icon",
            "selector",
            "shape",
            "layer-list",
            "ripple",
            "inset",
            "paths",
            "network-security-config",
            "full-backup-content",
            "data-extraction-rules",
            "preference-headers",
            "PreferenceScreen",
            "menu",
            "set",
            "alpha",
            "scale",
            "translate",
            "rotate",
            "animator",
            "objectAnimator"
        )
        return rootTag !in nonLayoutRootTags
    }

    private fun extractFirstElementTag(xml: String): String {
        var i = 0
        val n = xml.length
        while (i < n) {
            val lt = xml.indexOf('<', i)
            if (lt < 0 || lt + 1 >= n) return ""
            val next = xml[lt + 1]
            if (next == '?') {
                val endPi = xml.indexOf("?>", lt + 2)
                i = if (endPi >= 0) endPi + 2 else n
            } else if (next == '!') {
                if (xml.startsWith("<!--", lt)) {
                    val endComment = xml.indexOf("-->", lt + 4)
                    i = if (endComment >= 0) endComment + 3 else n
                } else {
                    val gt = xml.indexOf('>', lt + 2)
                    i = if (gt >= 0) gt + 1 else n
                }
            } else if (next == '/') {
                val gt = xml.indexOf('>', lt + 2)
                i = if (gt >= 0) gt + 1 else n
            } else {
                var j = lt + 1
                while (j < n && !xml[j].isWhitespace() && xml[j] != '>' && xml[j] != '/') {
                    j++
                }
                return xml.substring(lt + 1, j).trim()
            }
        }
        return ""
    }

    fun defaultRootLayout(): XmlViewNode {
        return XmlViewNode(
            tag = "LinearLayout",
            attributes = linkedMapOf(
                "xmlns:android" to "http://schemas.android.com/apk/res/android",
                "android:layout_width" to "match_parent",
                "android:layout_height" to "match_parent",
                "android:orientation" to "vertical",
                "android:gravity" to "center",
                "android:padding" to "24dp",
                "android:background" to "#FAFAFA"
            ),
            children = listOf(
                XmlViewNode(
                    tag = "TextView",
                    attributes = linkedMapOf(
                        "android:id" to "@+id/greeting_text",
                        "android:layout_width" to "wrap_content",
                        "android:layout_height" to "wrap_content",
                        "android:text" to "Hello, World!",
                        "android:textSize" to "20sp",
                        "android:textStyle" to "bold",
                        "android:textColor" to "#212121"
                    )
                )
            )
        )
    }

    fun parseXmlToTree(xmlContent: String): XmlViewNode {
        if (xmlContent.isBlank()) {
            return defaultRootLayout()
        }
        return try {
            val parser = SimpleXmlTreeParser(xmlContent)
            parser.parseRoot() ?: defaultRootLayout()
        } catch (_: Exception) {
            defaultRootLayout()
        }
    }

    fun serializeToXml(root: XmlViewNode): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        val needsAppNs = treeNeedsAppNamespace(root)
        val rootAttrs = LinkedHashMap<String, String>()
        rootAttrs["xmlns:android"] = root.attributes["xmlns:android"]
            ?: "http://schemas.android.com/apk/res/android"
        if (needsAppNs || root.attributes.containsKey("xmlns:app")) {
            rootAttrs["xmlns:app"] = root.attributes["xmlns:app"]
                ?: "http://schemas.android.com/apk/res-auto"
        }
        if (root.attributes.containsKey("xmlns:tools")) {
            rootAttrs["xmlns:tools"] = root.attributes["xmlns:tools"]
                ?: "http://schemas.android.com/tools"
        }
        for ((k, v) in root.attributes) {
            if (!k.startsWith("xmlns:")) {
                rootAttrs[k] = v
            }
        }
        val normalizedRoot = root.copy(attributes = rootAttrs)
        serializeNode(normalizedRoot, indentLevel = 0, sb = sb)
        return sb.toString()
    }

    private fun treeNeedsAppNamespace(node: XmlViewNode): Boolean {
        if (node.attributes.keys.any { it.startsWith("app:") }) return true
        return node.children.any { treeNeedsAppNamespace(it) }
    }

    private fun serializeNode(node: XmlViewNode, indentLevel: Int, sb: StringBuilder) {
        val indent = "    ".repeat(indentLevel)
        val attrIndent = "    ".repeat(indentLevel + 1)
        sb.append(indent).append('<').append(node.tag)

        val orderedEntries = orderAttributes(node.attributes)
        if (orderedEntries.isEmpty()) {
            if (node.children.isEmpty()) {
                sb.append(" />\n")
                return
            } else {
                sb.append(">\n")
            }
        } else {
            for ((idx, entry) in orderedEntries.withIndex()) {
                sb.append('\n').append(attrIndent)
                    .append(entry.key)
                    .append("=\"")
                    .append(escapeXmlAttr(entry.value))
                    .append('"')
                if (idx == orderedEntries.lastIndex) {
                    if (node.children.isEmpty()) {
                        sb.append(" />\n")
                        return
                    } else {
                        sb.append(">\n")
                    }
                }
            }
        }

        for (child in node.children) {
            serializeNode(child, indentLevel + 1, sb)
        }
        sb.append(indent).append("</").append(node.tag).append(">\n")
    }

    private fun orderAttributes(attrs: Map<String, String>): List<Map.Entry<String, String>> {
        val priorityOrder = listOf(
            "xmlns:android",
            "xmlns:app",
            "xmlns:tools",
            "android:id",
            "style",
            "layout",
            "android:layout_width",
            "android:layout_height",
            "android:layout_weight",
            "android:orientation",
            "android:gravity",
            "android:layout_gravity",
            "android:padding",
            "android:layout_margin",
            "android:background",
            "android:text",
            "android:hint",
            "android:textSize",
            "android:textStyle",
            "android:textColor"
        )
        val result = ArrayList<Map.Entry<String, String>>(attrs.size)
        val addedKeys = HashSet<String>()
        for (key in priorityOrder) {
            for (entry in attrs.entries) {
                if (entry.key == key) {
                    result.add(entry)
                    addedKeys.add(key)
                }
            }
        }
        for (entry in attrs.entries) {
            if (entry.key !in addedKeys) {
                result.add(entry)
            }
        }
        return result
    }

    private fun escapeXmlAttr(raw: String): String {
        return buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    '&' -> append("&amp;")
                    '"' -> append("&quot;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    else -> append(ch)
                }
            }
        }
    }

    fun findNodeById(root: XmlViewNode, targetId: String): XmlViewNode? {
        if (root.id == targetId) return root
        for (child in root.children) {
            val found = findNodeById(child, targetId)
            if (found != null) return found
        }
        return null
    }

    fun findParentOfNode(root: XmlViewNode, targetId: String): XmlViewNode? {
        for (child in root.children) {
            if (child.id == targetId) return root
            val found = findParentOfNode(child, targetId)
            if (found != null) return found
        }
        return null
    }

    fun updateNodeAttribute(
        root: XmlViewNode,
        targetId: String,
        attrName: String,
        attrValue: String?
    ): XmlViewNode {
        if (root.id == targetId) {
            val updated = LinkedHashMap(root.attributes)
            if (attrValue == null) {
                updated.remove(attrName)
            } else {
                updated[attrName] = attrValue
            }
            return root.copy(attributes = updated)
        }
        return root.copy(
            children = root.children.map { updateNodeAttribute(it, targetId, attrName, attrValue) }
        )
    }

    /**
     * Returns the list of context-aware [InsertionPlacement] options available when tapping [targetNode].
     */
    fun getAvailablePlacementsForNode(root: XmlViewNode, targetNode: XmlViewNode): List<InsertionPlacement> {
        val placements = ArrayList<InsertionPlacement>()
        val shortTag = targetNode.shortTagName

        if (targetNode.isContainer) {
            when (shortTag) {
                "LinearLayout", "RadioGroup", "TableLayout", "AppBarLayout" -> {
                    val isHorizontal = (targetNode.attributes["android:orientation"] ?: "vertical")
                        .equals("horizontal", ignoreCase = true)
                    if (isHorizontal) {
                        placements.add(InsertionPlacement.INSIDE_START)
                        placements.add(InsertionPlacement.INSIDE_END)
                    } else {
                        placements.add(InsertionPlacement.INSIDE_TOP)
                        placements.add(InsertionPlacement.INSIDE_BOTTOM)
                    }
                }
                "TableRow", "HorizontalScrollView" -> {
                    placements.add(InsertionPlacement.INSIDE_START)
                    placements.add(InsertionPlacement.INSIDE_END)
                }
                "RelativeLayout", "FrameLayout", "ConstraintLayout", "CoordinatorLayout",
                "CardView", "MaterialCardView" -> {
                    placements.add(InsertionPlacement.INSIDE_TOP_START)
                    placements.add(InsertionPlacement.INSIDE_CENTER)
                    placements.add(InsertionPlacement.INSIDE_BOTTOM_CENTER)
                    placements.add(InsertionPlacement.INSIDE_BOTTOM_END)
                }
                else -> {
                    placements.add(InsertionPlacement.INSIDE_TOP)
                    placements.add(InsertionPlacement.INSIDE_BOTTOM)
                }
            }
        }

        val parent = findParentOfNode(root, targetNode.id)
        if (parent != null && parent.isContainer) {
            val parentShort = parent.shortTagName
            val parentHorizontal = (parentShort == "LinearLayout" &&
                (parent.attributes["android:orientation"] ?: "vertical").equals("horizontal", ignoreCase = true)) ||
                parentShort == "TableRow" ||
                parentShort == "HorizontalScrollView"
            if (parentHorizontal) {
                placements.add(InsertionPlacement.BEFORE_LEFT)
                placements.add(InsertionPlacement.AFTER_RIGHT)
            } else {
                placements.add(InsertionPlacement.BEFORE_ABOVE)
                placements.add(InsertionPlacement.AFTER_BELOW)
            }
        }

        return placements
    }

    /**
     * Inserts [newChild] relative to [targetNodeId] according to [placement].
     */
    fun insertNodeAtPlacement(
        root: XmlViewNode,
        targetNodeId: String,
        newChild: XmlViewNode,
        placement: InsertionPlacement
    ): XmlViewNode {
        val target = findNodeById(root, targetNodeId) ?: root
        val parent = findParentOfNode(root, target.id)

        val configuredChild = configureChildForPlacement(
            child = newChild,
            container = if (placement.name.startsWith("INSIDE_")) target else (parent ?: root),
            placement = placement
        )

        return when (placement) {
            InsertionPlacement.INSIDE_TOP,
            InsertionPlacement.INSIDE_START,
            InsertionPlacement.INSIDE_TOP_START -> {
                prependChildToTarget(root, target.id, configuredChild)
            }
            InsertionPlacement.INSIDE_BOTTOM,
            InsertionPlacement.INSIDE_END,
            InsertionPlacement.INSIDE_CENTER,
            InsertionPlacement.INSIDE_BOTTOM_CENTER,
            InsertionPlacement.INSIDE_BOTTOM_END -> {
                appendChildToTarget(root, target.id, configuredChild)
            }
            InsertionPlacement.BEFORE_ABOVE,
            InsertionPlacement.BEFORE_LEFT -> {
                if (parent != null) {
                    insertSiblingRelativeToTarget(root, parent.id, target.id, configuredChild, before = true)
                } else {
                    prependChildToTarget(root, root.id, configuredChild)
                }
            }
            InsertionPlacement.AFTER_BELOW,
            InsertionPlacement.AFTER_RIGHT -> {
                if (parent != null) {
                    insertSiblingRelativeToTarget(root, parent.id, target.id, configuredChild, before = false)
                } else {
                    appendChildToTarget(root, root.id, configuredChild)
                }
            }
        }
    }

    private fun configureChildForPlacement(
        child: XmlViewNode,
        container: XmlViewNode,
        placement: InsertionPlacement
    ): XmlViewNode {
        val containerShort = container.shortTagName
        val updatedAttrs = LinkedHashMap(child.attributes)
        when (placement) {
            InsertionPlacement.INSIDE_CENTER -> {
                if (containerShort == "RelativeLayout") {
                    updatedAttrs["android:layout_centerInParent"] = "true"
                } else {
                    updatedAttrs["android:layout_gravity"] = "center"
                }
            }
            InsertionPlacement.INSIDE_BOTTOM_CENTER -> {
                if (containerShort == "RelativeLayout") {
                    updatedAttrs["android:layout_alignParentBottom"] = "true"
                    updatedAttrs["android:layout_centerHorizontal"] = "true"
                } else {
                    updatedAttrs["android:layout_gravity"] = "bottom|center_horizontal"
                }
            }
            InsertionPlacement.INSIDE_BOTTOM_END -> {
                if (containerShort == "RelativeLayout") {
                    updatedAttrs["android:layout_alignParentBottom"] = "true"
                    updatedAttrs["android:layout_alignParentEnd"] = "true"
                } else {
                    updatedAttrs["android:layout_gravity"] = "bottom|end"
                }
            }
            else -> {}
        }
        return child.copy(attributes = updatedAttrs)
    }

    fun addChildToContainerOrParent(
        root: XmlViewNode,
        selectedNodeId: String,
        newChild: XmlViewNode
    ): XmlViewNode {
        val selected = findNodeById(root, selectedNodeId) ?: root
        return if (selected.isContainer) {
            insertNodeAtPlacement(root, selected.id, newChild, InsertionPlacement.INSIDE_BOTTOM)
        } else {
            insertNodeAtPlacement(root, selected.id, newChild, InsertionPlacement.AFTER_BELOW)
        }
    }

    private fun prependChildToTarget(
        node: XmlViewNode,
        targetContainerId: String,
        newChild: XmlViewNode
    ): XmlViewNode {
        if (node.id == targetContainerId) {
            return node.copy(children = listOf(newChild) + node.children)
        }
        return node.copy(
            children = node.children.map { prependChildToTarget(it, targetContainerId, newChild) }
        )
    }

    private fun appendChildToTarget(
        node: XmlViewNode,
        targetContainerId: String,
        newChild: XmlViewNode
    ): XmlViewNode {
        if (node.id == targetContainerId) {
            return node.copy(children = node.children + newChild)
        }
        return node.copy(
            children = node.children.map { appendChildToTarget(it, targetContainerId, newChild) }
        )
    }

    private fun insertSiblingRelativeToTarget(
        node: XmlViewNode,
        parentId: String,
        siblingId: String,
        newChild: XmlViewNode,
        before: Boolean
    ): XmlViewNode {
        if (node.id == parentId) {
            val idx = node.children.indexOfFirst { it.id == siblingId }
            val updatedList = ArrayList<XmlViewNode>(node.children.size + 1)
            if (idx >= 0) {
                val insertPos = if (before) idx else idx + 1
                updatedList.addAll(node.children.subList(0, insertPos))
                updatedList.add(newChild)
                updatedList.addAll(node.children.subList(insertPos, node.children.size))
            } else {
                updatedList.addAll(node.children)
                updatedList.add(newChild)
            }
            return node.copy(children = updatedList)
        }
        return node.copy(
            children = node.children.map {
                insertSiblingRelativeToTarget(it, parentId, siblingId, newChild, before)
            }
        )
    }

    fun deleteNode(root: XmlViewNode, targetId: String): XmlViewNode {
        if (root.id == targetId) {
            return root
        }
        val filtered = root.children
            .filter { it.id != targetId }
            .map { deleteNode(it, targetId) }
        return root.copy(children = filtered)
    }

    fun moveNodeOffset(root: XmlViewNode, targetId: String, delta: Int): XmlViewNode {
        val idx = root.children.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val newIdx = (idx + delta).coerceIn(0, root.children.lastIndex)
            if (newIdx == idx) return root
            val mutable = root.children.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(newIdx, item)
            return root.copy(children = mutable)
        }
        return root.copy(
            children = root.children.map { moveNodeOffset(it, targetId, delta) }
        )
    }

    fun duplicateNode(root: XmlViewNode, targetId: String): Pair<XmlViewNode, String?> {
        if (root.id == targetId) return root to null
        val usedIds = HashSet<String>()
        collectAllAndroidIds(root, usedIds)
        var createdId: String? = null

        fun cloneWithNewIds(node: XmlViewNode): XmlViewNode {
            val newNodeId = UUID.randomUUID().toString()
            val newAttrs = LinkedHashMap(node.attributes)
            val oldAndroidId = node.androidId
            if (oldAndroidId.isNotEmpty()) {
                val baseName = oldAndroidId.replace(Regex("_\\d+$"), "")
                var counter = 2
                var nextId = "${baseName}_$counter"
                while (nextId in usedIds) {
                    counter++
                    nextId = "${baseName}_$counter"
                }
                usedIds.add(nextId)
                newAttrs["android:id"] = "@+id/$nextId"
            }
            return XmlViewNode(
                id = newNodeId,
                tag = node.tag,
                attributes = newAttrs,
                children = node.children.map { cloneWithNewIds(it) }
            )
        }

        fun recurse(current: XmlViewNode): XmlViewNode {
            val idx = current.children.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val cloned = cloneWithNewIds(current.children[idx])
                createdId = cloned.id
                val list = current.children.toMutableList()
                list.add(idx + 1, cloned)
                return current.copy(children = list)
            }
            return current.copy(children = current.children.map { recurse(it) })
        }

        val updatedRoot = recurse(root)
        return updatedRoot to createdId
    }

    private fun collectAllAndroidIds(node: XmlViewNode, out: MutableSet<String>) {
        if (node.androidId.isNotEmpty()) {
            out.add(node.androidId)
        }
        for (c in node.children) {
            collectAllAndroidIds(c, out)
        }
    }

    fun flattenTreeWithDepth(root: XmlViewNode): List<Pair<XmlViewNode, Int>> {
        val out = ArrayList<Pair<XmlViewNode, Int>>()
        fun walk(node: XmlViewNode, depth: Int) {
            out.add(node to depth)
            for (child in node.children) {
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return out
    }
}

private class SimpleXmlTreeParser(private val src: String) {
    private var pos = 0
    private val len = src.length

    fun parseRoot(): XmlViewNode? {
        skipTriviaAndHeaders()
        return parseElement()
    }

    private fun skipTriviaAndHeaders() {
        while (pos < len) {
            skipWhitespace()
            if (pos >= len) return
            if (src.startsWith("<?", pos)) {
                val end = src.indexOf("?>", pos + 2)
                pos = if (end >= 0) end + 2 else len
            } else if (src.startsWith("<!--", pos)) {
                val end = src.indexOf("-->", pos + 4)
                pos = if (end >= 0) end + 3 else len
            } else if (src.startsWith("<!", pos)) {
                val end = src.indexOf('>', pos + 2)
                pos = if (end >= 0) end + 1 else len
            } else {
                break
            }
        }
    }

    private fun parseElement(): XmlViewNode? {
        skipTriviaAndHeaders()
        if (pos >= len || src[pos] != '<') return null
        if (pos + 1 < len && src[pos + 1] == '/') return null

        pos++ // consume '<'
        val tagName = readName()
        if (tagName.isEmpty()) return null

        val attrs = LinkedHashMap<String, String>()
        var selfClosing = false

        while (pos < len) {
            skipWhitespace()
            if (pos >= len) break
            if (src.startsWith("/>", pos)) {
                selfClosing = true
                pos += 2
                break
            } else if (src[pos] == '>') {
                pos++
                break
            } else {
                val attrName = readName()
                if (attrName.isEmpty()) {
                    pos++
                    continue
                }
                skipWhitespace()
                var attrValue = ""
                if (pos < len && src[pos] == '=') {
                    pos++
                    skipWhitespace()
                    attrValue = readAttrValue()
                }
                attrs[attrName] = unescapeXmlAttr(attrValue)
            }
        }

        val children = ArrayList<XmlViewNode>()
        if (!selfClosing) {
            while (pos < len) {
                skipTriviaAndHeaders()
                if (pos >= len) break
                if (src.startsWith("</", pos)) {
                    val closeEnd = src.indexOf('>', pos + 2)
                    pos = if (closeEnd >= 0) closeEnd + 1 else len
                    break
                } else if (src[pos] == '<') {
                    val child = parseElement()
                    if (child != null) {
                        children.add(child)
                    } else {
                        break
                    }
                } else {
                    val nextLt = src.indexOf('<', pos)
                    pos = if (nextLt >= 0) nextLt else len
                }
            }
        }

        return XmlViewNode(
            tag = tagName,
            attributes = attrs,
            children = children
        )
    }

    private fun readName(): String {
        val start = pos
        while (pos < len) {
            val c = src[pos]
            if (c.isWhitespace() || c == '=' || c == '>' || c == '/' || c == '<' || c == '"' || c == '\'') {
                break
            }
            pos++
        }
        return src.substring(start, pos)
    }

    private fun readAttrValue(): String {
        if (pos >= len) return ""
        val quote = src[pos]
        if (quote == '"' || quote == '\'') {
            pos++
            val start = pos
            val end = src.indexOf(quote, start)
            return if (end >= 0) {
                pos = end + 1
                src.substring(start, end)
            } else {
                pos = len
                src.substring(start)
            }
        } else {
            val start = pos
            while (pos < len && !src[pos].isWhitespace() && src[pos] != '>' && src[pos] != '/') {
                pos++
            }
            return src.substring(start, pos)
        }
    }

    private fun skipWhitespace() {
        while (pos < len && src[pos].isWhitespace()) {
            pos++
        }
    }

    private fun unescapeXmlAttr(raw: String): String {
        return raw
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}
