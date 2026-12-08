package com.killersparrow1.clashtrackers.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.AppSettings
import com.killersparrow1.clashtrackers.core.WinterVillage
import com.killersparrow1.clashtrackers.sync.SyncRunner
import com.killersparrow1.clashtrackers.widget.WinterVillageGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * One-time offer, once a year while the holiday theme is available: switch every widget to it. Yes switches (and the
 * widgets go back by themselves when the window ends); No or closing the sheet keeps the current theme. Either answer
 * is remembered for the year. With [test] it shows regardless and Yes really switches (so it can be tried), but the answer is not remembered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WinterThemePrompt(
    blocked: Boolean,
    test: Boolean,
    settings: AppSettings,
    onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
    onTestDone: () -> Unit,
) {
    val context = LocalContext.current
    val year = LocalDate.now().year
    val prefs = remember { context.applicationContext.getSharedPreferences("winter_village", android.content.Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(false) }
    val due = WinterVillageGate.active(context) && !prefs.getBoolean("asked_$year", false) && !WinterVillage.isWinter(settings.widgetTheme)
    LaunchedEffect(due, blocked, test) {
        if (test) { show = true; return@LaunchedEffect }
        if (!due || blocked) { show = false; return@LaunchedEffect }
        delay(2500) // let the app settle first
        show = true
    }
    if (!show) return

    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(Unit) { view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
    fun close(accept: Boolean) {
        show = false
        if (test) onTestDone() else prefs.edit().putBoolean("asked_$year", true).apply()
        if (accept) {
            WinterVillageGate.rememberPrevious(context, 0, settings.widgetTheme)
            onSettingsChange { it.copy(widgetTheme = WinterVillageGate.themeId(context)) }
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                delay(300)
                // Same as picking it in Settings: it is for every widget, so each widget's own choice is dropped.
                runCatching { com.killersparrow1.clashtrackers.data.StateRepository(context).clearWidgetThemes() }
                runCatching { SyncRunner.refreshWidgets(context, "theme") }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { close(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val candy = ImageBitmap_candy()
            val tile = remember(candy) { ImageShader(candy, TileMode.Repeated, TileMode.Repeated) }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(ShaderBrush(tile)))
            val heightPx = { dp: Int -> (dp * context.resources.displayMetrics.density).toInt() }
            val trees = remember {
                // The newest tree stands in the middle, bigger (the 2026 one appears once it has been downloaded). The three
                // beside it are different older years each time, and the snowman always ends the row.
                com.killersparrow1.clashtrackers.widget.ClashmasTree.ensureCurrent(context)
                val years = (runCatching { context.assets.list("clashmas") }.getOrNull() ?: emptyArray())
                    .mapNotNull { Regex("^(\\d{4})\\.webp$").matchEntire(it)?.groupValues?.get(1) }
                val current = com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(years.map { it.toInt() }, year)?.toString()
                val side = (years - setOfNotNull(current)).shuffled().take(3)
                listOf(
                    treeAsset(context, side.getOrNull(0) ?: "", heightPx(66)) to 66,
                    treeAsset(context, side.getOrNull(1) ?: "", heightPx(74)) to 74,
                    com.killersparrow1.clashtrackers.widget.ClashmasTree.bitmap(context, heightPx(104)) to 104,
                    treeAsset(context, side.getOrNull(2) ?: "", heightPx(74)) to 74,
                    treeAsset(context, "snowman", heightPx(48)) to 48,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                trees.forEach { (bmp, _) ->
                    if (bmp != null) Image(bmp.asImageBitmap(), null)
                }
            }
            Text(stringResource(R.string.winter_offer_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.winter_offer_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                for (c in listOf(Color(0xFFF4FAFF), Color(0xFFC62828), Color(0xFF2E7D4F))) {
                    Box(Modifier.size(28.dp).background(c, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                }
            }
            Text(stringResource(R.string.winter_offer_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(onClick = { close(true) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.winter_offer_yes)) }
            TextButton(onClick = { close(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.winter_offer_no)) }
        }
    }
}

private fun treeAsset(c: android.content.Context, name: String, heightPx: Int): android.graphics.Bitmap? = runCatching {
    val src = c.assets.open("clashmas/$name.webp").use { android.graphics.BitmapFactory.decodeStream(it) } ?: return null
    android.graphics.Bitmap.createScaledBitmap(src, (src.width * heightPx.toFloat() / src.height).toInt().coerceAtLeast(1), heightPx, true)
}.getOrNull()

@Composable
private fun ImageBitmap_candy() = androidx.compose.ui.graphics.ImageBitmap.imageResource(R.drawable.candy_tile)
