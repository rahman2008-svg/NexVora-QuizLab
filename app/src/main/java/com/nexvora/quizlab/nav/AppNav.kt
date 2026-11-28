package com.nexvora.quizlab.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexvora.quizlab.AppContainer
import com.nexvora.quizlab.data.ThemeMode
import com.nexvora.quizlab.ui.AppViewModel
import com.nexvora.quizlab.ui.ModelCenterViewModel
import com.nexvora.quizlab.ui.ModelTestViewModel
import com.nexvora.quizlab.ui.PlayerViewModel
import com.nexvora.quizlab.ui.ResultViewModel
import com.nexvora.quizlab.ui.AnalyticsViewModel
import com.nexvora.quizlab.ui.GeneratorViewModel
import com.nexvora.quizlab.ui.HomeViewModel
import com.nexvora.quizlab.ui.LibraryViewModel
import com.nexvora.quizlab.ui.components.QzBackground
import com.nexvora.quizlab.ui.factory
import com.nexvora.quizlab.ui.screens.AboutScreen
import com.nexvora.quizlab.ui.screens.AnalyticsScreen
import com.nexvora.quizlab.ui.screens.GeneratorScreen
import com.nexvora.quizlab.ui.screens.HomeScreen
import com.nexvora.quizlab.ui.screens.LibraryScreen
import com.nexvora.quizlab.ui.screens.ModelCenterScreen
import com.nexvora.quizlab.ui.screens.ModelDetailsScreen
import com.nexvora.quizlab.ui.screens.ModelTestScreen
import com.nexvora.quizlab.ui.screens.OnboardingScreen
import com.nexvora.quizlab.ui.screens.PlayerScreen
import com.nexvora.quizlab.ui.screens.PrivacyScreen
import com.nexvora.quizlab.ui.screens.ResultScreen
import com.nexvora.quizlab.ui.screens.SettingsScreen
import com.nexvora.quizlab.ui.screens.SplashScreen
import com.nexvora.quizlab.ui.screens.StorageScreen
import com.nexvora.quizlab.ui.theme.Qz
import com.nexvora.quizlab.ui.theme.QuizLabTheme

object Routes {
  const val SPLASH = "splash"
  const val ONBOARDING = "onboarding"
  const val HOME = "home"
  const val LIBRARY = "library"
  const val ANALYTICS = "analytics"
  const val SETTINGS = "settings"
  const val GENERATOR = "generator"
  const val MODELS = "models"
  const val MODEL_TEST = "model_test"
  const val ABOUT = "about"
  const val PRIVACY = "privacy"
  const val STORAGE = "storage"
  const val PLAYER = "player/{id}"
  const val RESULT = "result/{id}"
  const val MODEL_DETAILS = "model/{id}"
  fun player(id: Long) = "player/$id"
  fun result(id: Long) = "result/$id"
  fun model(id: String) = "model/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs =
  listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.LIBRARY, "Library", Icons.Filled.Folder),
    Tab(Routes.ANALYTICS, "Analytics", Icons.Filled.BarChart),
    Tab(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
  )

@Composable
fun QuizLabRoot(container: AppContainer) {
  val appVm: AppViewModel = viewModel(factory = factory(container) { AppViewModel(it) })
  val settings by appVm.settings.collectAsStateWithLifecycle()
  QuizLabTheme(settings?.theme ?: ThemeMode.DARK) {
    QzBackground {
      QuizLabNav(container, appVm)
    }
  }
}

@Composable
private fun QuizLabNav(container: AppContainer, appVm: AppViewModel) {
  val nav = rememberNavController()
  val backStack by nav.currentBackStackEntryAsState()
  val route = backStack?.destination?.route
  val showBar = route in tabs.map { it.route }

  Scaffold(
    containerColor = Color.Transparent,
    bottomBar = {
      if (showBar) {
        val c = Qz.colors
        NavigationBar(containerColor = c.surface.copy(alpha = 0.96f)) {
          tabs.forEach { t ->
            NavigationBarItem(
              selected = route == t.route,
              onClick = {
                nav.navigate(t.route) {
                  popUpTo(Routes.HOME) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              },
              icon = { Icon(t.icon, contentDescription = t.label) },
              label = { Text(t.label) },
              colors =
                NavigationBarItemDefaults.colors(
                  selectedIconColor = c.accent,
                  selectedTextColor = c.accent,
                  indicatorColor = c.surfaceHigh,
                  unselectedIconColor = c.textSecondary,
                  unselectedTextColor = c.textSecondary,
                ),
            )
          }
        }
      }
    },
  ) { inner ->
    Box(Modifier.fillMaxSize().padding(bottom = inner.calculateBottomPadding()).statusBarsPadding()) {
      NavHost(nav, startDestination = Routes.SPLASH) {
        composable(Routes.SPLASH) {
          SplashScreen(appVm) { done ->
            nav.navigate(if (done) Routes.HOME else Routes.ONBOARDING) { popUpTo(Routes.SPLASH) { inclusive = true } }
          }
        }
        composable(Routes.ONBOARDING) {
          OnboardingScreen(
            onGetStarted = {
              appVm.finishOnboarding()
              nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
            },
            onOpenModels = {
              appVm.finishOnboarding()
              nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
              nav.navigate(Routes.MODELS)
            },
          )
        }
        composable(Routes.HOME) {
          val vm: HomeViewModel = viewModel(factory = factory(container) { HomeViewModel(it) })
          HomeScreen(
            vm = vm,
            appVm = appVm,
            onGenerate = { nav.navigate(Routes.GENERATOR) },
            onLibrary = { nav.navigate(Routes.LIBRARY) { popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true } },
            onAnalytics = { nav.navigate(Routes.ANALYTICS) { popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true } },
            onModels = { nav.navigate(Routes.MODELS) },
            onModelTest = { nav.navigate(Routes.MODEL_TEST) },
            onOpenQuiz = { nav.navigate(Routes.player(it)) },
          )
        }
        composable(Routes.LIBRARY) {
          val vm: LibraryViewModel = viewModel(factory = factory(container) { LibraryViewModel(it) })
          LibraryScreen(vm, container.exports, onOpen = { nav.navigate(Routes.player(it)) }, onGenerate = { nav.navigate(Routes.GENERATOR) })
        }
        composable(Routes.ANALYTICS) {
          val vm: AnalyticsViewModel = viewModel(factory = factory(container) { AnalyticsViewModel(it) })
          AnalyticsScreen(vm, onOpenResult = { nav.navigate(Routes.result(it)) })
        }
        composable(Routes.SETTINGS) {
          SettingsScreen(
            appVm,
            onModels = { nav.navigate(Routes.MODELS) },
            onStorage = { nav.navigate(Routes.STORAGE) },
            onAbout = { nav.navigate(Routes.ABOUT) },
            onPrivacy = { nav.navigate(Routes.PRIVACY) },
            onHistory = { nav.navigate(Routes.ANALYTICS) },
          )
        }
        composable(Routes.GENERATOR) {
          val vm: GeneratorViewModel = viewModel(factory = factory(container) { GeneratorViewModel(it) })
          GeneratorScreen(
            vm = vm,
            appVm = appVm,
            exports = container.exports,
            onBack = { nav.popBackStack() },
            onModels = { nav.navigate(Routes.MODELS) },
            onStartPractice = { id -> nav.navigate(Routes.player(id)) { popUpTo(Routes.GENERATOR) { inclusive = true } } },
          )
        }
        composable(Routes.PLAYER, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
          val id = e.arguments?.getLong("id") ?: 0L
          val vm: PlayerViewModel = viewModel(key = "player$id", factory = factory(container) { PlayerViewModel(it, id) })
          PlayerScreen(
            vm,
            onExit = { nav.popBackStack() },
            onFinished = { rid -> nav.navigate(Routes.result(rid)) { popUpTo(Routes.PLAYER) { inclusive = true } } },
          )
        }
        composable(Routes.RESULT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
          val id = e.arguments?.getLong("id") ?: 0L
          val vm: ResultViewModel = viewModel(key = "result$id", factory = factory(container) { ResultViewModel(it, id) })
          ResultScreen(
            vm,
            onClose = { if (!nav.popBackStack(Routes.HOME, false)) nav.navigate(Routes.HOME) },
            onRetry = { quizId -> nav.navigate(Routes.player(quizId)) { popUpTo(Routes.RESULT) { inclusive = true } } },
          )
        }
        composable(Routes.MODELS) {
          val vm: ModelCenterViewModel = viewModel(factory = factory(container) { ModelCenterViewModel(it) })
          ModelCenterScreen(vm, onBack = { nav.popBackStack() }, onDetails = { nav.navigate(Routes.model(it)) }, onTest = { nav.navigate(Routes.MODEL_TEST) }, onSettings = { nav.navigate(Routes.SETTINGS) })
        }
        composable(Routes.MODEL_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
          val id = e.arguments?.getString("id").orEmpty()
          val vm: ModelCenterViewModel = viewModel(factory = factory(container) { ModelCenterViewModel(it) })
          ModelDetailsScreen(vm, id, onBack = { nav.popBackStack() }, onTest = { nav.navigate(Routes.MODEL_TEST) })
        }
        composable(Routes.MODEL_TEST) {
          val vm: ModelTestViewModel = viewModel(factory = factory(container) { ModelTestViewModel(it) })
          ModelTestScreen(vm, appVm, onBack = { nav.popBackStack() }, onModels = { nav.navigate(Routes.MODELS) })
        }
        composable(Routes.ABOUT) { AboutScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.PRIVACY) { PrivacyScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.STORAGE) {
          val vm: ModelCenterViewModel = viewModel(factory = factory(container) { ModelCenterViewModel(it) })
          StorageScreen(vm, container, onBack = { nav.popBackStack() }, onModels = { nav.navigate(Routes.MODELS) })
        }
      }
    }
  }
}
