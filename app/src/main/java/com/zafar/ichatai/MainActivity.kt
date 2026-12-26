package com.zafar.ichatai

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import com.zafar.ichatai.ui.theme.Motion
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.android.gms.ads.MobileAds
import com.zafar.ichatai.ui.screens.AccountDetailsScreen
import com.zafar.ichatai.ui.screens.ChatHistoryScreen
import com.zafar.ichatai.ui.screens.CheckInScreen
import com.zafar.ichatai.ui.screens.CloudSyncScreen
import com.zafar.ichatai.ui.screens.CreditsScreen
import com.zafar.ichatai.ui.screens.FavoriteChatScreen
import com.zafar.ichatai.ui.screens.HelpAndFaqScreen
import com.zafar.ichatai.ui.screens.LanguageScreen
import com.zafar.ichatai.ui.screens.MainScreen
import com.zafar.ichatai.ui.screens.MemoryScreen
import com.zafar.ichatai.ui.screens.UsageScreen
import com.zafar.ichatai.ui.screens.NotificationSettingsScreen
import com.zafar.ichatai.ui.screens.QuietHoursScreen
import com.zafar.ichatai.ui.screens.SavedPromptsScreen
import com.zafar.ichatai.ui.screens.SettingsScreen
import com.zafar.ichatai.ui.screens.AboutScreen
import com.zafar.ichatai.ui.screens.UpdateDialog
import com.zafar.ichatai.ui.screens.OnboardingScreen
import com.zafar.ichatai.ui.screens.SplashScreen
import com.zafar.ichatai.ui.screens.StorageManagementScreen
import com.zafar.ichatai.ui.screens.SubscriptionScreen
import com.zafar.ichatai.ui.screens.TermsOfServiceScreen
import com.zafar.ichatai.ui.screens.ContactUsScreen
import com.zafar.ichatai.ui.screens.FeedbackScreen
import com.zafar.ichatai.ui.screens.AppearanceScreen
import com.zafar.ichatai.ui.screens.AIModelPreferencesScreen
import com.zafar.ichatai.ui.theme.IChatAITheme
import com.zafar.ichatai.ui.theme.ThemeMode
import com.zafar.ichatai.ui.theme.AccentColor
import com.zafar.ichatai.utils.NavigationTracker
import com.zafar.ichatai.viewmodel.ChatViewModel
import com.zafar.ichatai.viewmodel.ConversationListViewModel
import com.zafar.ichatai.viewmodel.CloudSyncViewModel
import com.zafar.ichatai.viewmodel.UserViewModel
import com.zafar.ichatai.viewmodel.AppearanceViewModel
import com.zafar.ichatai.viewmodel.ServerConfigViewModel
import com.zafar.ichatai.viewmodel.newerThan
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val serverConfigViewModel: ServerConfigViewModel by viewModels()

    /** Picks up changes the owner made while the app was in the background. */
    override fun onStart() {
        super.onStart()
        serverConfigViewModel.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        
        // Initialize Mobile Ads SDK
        MobileAds.initialize(this) {}

        enableEdgeToEdge()
        setContent {
            val appearanceViewModel: AppearanceViewModel = hiltViewModel()
            val themeMode by appearanceViewModel.themeMode.collectAsState(ThemeMode.SYSTEM)
            val accentColor by appearanceViewModel.accentColor.collectAsState(AccentColor.PURPLE)

            IChatAITheme(
                themeMode = themeMode,
                accentColor = accentColor
            ) {
                AppNavigation(appearanceViewModel, serverConfigViewModel)
            }
        }
    }
}

@Composable
fun AppNavigation(appearanceViewModel: AppearanceViewModel, serverConfigViewModel: ServerConfigViewModel) {
    val navController = rememberNavController()
    val serverConfig by serverConfigViewModel.config.collectAsState()
    // Create ViewModels at this level so they're shared between screens
    val chatViewModel: ChatViewModel = hiltViewModel()
    val userViewModel: UserViewModel = hiltViewModel()
    val cloudSyncViewModel: CloudSyncViewModel = hiltViewModel()

    // Decided once per launch: new installs see the intro (which also asks for notifications on 13+).
    val showOnboarding = remember { userViewModel.shouldShowOnboarding() }
    
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.collect { backStackEntry ->
            backStackEntry.destination.route?.let { route ->
                NavigationTracker.track(route)
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = "splash",
        // M3 shared-axis (X) transition: short slide + fade-through, emphasized easing.
        enterTransition = {
            slideInHorizontally(tween(Motion.LONG, easing = Motion.EmphasizedDecelerate)) { it / 10 } +
                fadeIn(tween(Motion.MEDIUM, delayMillis = 60, easing = Motion.Standard))
        },
        exitTransition = {
            slideOutHorizontally(tween(Motion.LONG, easing = Motion.EmphasizedAccelerate)) { -it / 10 } +
                fadeOut(tween(Motion.SHORT - 60, easing = Motion.Standard))
        },
        popEnterTransition = {
            slideInHorizontally(tween(Motion.LONG, easing = Motion.EmphasizedDecelerate)) { -it / 10 } +
                fadeIn(tween(Motion.MEDIUM, delayMillis = 60, easing = Motion.Standard))
        },
        popExitTransition = {
            slideOutHorizontally(tween(Motion.LONG, easing = Motion.EmphasizedAccelerate)) { it / 10 } +
                fadeOut(tween(Motion.SHORT - 60, easing = Motion.Standard))
        }
    ) {
        composable("splash") {
            SplashScreen(onNavigateToMain = {
                navController.navigate(if (showOnboarding) "onboarding" else "main") {
                    popUpTo("splash") { inclusive = true }
                }
            })
        }
        composable("onboarding") {
            OnboardingScreen(onFinish = {
                userViewModel.completeOnboarding()
                navController.navigate("main") {
                    popUpTo("onboarding") { inclusive = true }
                }
            })
        }
        composable("main") {
            MainScreen(
                viewModel = chatViewModel,
                userViewModel = userViewModel,
                serverConfigViewModel = serverConfigViewModel,
                onNavigateToHistory = {
                    navController.navigate("history")
                },
                onNavigateToFavorites = {
                    navController.navigate("favorites")
                },
                onNavigateToArchived = {
                    navController.navigate("archived")
                },
                onNavigateToMemory = {
                    navController.navigate("memory")
                },
                onNavigateToUsage = {
                    navController.navigate("usage")
                },
                onNavigateToPrompts = {
                    navController.navigate("prompts")
                },
                onNavigateToSubscription = {
                    navController.navigate("subscription")
                },
                onNavigateToCredits = {
                    navController.navigate("credits")
                },
                onNavigateToSettings = {
                    navController.navigate("settings")
                },
                onNavigateToAccount = {
                    navController.navigate("account")
                },
                onNavigateToHelp = {
                    navController.navigate("help_faq")
                },
                onNavigateToFeedback = {
                    navController.navigate("send_feedback")
                },
            )
        }
        composable("history") {
            ChatHistoryScreen(
                viewModel = hiltViewModel<ConversationListViewModel>(),
                onBackClick = { navController.popBackStack() },
                onChatClick = { sessionId ->
                    chatViewModel.loadChat(sessionId)
                    navController.popBackStack()
                }
            )
        }
        composable("archived") {
            ChatHistoryScreen(
                viewModel = hiltViewModel<ConversationListViewModel>(),
                archived = true,
                onBackClick = { navController.popBackStack() },
                onChatClick = { sessionId ->
                    chatViewModel.loadChat(sessionId)
                    navController.popBackStack()
                }
            )
        }
        composable("memory") {
            MemoryScreen(onBackClick = { navController.popBackStack() })
        }
        composable("usage") {
            UsageScreen(onBackClick = { navController.popBackStack() })
        }
        composable("favorites") {
            FavoriteChatScreen(
                viewModel = hiltViewModel<ConversationListViewModel>(),
                onBackClick = { navController.popBackStack() },
                onChatClick = { sessionId ->
                    chatViewModel.loadChat(sessionId)
                    navController.popBackStack()
                }
            )
        }
        composable("prompts") {
            SavedPromptsScreen(
                onBackClick = { navController.popBackStack() },
                onPromptClick = { content: String ->
                    chatViewModel.onInputChange(content)
                    navController.popBackStack()
                }
            )
        }
        composable("subscription") {
            SubscriptionScreen(
                onBackClick = { navController.popBackStack() },
                plans = serverConfig.pricing.plans
            )
        }
        composable("credits") {
            CreditsScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToCheckIn = {
                    navController.navigate("checkin")
                }
            )
        }
        composable("checkin") {
            CheckInScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("settings") {
            val context = LocalContext.current
            SettingsScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToSubscription = { navController.navigate("subscription") },
                onNavigateToAccount = { navController.navigate("account") },
                onNavigateToNotifications = { navController.navigate("notification_settings") },
                onNavigateToStorage = { navController.navigate("storage_management") },
                onNavigateToCloudSync = { navController.navigate("cloud_sync") },
                onNavigateToLanguage = { navController.navigate("language") },
                onNavigateToAppearance = { navController.navigate("appearance_settings") },
                onNavigateToAIModelPreferences = { navController.navigate("ai_model_preferences") },
                onNavigateToHelp = { navController.navigate("help_faq") },
                onNavigateToTerms = { navController.navigate("terms_privacy") },
                onNavigateToAbout = { navController.navigate("about") },
                onNavigateToContact = { navController.navigate("contact_us") },
                onNavigateToFeedback = { navController.navigate("send_feedback") },
                onNavigateToMemory = { navController.navigate("memory") },
                onNavigateToUsage = { navController.navigate("usage") },
                onNavigateToArchived = { navController.navigate("archived") },
                features = serverConfig.features
            )
        }
        composable("contact_us") {
            ContactUsScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToFAQ = {
                    navController.navigate("help_faq")
                },
                onNavigateToFeedback = {
                    navController.navigate("send_feedback")
                },
                showFeedback = serverConfig.features.feedback
            )
        }
        composable("send_feedback") {
            FeedbackScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("about") {
            val context = LocalContext.current
            AboutScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToTerms = { navController.navigate("terms_privacy") },
                onNavigateToPrivacy = {
                    com.zafar.ichatai.utils.SafeIntentHelper.openSecureUrl(
                        context = context,
                        url = "https://ichatai-website.vercel.app/privacy",
                        fallbackErrorMessage = context.getString(R.string.unable_open_link)
                    )
                }
            )
        }
        composable("terms_privacy") {
            TermsOfServiceScreen(
                onBackClick = { navController.popBackStack() },
                serverText = serverConfig.terms
            )
        }
        composable("help_faq") {
            HelpAndFaqScreen(
                onBackClick = { navController.popBackStack() },
                onContactClick = { navController.navigate("contact_us") }
            )
        }
        composable("cloud_sync") {
            CloudSyncScreen(
                viewModel = cloudSyncViewModel,
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("language") {
            LanguageScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("appearance_settings") {
            AppearanceScreen(
                viewModel = appearanceViewModel,
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("ai_model_preferences") {
            AIModelPreferencesScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("storage_management") {
            StorageManagementScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("notification_settings") {
            NotificationSettingsScreen(
                onBackClick = { navController.popBackStack() },
                onNavigateToQuietHours = { navController.navigate("quiet_hours") }
            )
        }
        composable("quiet_hours") {
            QuietHoursScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("help") {
            HelpAndFaqScreen(
                onBackClick = { navController.popBackStack() },
                onContactClick = { navController.navigate("contact_us") }
            )
        }
        composable("account") {
            AccountDetailsScreen(
                viewModel = userViewModel,
                onBackClick = { navController.popBackStack() },
                onAccountDeleted = {
                    navController.navigate("splash") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    }
    // Versions the owner no longer supports can only update.
    serverConfig.update.newerThan(BuildConfig.VERSION_CODE)?.takeIf { it.isForceUpdate }?.let {
        UpdateDialog(updateInfo = it, onDismiss = {})
    }
}
