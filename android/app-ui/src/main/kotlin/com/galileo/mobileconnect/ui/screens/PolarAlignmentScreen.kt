package com.galileo.mobileconnect.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galileo.mobileconnect.core.state.double
import com.galileo.mobileconnect.core.state.string
import com.galileo.mobileconnect.ui.ActionKind
import com.galileo.mobileconnect.ui.Card
import com.galileo.mobileconnect.ui.LiveRow
import com.galileo.mobileconnect.ui.LocalApp
import com.galileo.mobileconnect.ui.Note
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.galileo.mobileconnect.core.api.ArgumentInfo
import com.galileo.mobileconnect.core.state.bool
import com.galileo.mobileconnect.ui.ActionButton
import com.galileo.mobileconnect.ui.ButtonRow
import com.galileo.mobileconnect.ui.Field
import com.galileo.mobileconnect.ui.OutcomeNote
import com.galileo.mobileconnect.ui.SingleLineChoices
import com.galileo.mobileconnect.ui.Toggle
import com.galileo.mobileconnect.ui.argumentTitle
import com.galileo.mobileconnect.ui.send
import com.galileo.mobileconnect.ui.theme.LocalCompact
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.Locale
import com.galileo.mobileconnect.ui.ScreenScroll
import com.galileo.mobileconnect.ui.Txt
import com.galileo.mobileconnect.ui.ThemedProgress
import com.galileo.mobileconnect.ui.theme.LocalTheme

/**
 * Polar alignment (MAPP-SOL-030, CSURF-145): the error in numbers at the top, the Start and Stop controls, and the latest
 * frame last, small, since the picture is not what the person looks at. The routine measures with three solves and then
 * keeps solving while the altitude and azimuth knobs are turned, so it runs until it is stopped.
 */
@Composable
fun PolarAlignmentScreen() {
    val app = LocalApp.current
    val version = app.value("polar.state.frame.version")?.value.double?.toInt()
    val solveVersion = app.value("solve.frame.version")?.value.double?.toInt()
    ScreenScroll("Polar Alignment") {
        ReadOnlyHint()
        PolarAlignmentReadout()
        PolarControls()
        Card("Latest frame") {
            Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(10.dp))) {
                FramePicture(50.0, false, 0, "${version ?: 0}/${solveVersion ?: 0}", version != null || solveVersion != null)
            }
        }
    }
}

/**
 * The live error as figures: the total, the north-south (altitude) and east-west (azimuth) deviations, and in words what
 * to turn. All of it is the Master's `polar.state`, refreshed on every solve.
 */
@Composable
private fun PolarAlignmentReadout() {
    val app = LocalApp.current
    val theme = LocalTheme.current
    fun number(key: String) = app.value(key)?.value.double
    fun text(key: String) = app.value(key)?.value.string?.takeIf { it.isNotEmpty() }
    val band = when (text("polar.state.error.quality")) {
        "good" -> theme.good
        "fair" -> theme.warning
        else -> theme.danger
    }
    @Composable
    fun figure(label: String, value: String, tag: String, colour: Color = theme.text) {
        Row(
            Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = "$label $value" },
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(label, color = theme.textSecondary)
            Txt(value, size = 22.sp, weight = FontWeight.Bold, color = colour)
        }
    }
    Card("Alignment Results") {
        val phase = text("polar.state.phase")
        val log = (app.value("polar.state.log")?.value as? JsonArray)?.mapNotNull { it.string } ?: emptyList()
        PolarSteps(phase)
        val guides = (app.value("polar.state.error.guides")?.value as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
        val stale = app.value("polar.state.stale")?.value.bool == true
        if (guides.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                guides.forEachIndexed { index, guide -> Box(Modifier.weight(1f)) { PolarArrow(guide, if (index == 0) "polar.azimuth" else "polar.altitude") } }
            }
        }
        if (!stale && app.value("polar.state.running")?.value.bool == true && app.value("polar.state.error.aligned")?.value.bool == true) {
            Txt("✓ Polar alignment complete. Tighten the mount, check both stay ticked, then press Stop.", Modifier.testTag("polar.complete"),
                size = 18.sp, weight = FontWeight.Bold, color = theme.good)
        }
        if (phase != null) {
            // Which phase it is in, how far through, what it is doing now and what the last solve found.
            val running = app.value("polar.state.running")?.value.bool == true
            val step = number("polar.state.step")?.toInt() ?: 0
            val steps = number("polar.state.steps")?.toInt() ?: 3
            val title = when {
                phase == "measuring" && step > 0 -> "Measuring: position $step of $steps"
                phase == "measuring" -> "Preparing: checking where the mount points"
                phase == "adjusting" -> "Adjusting: turn the altitude and azimuth knobs"
                app.value("polar.state.stopped")?.value.bool == true -> "Stopped"
                else -> "Finished"
            }
            Txt(title, Modifier.testTag("polar.phase"), size = 18.sp, weight = FontWeight.Bold, color = if (running) theme.accent else theme.text)
            if (running && phase == "measuring") ThemedProgress(step.toDouble() / maxOf(steps, 1), "Measuring")
            text("polar.state.message")?.let { Txt(it, weight = FontWeight.SemiBold) }
            log.lastOrNull { it.startsWith("Solution:") || it.startsWith("Solver failed") }?.let {
                Txt("Last solve. $it", Modifier.testTag("polar.solve"))
            }
        } else {
            Note("Before you start: level the tripod, set the altitude scale to your latitude, point the polar axis roughly at the celestial pole, and turn tracking on.")
        }
        // Poor-pointing warnings for this run, from the Master.
        (app.value("polar.state.warnings")?.value as? JsonArray)?.mapNotNull { it.string }?.forEach {
            Txt(it, Modifier.testTag("polar.warning"), color = theme.warning, weight = FontWeight.SemiBold)
        }
        // The rating is in words as well as colour: the night theme's colours cannot be told apart.
        val rating = when (text("polar.state.error.quality")) {
            "good" -> " · Good"
            "fair" -> " · Fair"
            "poor" -> " · Poor"
            else -> ""
        }
        number("polar.state.error.total_arcsec")?.let { figure("Total", polarAngle(it) + rating, "polar.total", band) }
        PolarReading()
        if (guides.isEmpty()) {
            // The Master's sign: altitude positive when the axis is too high, azimuth positive when it is east of the pole.
            number("polar.state.error.altitude_arcsec")?.let {
                figure("N–S (altitude)", "${polarAngle(it)} ${if (it >= 0) "high" else "low"}", "polar.altitude")
            }
            number("polar.state.error.azimuth_arcsec")?.let {
                figure("E–W (azimuth)", "${polarAngle(it)} ${if (it >= 0) "east" else "west"}", "polar.azimuth")
            }
            if (number("polar.state.error.total_arcsec") != null) {
                text("polar.state.error.altitude_advice")?.let { Txt(it) }
                text("polar.state.error.azimuth_advice")?.let { Txt(it) }
            }
        }
        // The Master's own log, newest last, kept after the run ends so a failure can still be read.
        val earlier = (if (log.lastOrNull() == text("polar.state.message")) log.dropLast(1) else log).takeLast(8)
        if (phase != null && earlier.isNotEmpty()) {
            Column(Modifier.testTag("polar.log"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt("Activity", color = theme.textSecondary, weight = FontWeight.SemiBold)
                earlier.forEach { Note(it) }
            }
        }
    }
}

/**
 * Which reading the figures are and how old it is, so an unchanged or stale error is never mistaken for a fresh one.
 * A Master that sends no reading number shows nothing here.
 */
@Composable
private fun PolarReading() {
    val app = LocalApp.current
    val theme = LocalTheme.current
    val reading = app.value("polar.state.reading")?.value.double?.toInt() ?: 0
    if (reading == 0) return
    val running = app.value("polar.state.running")?.value.bool == true
    val measuredAt = app.value("polar.state.measured_at")?.value.double
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        while (running) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val age = measuredAt?.let { maxOf(0L, Math.round(now / 1000.0 - it)) }
    val taken = if (running && age != null) ", taken $age s ago" else ""
    val tag = Modifier.testTag("polar.reading")
    if (app.value("polar.state.stale")?.value.bool == true) {
        val problem = app.value("polar.state.problem")?.value.string ?: ""
        Txt("OUT OF DATE. Reading $reading$taken. $problem", tag, color = theme.warning, weight = FontWeight.Bold)
    } else {
        Txt("Reading $reading$taken." + if (running) "" else " Not running, so this will not update.", tag)
    }
}


/** Which of the three steps the run is on: set up, measure, adjust. */
@Composable
private fun PolarSteps(phase: String?) {
    val theme = LocalTheme.current
    val current = when (phase) {
        null -> 0
        "measuring" -> 1
        else -> 2
    }
    Row(Modifier.testTag("polar.steps"), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf("1. Set up", "2. Measure", "3. Adjust").forEachIndexed { index, name ->
            Txt(name, color = if (index == current) theme.accent else theme.textSecondary,
                weight = if (index == current) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

/** One adjuster: a big arrow for which way, how far in degrees, and a tick once the Master says it is there. */
@Composable
private fun PolarArrow(guide: JsonObject, tag: String) {
    val theme = LocalTheme.current
    val done = guide["done"].bool == true
    val direction = guide["direction"].string
    val arrow = when (direction) {
        "left" -> "←"
        "right" -> "→"
        "up" -> "↑"
        "down" -> "↓"
        else -> "✓"
    }
    val words = if (done) "${guide["name"].string ?: ""}: aligned" else "Move ${direction ?: ""}"
    val amount = String.format(Locale.US, "%.1f°", (guide["arcsec"].double ?: 0.0) / 3600.0)
    val colour = if (done) theme.good else theme.warning
    Column(
        Modifier.fillMaxWidth().border(2.dp, colour, RoundedCornerShape(10.dp)).padding(8.dp)
            .testTag(tag).semantics(mergeDescendants = true) { contentDescription = "$words $amount" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(arrow, size = 64.sp, weight = FontWeight.Bold, color = colour)
        Txt(words, color = theme.textSecondary)
        Txt(amount, size = 28.sp, weight = FontWeight.Bold, color = colour)
    }
}

/**
 * Start and Stop on one line straight under the results, then the parameters they use. The two are separate
 * composables sharing the form's values, so the buttons can sit above the fields.
 */
@Composable
private fun PolarControls() {
    val app = LocalApp.current
    // Remembered before anything can return, so what was set survives a moment without control of the Pier.
    val scope = rememberCoroutineScope()
    val text = remember { mutableStateMapOf<String, String>() }
    val flags = remember { mutableStateMapOf<String, Boolean>() }
    var message by remember { mutableStateOf<String?>(null) }
    if (!app.canOperate) return
    val info = app.operation("polar.start")
    val record = app.record("polar.start")
    val running = record?.state?.isOpen == true
    val shown = listOf("exposure_s", "step_deg", "direction", "refraction", "slew_from_zenith")
        .mapNotNull { name -> info?.arguments?.firstOrNull { it.name == name } }
    ButtonRow(
        {
            ActionButton("Start Polar Alignment", kind = ActionKind.Prominent, busy = running, enabled = info != null && info.available && !running, tag = "polar.start") {
                scope.launch { message = send(app, "polar.start", shown, text, flags) }
            }
        },
        { ActionButton("Stop Polar Alignment", enabled = app.operation("polar.stop") != null, tag = "polar.stop") { scope.launch { message = app.perform("polar.stop") } } },
    )
    when {
        info == null -> Note("This Master doesn't offer this yet.")
        !info.available && !running && info.unavailableBecause != null -> Note(info.unavailableBecause!!)
        message != null -> Note(message!!)
        record != null -> OutcomeNote(record)
    }
    Card("Polar Alignment Parameters") {
        Note("Turns the mount to three positions and solves a frame at each, then follows your adjustments live until you stop it.")
        CompositionLocalProvider(LocalCompact provides true) {
            @Composable
            fun cell(argument: ArgumentInfo) {
                when (argument.kind) {
                    ArgumentInfo.Kind.Enum -> {
                        val selected = text[argument.name] ?: argument.defaultValue.string ?: argument.choices.firstOrNull() ?: ""
                        SingleLineChoices(argument.choices, selected) { text[argument.name] = it }
                    }
                    // The switch right beside its own label, so which one it belongs to is never in doubt.
                    ArgumentInfo.Kind.Bool ->
                        Toggle(argumentTitle(argument.name), flags[argument.name] ?: argument.defaultValue.bool ?: false, { flags[argument.name] = it }, tight = true)
                    else -> Field("polar.start", argument, text, flags)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 700.dp) {
                    // A tablet: every parameter on one line.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                        shown.forEach { argument -> Box(Modifier.weight(if (argument.kind == ArgumentInfo.Kind.Enum) 1.4f else 1f)) { cell(argument) } }
                    }
                } else {
                    // A phone: the numbers and the direction, then the two switches, each on a line that fits.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            shown.filter { it.kind != ArgumentInfo.Kind.Enum && it.kind != ArgumentInfo.Kind.Bool }.forEach { Box(Modifier.weight(1f)) { cell(it) } }
                        }
                        shown.filter { it.kind == ArgumentInfo.Kind.Enum }.forEach { cell(it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                            shown.filter { it.kind == ArgumentInfo.Kind.Bool }.forEach { Box(Modifier.weight(1f)) { cell(it) } }
                        }
                    }
                }
            }
        }
    }
}
