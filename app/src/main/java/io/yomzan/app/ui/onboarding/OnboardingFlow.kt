package io.yomzan.app.ui.onboarding

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.yomzan.app.ui.splash.SplashMark

enum class OnboardingStep { WELCOME, USAGE_ACCESS, APPEARANCE }

private const val ENTRANCE_MS = 480
private const val STEP_MS = 320
private const val EXIT_MS = 96
private const val REVEAL_MS = 160
private const val SLIDE_DIVISOR = 3
private const val REVEAL_START = 0.38f
private const val ACTION_REVEAL = 0.3f
private const val MIN_CONTRAST = 4.5f
private const val LUMINANCE_OFFSET = 0.05f
private val MaxWidth = 520.dp
private val Gutter = 24.dp

// Keep one focusable action and one progress rail alive while the scrollable page changes.
@Composable
internal fun OnboardingFlow(
    step: OnboardingStep,
    stepDescription: String,
    backLabel: String,
    actionLabel: String,
    saving: Boolean,
    onBack: () -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    motionScale: MotionDurationScale? = rememberCoroutineScope().coroutineContext[MotionDurationScale],
    content: @Composable (OnboardingStep, Float) -> Unit
) {
    val reduced = motionScale?.scaleFactor == 0f
    var introduced by rememberSaveable { mutableStateOf(step != OnboardingStep.WELCOME) }
    val intro = remember { Animatable(if (introduced || reduced) 1f else 0f) }
    LaunchedEffect(step, reduced) {
        if (introduced || reduced || step != OnboardingStep.WELCOME) {
            intro.snapTo(1f)
        } else {
            introduced = true
            intro.animateTo(1f, tween(ENTRANCE_MS, easing = FastOutSlowInEasing))
        }
    }

    val pages = updateTransition(step, label = "Setup page")
    val moving = !reduced && (pages.currentState != step || pages.isRunning)
    val input = LocalInputModeManager.current
    val actionFocus = remember { FocusRequester() }
    LaunchedEffect(step, moving, saving) {
        if (!moving && !saving && input.inputMode == InputMode.Keyboard) actionFocus.requestFocus()
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = MaxWidth).fillMaxSize()
                .onPreviewKeyEvent {
                    if (it.key != Key.Escape || step == OnboardingStep.WELCOME) false
                    else {
                        if (it.type == KeyEventType.KeyUp && !saving) onBack()
                        true
                    }
                }
                .padding(horizontal = Gutter, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                if (step != OnboardingStep.WELCOME) {
                    IconButton(onClick = onBack, enabled = !saving, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel)
                    }
                }
                StepIndicator(step, stepDescription, Modifier.graphicsLayer { alpha = intro.value })
            }

            val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
            val body = Modifier.weight(1f).fillMaxWidth().padding(bottom = 12.dp).clipToBounds()
            if (reduced) {
                // No outgoing content, displacement, or waiting for a decorative animation.
                key(step) { PageBody(body, true) { content(step, 1f) } }
            } else {
                pages.AnimatedContent(
                    modifier = body,
                    transitionSpec = {
                        val sign = if (targetState > initialState) direction else -direction
                        val arrive = slideInHorizontally(tween(STEP_MS, easing = FastOutSlowInEasing)) {
                            sign * it / SLIDE_DIVISOR
                        } + fadeIn(tween(REVEAL_MS, delayMillis = EXIT_MS))
                        val leave = slideOutHorizontally(tween(EXIT_MS)) { -sign * it / SLIDE_DIVISOR } +
                            fadeOut(tween(EXIT_MS))
                        (arrive togetherWith leave).using(null)
                    }
                ) { page ->
                    PageBody(Modifier.fillMaxSize(), page == step) {
                        content(page, if (page == OnboardingStep.WELCOME) intro.value else 1f)
                    }
                }
            }

            val scheme = MaterialTheme.colorScheme
            Button(
                onClick = { if (!moving && !saving) onAction() },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .focusRequester(actionFocus)
                    .graphicsLayer { alpha = (intro.value / ACTION_REVEAL).coerceAtMost(1f) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = readableForeground(scheme.primary, scheme.onPrimary)
                )
            ) {
                Text(actionLabel, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun PageBody(modifier: Modifier, active: Boolean, content: @Composable () -> Unit) {
    // The faded-out page can still contain controls, including a link to Android settings.
    val interaction = if (active) Modifier else Modifier.clearAndSetSemantics { }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        }
    Column(
        modifier.then(interaction).verticalScroll(rememberScrollState()).padding(vertical = Gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) { content() }
}

@Composable
internal fun WelcomeStep(progress: Float, title: String, description: String, logo: @Composable () -> Unit) {
    SplashMark(progress, logo)
    Spacer(Modifier.height(32.dp))
    Column(
        modifier = Modifier.fillMaxWidth().graphicsLayer {
            alpha = ((progress - REVEAL_START) / (1f - REVEAL_START)).coerceIn(0f, 1f)
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(16.dp))
        Text(description, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StepIndicator(step: OnboardingStep, description: String, modifier: Modifier) {
    val count = OnboardingStep.entries.size
    Row(
        modifier.width(112.dp).semantics {
            stateDescription = description
            liveRegion = LiveRegionMode.Polite
            progressBarRangeInfo = ProgressBarRangeInfo((step.ordinal + 1).toFloat(), 1f..count.toFloat(), count - 2)
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(count) { index ->
            val color = if (index <= step.ordinal) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

internal fun readableForeground(background: Color, preferred: Color): Color {
    val base = background.luminance() + LUMINANCE_OFFSET
    val ink = preferred.luminance() + LUMINANCE_OFFSET
    if (maxOf(base, ink) / minOf(base, ink) >= MIN_CONTRAST) return preferred
    return if (base / LUMINANCE_OFFSET >= MIN_CONTRAST) Color.Black else Color.White
}
