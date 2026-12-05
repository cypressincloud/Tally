package com.example.budgetapp.miuix

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun interface OnMiuixDatePickedListener {
    fun onDatePicked(year: Int, month: Int, day: Int)
}

fun interface OnMiuixTimePickedListener {
    fun onTimePicked(hour: Int, minute: Int)
}

object MiuixDatePickerHelper {

    @JvmStatic
    fun showDatePicker(
        context: Context,
        initialYear: Int,
        initialMonth: Int,
        initialDay: Int,
        listener: OnMiuixDatePickedListener
    ) {
        val dialog = BottomSheetDialog(context)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MiuixDatePickerSheetContent(
                    initialYear = initialYear.coerceIn(2000, 2050),
                    initialMonth = initialMonth.coerceIn(1, 12),
                    initialDay = initialDay,
                    onCancel = { dialog.dismiss() },
                    onConfirm = { y, m, d ->
                        dialog.dismiss()
                        listener.onDatePicked(y, m, d)
                    }
                )
            }
        }
        dialog.setContentView(composeView)
        dialog.behavior.isDraggable = false
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnShowListener { d ->
            val bsd = d as BottomSheetDialog
            bsd.behavior.isDraggable = false
            bsd.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            val sheet = bsd.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
        }
        dialog.show()
    }

    @JvmStatic
    fun showTimePicker(
        context: Context,
        initialHour: Int,
        initialMinute: Int,
        listener: OnMiuixTimePickedListener
    ) {
        val dialog = BottomSheetDialog(context)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MiuixTimePickerSheetContent(
                    initialHour = initialHour.coerceIn(0, 23),
                    initialMinute = initialMinute.coerceIn(0, 59),
                    onCancel = { dialog.dismiss() },
                    onConfirm = { h, m ->
                        dialog.dismiss()
                        listener.onTimePicked(h, m)
                    }
                )
            }
        }
        dialog.setContentView(composeView)
        dialog.behavior.isDraggable = false
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnShowListener { d ->
            val bsd = d as BottomSheetDialog
            bsd.behavior.isDraggable = false
            bsd.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            val sheet = bsd.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
        }
        dialog.show()
    }
}

@Composable
private fun MiuixDatePickerSheetContent(
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    val hostView = LocalView.current
    var year by remember { mutableIntStateOf(initialYear) }
    var month by remember { mutableIntStateOf(initialMonth) }
    val maxDay = remember(year, month) { YearMonth.of(year, month).lengthOfMonth() }
    var day by remember { mutableIntStateOf(initialDay.coerceIn(1, maxDay)) }
    if (day > maxDay) {
        day = maxDay
    }

    val previewText = remember(year, month, day) {
        try {
            val d = LocalDate.of(year, month, day.coerceIn(1, maxDay))
            d.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA))
        } catch (_: Exception) {
            "${year}年${month}月${day}日"
        }
    }

    BudgetMiuixTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MiuixTheme.colorScheme.surface)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "选择日期",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = previewText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(18.dp))

            val pickerTextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NumberPicker(
                    value = year,
                    onValueChange = {
                        year = it
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    },
                    range = 2000..2050,
                    label = { "${it}年" },
                    wrapAround = false,
                    textStyle = pickerTextStyle,
                    itemHeight = 42.dp,
                    modifier = Modifier.weight(1.35f)
                )
                NumberPicker(
                    value = month,
                    onValueChange = {
                        month = it
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    },
                    range = 1..12,
                    label = { "${it}月" },
                    wrapAround = true,
                    textStyle = pickerTextStyle,
                    itemHeight = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                NumberPicker(
                    value = day.coerceIn(1, maxDay),
                    onValueChange = {
                        day = it
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    },
                    range = 1..maxDay,
                    label = { "${it}日" },
                    wrapAround = true,
                    textStyle = pickerTextStyle,
                    itemHeight = 42.dp,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确定",
                    onClick = {
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onConfirm(year, month, day.coerceIn(1, maxDay))
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}

@Composable
private fun MiuixTimePickerSheetContent(
    initialHour: Int,
    initialMinute: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val hostView = LocalView.current
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }

    val previewText = remember(hour, minute) {
        String.format(Locale.CHINA, "%02d:%02d", hour, minute)
    }

    BudgetMiuixTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MiuixTheme.colorScheme.surface)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "选择时间",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = previewText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(18.dp))

            val pickerTextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NumberPicker(
                    value = hour,
                    onValueChange = {
                        hour = it
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    },
                    range = 0..23,
                    label = { String.format(Locale.CHINA, "%02d 时", it) },
                    wrapAround = true,
                    textStyle = pickerTextStyle,
                    itemHeight = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                NumberPicker(
                    value = minute,
                    onValueChange = {
                        minute = it
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    },
                    range = 0..59,
                    label = { String.format(Locale.CHINA, "%02d 分", it) },
                    wrapAround = true,
                    textStyle = pickerTextStyle,
                    itemHeight = 42.dp,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确定",
                    onClick = {
                        hostView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onConfirm(hour, minute)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}
