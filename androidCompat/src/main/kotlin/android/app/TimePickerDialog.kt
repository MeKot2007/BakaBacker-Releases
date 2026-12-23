package android.app

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/**
 * Desktop-реализация android.app.TimePickerDialog: модальный диалог выбора времени
 * (часы и минуты — счётчики, как системный диалог Android в режиме «переключатели»).
 */
class TimePickerDialog(
    context: Context,
    listener: OnTimeSetListener?,
    hourOfDay: Int,
    minute: Int,
    is24HourView: Boolean
) {
    fun interface OnTimeSetListener {
        fun onTimeSet(view: TimePicker?, hourOfDay: Int, minute: Int)
    }

    private val listener: OnTimeSetListener? = listener
    private val hourSpinner = JSpinner(SpinnerNumberModel(hourOfDay.coerceIn(0, 23), 0, 23, 1))
    private val minuteSpinner = JSpinner(SpinnerNumberModel(minute.coerceIn(0, 59), 0, 59, 1))
    private val is24HourView = is24HourView
    private var dialog: JDialog? = null

    init {
        hourSpinner.editor = JSpinner.NumberEditor(hourSpinner, "00")
        minuteSpinner.editor = JSpinner.NumberEditor(minuteSpinner, "00")
    }

    fun show() {
        AndroidCompatEnv.runOnMain { showDialog() }
    }

    fun dismiss() {
        AndroidCompatEnv.runOnMain { dialog?.dispose() }
    }

    fun updateTime(hourOfDay: Int, minuteOfHour: Int) {
        hourSpinner.value = hourOfDay.coerceIn(0, 23)
        minuteSpinner.value = minuteOfHour.coerceIn(0, 59)
    }

    private fun showDialog() {
        val owner = Frame.getFrames().firstOrNull { it.isVisible }
        val modal = JDialog(owner, "Выберите время", true)
        dialog = modal

        val pickers = JPanel(FlowLayout(FlowLayout.CENTER, 12, 8)).apply {
            add(JLabel("ЧЧ"))
            add(hourSpinner)
            add(JLabel(":"))
            add(minuteSpinner)
            add(JLabel("ММ"))
        }
        val buttons = JPanel(FlowLayout(FlowLayout.CENTER, 12, 4)).apply {
            add(JButton("ОК").apply {
                addActionListener {
                    val hour = (hourSpinner.value as Int).coerceIn(0, 23)
                    val minute = (minuteSpinner.value as Int).coerceIn(0, 59)
                    modal.dispose()
                    listener?.onTimeSet(null, hour, minute)
                }
            })
            add(JButton("Отмена").apply { addActionListener { modal.dispose() } })
        }
        val content = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder(16, 24, 12, 24)
            add(pickers)
            add(Box.createVerticalStrut(12))
            add(buttons)
        }
        modal.defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
        modal.addWindowListener(object : WindowAdapter() {
            override fun windowClosed(e: WindowEvent) {
                dialog = null
            }
        })
        modal.contentPane = content
        modal.pack()
        modal.minimumSize = Dimension(modal.width, modal.height)
        modal.setLocationRelativeTo(owner)
        modal.isVisible = true
        SwingUtilities.invokeLater { hourSpinner.requestFocusInWindow() }
    }
}

/** Заглушка android.widget.TimePicker: представление в диалоге на Desktop — счётчики Swing. */
class TimePicker
