package com.pocketai.app.ui.screens.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.ui.components.PocketBadge
import com.pocketai.app.ui.components.PocketLogoMark
import com.pocketai.app.ui.components.PocketPrimaryButton
import com.pocketai.app.ui.components.PocketSurface
import com.pocketai.app.ui.theme.HairlineSubtle
import com.pocketai.app.ui.theme.ObsidianBg
import com.pocketai.app.ui.theme.StatusCritical
import com.pocketai.app.ui.theme.StatusOffline
import com.pocketai.app.ui.theme.SurfaceLayer2
import com.pocketai.app.ui.theme.TextPrimary
import com.pocketai.app.ui.theme.TextSecondary
import com.pocketai.app.ui.theme.TextTertiary

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            StepIndicatorHeader(step = state.step)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = state.step,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                            fadeOut(animationSpec = tween(180))
                    },
                    label = "onboardingStep"
                ) { step ->
                    when (step) {
                        SetupStep.WELCOME -> WelcomeStep(
                            onContinue = { viewModel.startAutomaticSetup() }
                        )

                        SetupStep.PREPARING -> PreparingStep(
                            state = state,
                            onRetry = { viewModel.startAutomaticSetup() }
                        )

                        SetupStep.READY -> ReadyStep(
                            state = state,
                            onStartChatting = { viewModel.completeOnboarding(onFinished) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepIndicatorHeader(step: SetupStep) {
    val stepIndex = when (step) {
        SetupStep.WELCOME -> 1
        SetupStep.PREPARING -> 2
        SetupStep.READY -> 3
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PocketLogoMark(size = 20.dp)
                Text(
                    text = "AEGIS SETUP",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp
                    )
                )
            }
            Text(
                text = "STEP $stepIndex OF 3",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            )
        }
        LinearProgressIndicator(
            progress = { stepIndex / 3f },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = TextPrimary,
            trackColor = SurfaceLayer2
        )
    }
}

@Composable
private fun WelcomeStep(
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PocketLogoMark(size = 56.dp)

            Text(
                text = "AEGIS",
                style = MaterialTheme.typography.headlineLarge.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                )
            )

            Text(
                text = "Meet your personal AI.",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                ),
                textAlign = TextAlign.Center
            )

            Text(
                text = "\"Your intelligence. Your device. Your privacy.\"",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextSecondary,
                    fontStyle = FontStyle.Italic
                ),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            PocketSurface(padding = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Built-In On-Device AI",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Text(
                        text = "AEGIS Core is built directly into this application. Conversations, memory, and local inference run completely offline without downloads or internet access.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextSecondary,
                            lineHeight = 20.sp
                        )
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
        ) {
            PocketPrimaryButton(
                text = "Continue",
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Continue setup" }
            )
        }
    }
}

@Composable
private fun PreparingStep(
    state: OnboardingUiState,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Preparing AEGIS Core",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )

            Text(
                text = "Initializing your private AI assistant on this device.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextSecondary
                )
            )

            PocketSurface(padding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PreparationStage.entries.forEach { stage ->
                        val isDone = stage in state.completedStages
                        val isActive = state.isPreparing && state.currentStage == stage
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when {
                                isDone -> Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = StatusOffline,
                                    modifier = Modifier.size(18.dp)
                                )
                                isActive -> CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = TextPrimary
                                )
                                else -> Icon(
                                    imageVector = Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = TextTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = stage.label,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = when {
                                        isDone || isActive -> TextPrimary
                                        else -> TextTertiary
                                    },
                                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                                )
                            )
                        }
                    }

                    if (state.isPreparing &&
                        state.currentStage == PreparationStage.INSTALLING_CORE &&
                        state.extractionProgress in 0.01f..0.99f
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                        LinearProgressIndicator(
                            progress = { state.extractionProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = TextPrimary,
                            trackColor = SurfaceLayer2
                        )
                        Text(
                            text = "${(state.extractionProgress * 100).toInt()}% installed",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                PocketSurface(
                    padding = 14.dp,
                    borderColor = StatusCritical
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall.copy(color = StatusCritical)
                    )
                }
            }
        }

        if (!state.isPreparing && !state.errorMessage.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
            ) {
                PocketPrimaryButton(
                    text = "Retry Setup",
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Spacer(modifier = Modifier.height(1.dp))
        }
    }
}

@Composable
private fun ReadyStep(
    state: OnboardingUiState,
    onStartChatting: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PocketLogoMark(size = 44.dp)

            Text(
                text = "AEGIS is ready.",
                style = MaterialTheme.typography.headlineMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            )

            Text(
                text = "Your personal intelligence is running locally.",
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = TextSecondary
                )
            )

            PocketSurface(padding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ModelRepository.AEGIS_CORE_DISPLAY_NAME,
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        PocketBadge(label = "READY", color = StatusOffline)
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
                    DeviceSpecRow("Engine", "Built-in on-device")
                    DeviceSpecRow("Compatibility", state.compatibilityVerdict.title)
                    DeviceSpecRow("Local Inference", "Verified offline")
                }
            }

            if (!state.verificationSampleResponse.isNullOrBlank()) {
                PocketSurface(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "FIRST RESPONSE CHECK",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextTertiary,
                                letterSpacing = 0.8.sp
                            )
                        )
                        Text(
                            text = state.verificationSampleResponse,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = TextSecondary,
                                lineHeight = 19.sp
                            )
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
        ) {
            PocketPrimaryButton(
                text = "Start Chatting",
                onClick = onStartChatting,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DeviceSpecRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(color = TextTertiary),
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextPrimary,
                fontFamily = FontFamily.Monospace
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f)
        )
    }
}
