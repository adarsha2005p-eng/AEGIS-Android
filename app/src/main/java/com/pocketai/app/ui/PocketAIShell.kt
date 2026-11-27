package com.pocketai.app.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pocketai.app.PocketAIApplication
import com.pocketai.app.ui.components.PocketBottomNav
import com.pocketai.app.ui.components.PocketLogoMark
import com.pocketai.app.ui.components.PocketTopBar
import com.pocketai.app.ui.navigation.PocketDestinations
import com.pocketai.app.ui.screens.chat.ChatScreen
import com.pocketai.app.ui.screens.chat.ChatViewModel
import com.pocketai.app.ui.screens.memory.MemoryScreen
import com.pocketai.app.ui.screens.memory.MemoryViewModel
import com.pocketai.app.ui.screens.models.ModelsScreen
import com.pocketai.app.ui.screens.models.ModelsViewModel
import com.pocketai.app.ui.screens.onboarding.OnboardingScreen
import com.pocketai.app.ui.screens.onboarding.OnboardingViewModel
import com.pocketai.app.ui.screens.settings.SettingsScreen
import com.pocketai.app.ui.screens.settings.SettingsViewModel
import com.pocketai.app.ui.theme.DeepNavy
import com.pocketai.app.ui.theme.ObsidianBg

@Composable
fun PocketAIShell(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext as PocketAIApplication
    val userPrefs by context.preferences.userPreferencesFlow.collectAsState(initial = null)

    if (userPrefs == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg),
            contentAlignment = Alignment.Center
        ) {
            PocketLogoMark(size = 44.dp)
        }
        return
    }

    val coreInstalled = remember(userPrefs) {
        context.modelRepository.refreshInstalledModels()
        context.modelRepository.getCoreModel().isInstalled
    }
    val (showOnboarding, initialStep) = OnboardingViewModel.shouldShowOnboarding(
        onboardingCompletedFlag = userPrefs!!.onboardingCompleted,
        isCoreModelInstalled = coreInstalled
    )

    if (userPrefs!!.onboardingCompleted == null && coreInstalled) {
        LaunchedEffect(Unit) {
            context.preferences.setOnboardingCompleted(true)
            context.preferences.setModelImported(true)
        }
    }

    if (showOnboarding) {
        val onboardingViewModel: OnboardingViewModel = viewModel(
            factory = OnboardingViewModel.provideFactory(
                modelRepository = context.modelRepository,
                preferences = context.preferences,
                deviceCapabilityManager = context.deviceCapabilityManager,
                inferenceEngine = context.inferenceEngine,
                initialStep = initialStep
            )
        )
        OnboardingScreen(
            viewModel = onboardingViewModel,
            onFinished = { /* DataStore onboardingCompleted=true triggers recomposition */ },
            modifier = modifier
        )
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: PocketDestinations.CHAT.route

    val metrics by context.deviceCapabilityManager.metrics.collectAsState()
    val inferenceStatus by context.inferenceEngine.status.collectAsState()

    // ViewModels with factory pattern
    val chatViewModel: ChatViewModel = viewModel(
        factory = ChatViewModel.provideFactory(
            chatRepository = context.chatRepository,
            agentOrchestrator = context.agentOrchestrator,
            inferenceEngine = context.inferenceEngine,
            modelRepository = context.modelRepository,
            preferences = context.preferences,
            deviceCapabilityManager = context.deviceCapabilityManager
        )
    )

    val modelsViewModel: ModelsViewModel = viewModel(
        factory = ModelsViewModel.provideFactory(
            modelRepository = context.modelRepository,
            preferences = context.preferences,
            deviceCapabilityManager = context.deviceCapabilityManager,
            inferenceEngine = context.inferenceEngine
        )
    )

    val memoryViewModel: MemoryViewModel = viewModel(
        factory = MemoryViewModel.provideFactory(
            memoryRepository = context.memoryRepository,
            chatRepository = context.chatRepository
        )
    )

    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.provideFactory(
            preferences = context.preferences,
            deviceCapabilityManager = context.deviceCapabilityManager
        )
    )

    val models by chatViewModel.models.collectAsState()
    val activeModelDisplayName = (inferenceStatus as? com.pocketai.app.inference.InferenceStatus.Ready)?.let { ready ->
        models.firstOrNull { it.fileName.equals(ready.modelName, ignoreCase = true) }?.name
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = DeepNavy,
        topBar = {
            PocketTopBar(
                metrics = metrics,
                inferenceStatus = inferenceStatus,
                activeModelDisplayName = activeModelDisplayName
            )
        },
        bottomBar = {
            PocketBottomNav(
                currentRoute = currentRoute,
                onNavigate = { destination ->
                    if (currentRoute != destination.route) {
                        navController.navigate(destination.route) {
                            popUpTo(PocketDestinations.CHAT.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DeepNavy)
                .padding(paddingValues)
        ) {
            NavHost(
                navController = navController,
                startDestination = PocketDestinations.CHAT.route,
                enterTransition = { fadeIn(animationSpec = tween(220)) },
                exitTransition = { fadeOut(animationSpec = tween(220)) },
                popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                popExitTransition = { fadeOut(animationSpec = tween(220)) }
            ) {
                composable(PocketDestinations.CHAT.route) {
                    ChatScreen(viewModel = chatViewModel)
                }
                composable(PocketDestinations.MODELS.route) {
                    ModelsScreen(viewModel = modelsViewModel)
                }
                composable(PocketDestinations.MEMORY.route) {
                    MemoryScreen(viewModel = memoryViewModel)
                }
                composable(PocketDestinations.SETTINGS.route) {
                    SettingsScreen(viewModel = settingsViewModel)
                }
            }
        }
    }
}
