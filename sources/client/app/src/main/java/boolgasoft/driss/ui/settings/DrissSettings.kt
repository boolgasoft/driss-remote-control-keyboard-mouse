package boolgasoft.driss.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import boolgasoft.funcboard.KeyboardSettings
import boolgasoft.funcboard.LayoutCatalog
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.ui.view.TouchpadArea
import boolgasoft.driss.ui.keyboard.AndroidLayouts
import java.util.Locale

/**
 * The settings of the app, defined once: their key in the preferences, their
 * default, and for the numbers their bounds. The settings screen shows them, App writes
 * the defaults at start. The values stay text in the preferences, as before: the rest of
 * the app reads them unchanged.
 */
object DrissSettings {

    /** A number typed in a free field, checked before the field closes. */
    class Number(
        val key: String,
        val default: String,
        val title: Int,
        val summary: Int?,
        val integer: Boolean,
        /** The lowest value allowed. */
        val min: Double,
        /** The highest value allowed; for some, it depends on the screen. */
        val max: (Context) -> Double,
    )

    class Flag(
        val key: String,
        val default: Boolean,
        val title: Int,
        val summary: Int?,
    )

    /** In % of the screen height; the touchpad has the rest. */
    val KEYBOARD_HEIGHT = Number("keyboard_height", KeyboardSettings.DEFAULT_HEIGHT_PERCENT.toString(),
        R.string.text_keyboard_height, R.string.text_keyboard_height_summary, integer = true,
        min = KeyboardSettings.MIN_HEIGHT_PERCENT.toDouble(),
        max = { KeyboardSettings.MAX_HEIGHT_PERCENT.toDouble() })

    /** The keyboard's, apart from the touchpad's (LONG_PRESS_DELAY). */
    val KEYBOARD_LONG_PRESS_DELAY = Number("keyboard_long_press_delay",
        KeyboardSettings.DEFAULT_LONG_PRESS_DELAY_MS.toString(), R.string.text_long_press_delay,
        R.string.text_keyboard_long_press_summary, integer = true,
        min = KeyboardSettings.MIN_LONG_PRESS_DELAY_MS.toDouble(),
        max = { KeyboardSettings.MAX_LONG_PRESS_DELAY_MS.toDouble() })

    /**
     * In ms, 0 for none. Short ones are not felt on every phone (the motor has no time to
     * start: 20 ms on a Honor 10); 50 ms is felt on all seen.
     */
    val KEYBOARD_VIBRATION = Number("keyboard_vibration_length", "50", R.string.text_keyboard_vibration,
        R.string.text_vibration_summary, integer = true, min = 0.0, max = { 200.0 })

    val POINTER_SPEED = Number("pointer_speed", "2", R.string.text_pointer_speed,
        R.string.text_pointer_speed_summary, integer = false, min = 0.1, max = { 20.0 })

    /**
     * In dp: up to a third of the touchpad's width (portrait), the screen less its two margins; 0
     * for no wheel area: two fingers then turn the wheel, anywhere.
     */
    val WHEEL_AREA_WIDTH = Number("wheel_bar_width", "75", R.string.text_wheel_area_width,
        R.string.text_wheel_area_width_summary, integer = false, min = 0.0, max = { context ->
            val lMetrics = context.resources.displayMetrics
            val lWidth = minOf(lMetrics.widthPixels, lMetrics.heightPixels) -
                2 * context.resources.getDimension(R.dimen.driss_gap)
            Math.floor(lWidth / lMetrics.density * TouchpadArea.MAX_WHEEL_SHARE.toDouble())
        })

    /** In pixels: up to the height the touchpad has, the screen without the keyboard. */
    val WHEEL_STEP = Number("wheel_distance", "30", R.string.text_wheel_step,
        R.string.text_wheel_step_summary, integer = true, min = 1.0, max = { context ->
            val lKeyboard = keyboardSettings(App.getPreferences()).heightPercent
            Math.floor(context.resources.displayMetrics.heightPixels * (100 - lKeyboard) / 100.0)
        })

    val WHEEL_ACCELERATION = Number("wheel_acceleration", "2", R.string.text_wheel_acceleration,
        null, integer = false, min = 0.0, max = { 20.0 })

    val DOUBLE_CLICK_DELAY = Number("control_dblclick_delay", "350", R.string.text_dblclick_delay,
        R.string.text_dblclick_delay_summary, integer = true, min = 0.0, max = { 2000.0 })

    val LONG_PRESS_DELAY = Number("control_hold_delay", "500", R.string.text_long_press_delay,
        R.string.text_long_press_delay_summary, integer = true, min = 100.0, max = { 2000.0 })

    val CLICK_TOLERANCE = Number("control_motionless_distance", "5", R.string.text_click_tolerance,
        R.string.text_click_tolerance_summary, integer = true, min = 0.0, max = { 50.0 })

    /** The "Pointer and wheel" section, in order. */
    val POINTER_AND_WHEEL = listOf(POINTER_SPEED, WHEEL_AREA_WIDTH, WHEEL_STEP,
        WHEEL_ACCELERATION, DOUBLE_CLICK_DELAY, LONG_PRESS_DELAY, CLICK_TOLERANCE)

    /** The touchpad's and the mouse buttons', apart from the keyboard's: in ms, 0 for none. */
    val TOUCHPAD_VIBRATION = Number("touchpad_vibration_length", "50", R.string.text_touchpad_vibration,
        R.string.text_vibration_summary, integer = true, min = 0.0, max = { 200.0 })

    /**
     * The switches the two lengths replace: an app updated keeps "no vibration" (0), and
     * the old keys stay, for an older app put back.
     */
    private val VIBRATION_SWITCHES = mapOf(KEYBOARD_VIBRATION to "keyboard_vibration",
        TOUCHPAD_VIBRATION to "feedback_vibration")

    val FOLLOW_REMOTE = Flag("layout_auto_switch", false, R.string.text_layout_auto_switch,
        R.string.text_layout_auto_switch_summary)
    val SHOW_WHEN_LOCKED = Flag("show_when_locked", false, R.string.text_show_when_locked,
        R.string.text_show_when_locked_summary)
    /** A newer version asked to GitHub at each start (AppUpdateCheck). */
    val UPDATE_CHECK = Flag("update_check", true, R.string.text_update_check,
        R.string.text_update_check_summary)
    val DEBUG = Flag("debug_enabled", false, R.string.text_debug, null)

    /** The "Options" section, in order. */
    val OPTIONS = listOf(SHOW_WHEN_LOCKED, UPDATE_CHECK, DEBUG)

    /** The keyboard's settings, as the preferences hold them. */
    @JvmStatic
    fun keyboardSettings(preferences: SharedPreferences): KeyboardSettings = KeyboardSettings(
        heightPercent = intOf(preferences, KEYBOARD_HEIGHT),
        longPressDelayMs = intOf(preferences, KEYBOARD_LONG_PRESS_DELAY),
        vibration = keyboardVibrationMs(preferences) > 0,
    )

    /** A key's vibration, in ms; 0 for none. */
    fun keyboardVibrationMs(preferences: SharedPreferences): Int = intOf(preferences, KEYBOARD_VIBRATION)

    /** The touchpad's vibration, in ms; 0 for none. */
    fun touchpadVibrationMs(preferences: SharedPreferences): Int = intOf(preferences, TOUCHPAD_VIBRATION)

    private fun intOf(preferences: SharedPreferences, number: Number): Int =
        (preferences.getString(number.key, null) ?: number.default).toIntOrNull()
            ?: number.default.toInt()

    /** The layout shown in the main window: an id, or LayoutCatalog.SYSTEM. */
    const val KEYBOARD_LAYOUT = "keyboard_layout"

    /** The layout shown in the main window, SYSTEM resolved. */
    fun currentLayout(catalog: List<LayoutCatalog.Entry>): String {
        val lId = App.getPreferences().getString(KEYBOARD_LAYOUT, null) ?: LayoutCatalog.SYSTEM
        return if (lId == LayoutCatalog.SYSTEM) AndroidLayouts.deviceLayout(catalog) else lId
    }

    /** A layout chosen away from the main window: shown there on return, among my layouts. */
    fun chooseLayout(catalog: List<LayoutCatalog.Entry>, id: String) {
        App.getPreferences().edit { putString(KEYBOARD_LAYOUT, id) }
        AndroidLayouts.myLayouts(AndroidLayouts.deviceLayout(catalog)).add(id)
    }

    /**
     * Writes the default of every setting not set yet; the others are kept, but a wheel area
     * wider than allowed: older versions took up to the whole touchpad. Brought back to the most.
     */
    @JvmStatic
    fun applyDefaults(preferences: SharedPreferences, context: Context) {
        preferences.edit {
            for ((lNumber, lSwitch) in VIBRATION_SWITCHES) {
                if (!preferences.contains(lNumber.key)) {
                    putString(lNumber.key, if (preferences.getBoolean(lSwitch, true)) lNumber.default else "0")
                }
            }
            for (lNumber in listOf(KEYBOARD_HEIGHT, KEYBOARD_LONG_PRESS_DELAY) + POINTER_AND_WHEEL) {
                if (!preferences.contains(lNumber.key)) {
                    putString(lNumber.key, lNumber.default)
                }
            }
            val lWheelMax = WHEEL_AREA_WIDTH.max(context)
            val lWheel = preferences.getString(WHEEL_AREA_WIDTH.key, null) ?: WHEEL_AREA_WIDTH.default
            if ((lWheel.toDoubleOrNull() ?: 0.0) > lWheelMax) {
                putString(WHEEL_AREA_WIDTH.key, format(lWheelMax))
            }
            for (lFlag in listOf(FOLLOW_REMOTE) + OPTIONS) {
                if (!preferences.contains(lFlag.key)) {
                    putBoolean(lFlag.key, lFlag.default)
                }
            }
        }
    }

    /**
     * The value typed, as it is to be kept (a dot for the decimals, a comma accepted), or
     * null when it is not a number of the setting's kind within its bounds.
     */
    fun check(number: Number, typed: String, context: Context): String? {
        val lText = typed.trim().replace(',', '.')
        val lValue = if (number.integer) lText.toIntOrNull()?.toDouble() else lText.toDoubleOrNull()
        if (lValue == null || lValue.isNaN() || lValue < number.min || lValue > number.max(context)) {
            return null
        }
        return if (number.integer) lValue.toInt().toString() else lText
    }

    /** A bound as shown in the error message: Western digits, no useless ".0". */
    fun format(value: Double): String =
        if (value == Math.floor(value)) value.toLong().toString()
        else String.format(Locale.ROOT, "%s", value)
}
